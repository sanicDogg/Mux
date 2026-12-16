package com.example.mux.process.rclone

import com.example.mux.process.tuna.TunaPublicUrl
import com.example.mux.process.tuna.TunnelProtocol

/**
 * Which network the desktop client connects through.
 */
sealed interface ConnectionRoute {

    /** Same Wi-Fi as the device — fastest path, no internet round-trip. */
    data class Local(val host: String) : ConnectionRoute

    /** Public Tuna endpoint, for transfers that must cross the internet. */
    data class Tuna(val endpoint: TunaPublicUrl) : ConnectionRoute

    /** Tab label in the connection card. */
    val label: String
        get() = when (this) {
            is Local -> "Local Wi-Fi"
            is Tuna -> "Tuna"
        }
}

data class ClientAddress(
    val host: String,
    val port: Int,
    val url: String,
    val authority: String = "$host:$port",
)

/**
 * Everything a desktop client needs to connect, pre-formatted for the platform's UI.
 *
 * @param url address to paste into Finder's `⌘K`, Explorer's "Map network drive", or a browser.
 *   For NFS this is the export path a client mounts, e.g. `192.168.1.42:/`.
 * @param command copy-paste CLI command: `rclone copy` for the rclone-native backends, and the
 *   `mount -t nfs` invocation for NFS, which no GUI dialler can reproduce because the port has to
 *   be passed out of band (rclone serves NFS and MOUNT on the same port, so rpcbind finds nothing).
 * @param userName / [password] credentials to show as separate copyable fields; [password] is
 *   `null` when only an obscured (non-reversible) value is available, and both stay `null` for
 *   protocols without authentication.
 * @param summary short subtitle, e.g. `WebDAV · Local Wi-Fi · port 8080`.
 */
data class ClientConnectionDetails(
    val route: ConnectionRoute,
    val protocol: ServerProtocol,
    val url: String,
    val command: String,
    val userName: String?,
    val password: String?,
    val summary: String,
) {
    val isAuthenticated: Boolean get() = userName != null

    val commandLabel: CommandLabel
        get() = when (protocol) {
            ServerProtocol.NFS -> CommandLabel.MOUNT
            ServerProtocol.RSYNC -> CommandLabel.RSYNC
            ServerProtocol.SFTP, ServerProtocol.WEBDAV, ServerProtocol.HTTP -> CommandLabel.RCLONE
        }
}

/** Which tool [ClientConnectionDetails.command] invokes. */
enum class CommandLabel {
    /** `rclone copy ...` */
    RCLONE,

    /** `mount -t nfs ...` */
    MOUNT,

    /** `rsync -av ...` */
    RSYNC,
}

/**
 * Builds ready-to-use connection details for a desktop client (macOS, Linux, Windows).
 *
 * This is the single place where a client-facing address, URL or CLI string is generated: the
 * dashboard hint, the connection card and the copy buttons all come from here, so the exact
 * strings shown to the user stay unit-testable.
 *
 * Deliberately free of Android types.
 *
 * A note on passwords: rclone wants the **obscured** form for every backend option
 * (`--webdav-pass`, `--sftp-pass`), while a URL wants the plain one. WebDAV stores the password in
 * plain text (because `serve webdav --pass` requires it), but `serve sftp --pass` only accepts the
 * obscured form — so for SFTP the plain password is recovered on a best-effort basis and simply
 * omitted from the URL when it was obscured with a foreign key.
 */
object ClientConnectionHelper {

    /** Parallel transfer streams; saturates a typical home link without thrashing the phone. */
    const val TRANSFERS = 8

    /**
     * Tolerance for timestamp mismatches between Android storage and the client, so `rclone copy`
     * stops re-uploading files that differ by a second.
     */
    const val MODIFY_WINDOW = "1s"

    /** Example source directory in the generated command. */
    private const val SAMPLE_SOURCE = "./PhoneBackup"

    const val NFS_MOUNT_POINT = "~/nfs_share"

    // --- rclone file server ---------------------------------------------------------------

    fun forLocal(config: RcloneConfig, host: String?): ClientConnectionDetails? =
        host?.takeIf { it.isNotBlank() }?.let { build(ConnectionRoute.Local(it), config) }

    fun forTuna(config: RcloneConfig, endpoint: TunaPublicUrl?): ClientConnectionDetails? {
        if (!config.protocol.isTunnelAvailable) return null
        return endpoint?.let { build(ConnectionRoute.Tuna(it), config) }
    }

    /** Convenience: the local route wins when it exists, Tuna is the fallback. */
    fun preferred(
        config: RcloneConfig,
        localHost: String?,
        tunaEndpoint: TunaPublicUrl?,
    ): ClientConnectionDetails? =
        forLocal(config, localHost) ?: forTuna(config, tunaEndpoint)

    // --- rsync daemon ---------------------------------------------------------------------

    /**
     * The local route to the rsync daemon.
     */
    fun forLocal(settings: RsyncSettings, host: String?): ClientConnectionDetails? =
        host?.takeIf { it.isNotBlank() }?.let { build(ConnectionRoute.Local(it), settings) }

    fun forTuna(settings: RsyncSettings, endpoint: TunaPublicUrl?): ClientConnectionDetails? =
        endpoint?.let { build(ConnectionRoute.Tuna(it), settings) }

    fun preferred(
        settings: RsyncSettings,
        localHost: String?,
        tunaEndpoint: TunaPublicUrl?,
    ): ClientConnectionDetails? =
        forLocal(settings, localHost) ?: forTuna(settings, tunaEndpoint)

    // --- details --------------------------------------------------------------------------

    private fun build(route: ConnectionRoute, config: RcloneConfig): ClientConnectionDetails {
        if (config.protocol == ServerProtocol.RSYNC) {
            return build(
                route,
                RsyncSettings(userName = config.userName, password = config.password),
            )
        }

        val protocol = config.protocol
        val address = address(route, protocol, config.listeningPort)
        val userName = config.userName
            ?.takeIf { it.isNotBlank() }
            ?.takeIf { protocol.supportsAuthentication }
        val plainPassword = plainPassword(config)

        return ClientConnectionDetails(
            route = route,
            protocol = protocol,
            url = withUserInfo(address.url, userName, plainPassword),
            command = command(config, address),
            userName = userName,
            password = plainPassword,
            summary = summary(route, protocol, address),
        )
    }

    private fun build(
        route: ConnectionRoute,
        settings: RsyncSettings,
    ): ClientConnectionDetails {
        val protocol = ServerProtocol.RSYNC
        val address = address(route, protocol, protocol.daemonPort)

        return ClientConnectionDetails(
            route = route,
            protocol = protocol,
            url = "${address.url}/${settings.safeModuleName}",
            command = buildRsyncCommand(settings, address),
            userName = settings.userName?.takeIf { it.isNotBlank() },
            password = settings.password?.takeIf { it.isNotBlank() },
            summary = summary(route, protocol, address),
        )
    }

    private fun summary(
        route: ConnectionRoute,
        protocol: ServerProtocol,
        address: ClientAddress,
    ): String = "${protocol.label} · ${route.label} · port ${address.port}"

    private fun address(
        route: ConnectionRoute,
        protocol: ServerProtocol,
        port: Int,
    ): ClientAddress = when (route) {
        is ConnectionRoute.Local -> localAddress(route.host, protocol, port)
        is ConnectionRoute.Tuna -> tunaAddress(route.endpoint, protocol, port)
    }

    private fun localAddress(host: String, protocol: ServerProtocol, port: Int): ClientAddress {
        val scheme = protocol.clientUrlScheme
        if (scheme == null) return ClientAddress(host, port, nfsExport(host))

        return ClientAddress(host, port, "$scheme://$host:$port")
    }

    private fun tunaAddress(
        endpoint: TunaPublicUrl,
        protocol: ServerProtocol,
        port: Int,
    ): ClientAddress {
        val url = when (protocol.tunnelProtocol) {
            TunnelProtocol.HTTP, TunnelProtocol.HTTPS -> endpoint.url

            TunnelProtocol.TCP -> {
                val scheme = requireNotNull(protocol.clientUrlScheme) {
                    "${protocol.label} has no client URL scheme"
                }
                "$scheme://${endpoint.authority}"
            }

            TunnelProtocol.UDP, null -> error("${protocol.label} cannot be tunnelled")
        }

        return ClientAddress(
            host = endpoint.host,
            port = endpoint.port ?: port,
            url = url,
            authority = endpoint.authority,
        )
    }

    private fun command(config: RcloneConfig, address: ClientAddress): String =
        when (config.protocol) {
            ServerProtocol.NFS -> buildNfsMountCommand(host = address.host, port = address.port)
            ServerProtocol.WEBDAV, ServerProtocol.HTTP, ServerProtocol.SFTP ->
                buildRcloneCommand(config, address)

            ServerProtocol.RSYNC ->
                error("rsync is served by its own daemon; use the RsyncSettings overloads")
        }

    // --- dashboard hints ------------------------------------------------------------------

    fun buildConnectionHint(config: RcloneConfig): String =
        when (config.protocol) {
            ServerProtocol.SFTP ->
                "sftp -P ${config.listeningPort} ${config.userName ?: "Anonymous"}@<device-ip>"

            ServerProtocol.WEBDAV, ServerProtocol.HTTP ->
                "${config.protocol.clientUrlScheme}://<device-ip>:${config.listeningPort}"

            ServerProtocol.NFS -> "mount -t nfs -o " +
                "${nfsMountOptions(config.listeningPort)} " +
                "<device-ip>:/ $NFS_MOUNT_POINT"

            // The rclone server never serves rsync; see the RsyncSettings overload.
            ServerProtocol.RSYNC -> buildConnectionHint(RsyncSettings())
        }

    /** One-line hint for the rsync daemon, e.g. `rsync://<device-ip>:8873/mux/`. */
    fun buildConnectionHint(settings: RsyncSettings): String =
        "rsync://<device-ip>:${ServerProtocol.RSYNC.daemonPort}/${settings.safeModuleName}/"

    // --- CLI builders ---------------------------------------------------------------------

    /**
     * A push to the rsync daemon, ready to paste into a shell.
     *
     * The destination authority comes from [address] rather than from a formatted URL, so a tunnel
     * that announces an explicit port is honoured instead of silently replaced by the local one.
     */
    fun buildRsyncCommand(
        settings: RsyncSettings,
        address: ClientAddress,
        sampleSource: String = SAMPLE_SOURCE,
    ): String {
        val userPrefix = settings.userName
            ?.takeIf { it.isNotBlank() }
            ?.let { "${percentEncode(it)}@" }
            .orEmpty()

        return "rsync -avh --partial --info=progress2 --modify-window=1 $sampleSource " +
            "rsync://$userPrefix${address.authority}/${settings.safeModuleName}/"
    }

    fun buildNfsMountCommand(
        host: String,
        port: Int = ServerProtocol.NFS.defaultPort,
        mountPoint: String = NFS_MOUNT_POINT,
    ): String =
        "mkdir -p $mountPoint\n" +
            "mount -t nfs -o ${nfsMountOptions(port)} " +
            "${nfsExport(host)} $mountPoint"

    /**
     * The comma-separated `-o` list for an NFSv3 mount of a `rclone serve nfs` export.
     *
     * Extracted so the option set is unit-testable on its own — a missing `nolock` here is the
     * difference between a mount that works and one that hangs. Option order is stable so the
     * generated command stays byte-identical between runs.
     *
     * No `ro`: every protocol is served writable, and adding it would contradict the server.
     */
    fun nfsMountOptions(
        port: Int = ServerProtocol.NFS.defaultPort,
    ): String = buildList {
        add("port=$port")
        add("mountport=$port")
        add("nfsvers=3")
        add("tcp")
        add("resvport")
        add("nolock")
    }.joinToString(",")

    /**
     * A single-line `rclone copy` for [config]'s protocol.
     *
     * Uses the connection-string remote form (`:webdav,url='…':`) rather than `--flag` pairs so
     * the whole remote is one token the user can edit in place.
     *
     * The direction depends on the protocol: writable backends push the local folder **to** the
     * device, while a read-only HTTP server can only be pulled **from** it — the remote would
     * reject the upload. That is why the arguments swap places instead of sharing one shape.
     */
    fun buildRcloneCommand(
        config: RcloneConfig,
        address: ClientAddress,
        sampleSource: String = SAMPLE_SOURCE,
    ): String {
        val remote = "\":${buildRemoteSpec(config, address)}:\""

        return if (config.protocol.isReadOnly) {
            "rclone copy $remote $sampleSource --transfers=$TRANSFERS -P"
        } else {
            "rclone copy $sampleSource $remote " +
                "--transfers=$TRANSFERS --modify-window=$MODIFY_WINDOW -P"
        }
    }

    private fun buildRemoteSpec(config: RcloneConfig, address: ClientAddress): String {
        val shape = config.protocol.remoteSpec

        val options = buildList {
            val urlOption = shape.addressOption
            if (urlOption != null) {
                add("$urlOption='${escapeOption(address.url)}'")

                // "other" makes rclone send plain, standard WebDAV verbs instead of
                // Nextcloud/ownCloud-specific ones. The http backend has no `vendor` concept.
                if (shape == RemoteSpecShape.URL_WITH_VENDOR) add("vendor=other")
            } else {
                // These backends have no `url` option; they take the parts separately.
                add("host='${escapeOption(address.host)}'")
                add("port=${address.port}")
            }

            config.userName?.takeIf { it.isNotBlank() }?.let { add("user='${escapeOption(it)}'") }

            // Every backend password option requires the obscured form, never the plain text.
            obscuredForBackend(config)?.let { add("pass='${escapeOption(it)}'") }
        }

        return "${shape.backend},${options.joinToString(",")}"
    }

    // --- credentials ----------------------------------------------------------------------

    /** The password as a human reads it, when it can be recovered. */
    private fun plainPassword(config: RcloneConfig): String? = when (config.protocol) {
        ServerProtocol.RSYNC, ServerProtocol.NFS -> null

        ServerProtocol.WEBDAV, ServerProtocol.HTTP -> config.password?.takeIf { it.isNotBlank() }

        ServerProtocol.SFTP -> config.password
            ?.takeIf { it.isNotBlank() }
            ?.let { ServerCredentialsGenerator.reveal(it) }
    }

    /**
     * The `pass` option for [config]'s backend, always in rclone's obscured form.
     *
     * SFTP already stores the obscured value (rclone refuses plain text there). WebDAV and HTTP
     * store the plain text, so it is obscured here — with rclone's own key, because the client's
     * `rclone` is what has to decrypt it. NFS has no password option at all.
     */
    private fun obscuredForBackend(config: RcloneConfig): String? = when (config.protocol) {
        ServerProtocol.SFTP -> config.password?.takeIf { it.isNotBlank() }

        ServerProtocol.WEBDAV, ServerProtocol.HTTP -> config.password
            ?.takeIf { it.isNotBlank() }
            ?.let { ServerCredentialsGenerator.obscure(it) }

        ServerProtocol.RSYNC, ServerProtocol.NFS -> null
    }

    // --- formatting helpers ---------------------------------------------------------------

    private fun nfsExport(host: String): String = "$host:/"

    /** Inlines credentials the way Finder, Explorer and browsers expect them. */
    private fun withUserInfo(url: String, userName: String?, password: String?): String {
        if ((userName == null) || (password == null)) return url

        val separator = url.indexOf("://")
        if (separator < 0) return url

        val scheme = url.substring(0, separator + 3)
        val rest = url.substring(separator + 3)
        return "$scheme${percentEncode(userName)}:${percentEncode(password)}@$rest"
    }

    /** Percent-encodes everything that would otherwise break an inline userinfo section. */
    private fun percentEncode(value: String): String = buildString {
        value.toByteArray(Charsets.UTF_8).forEach { byte ->
            val code = byte.toInt() and 0xFF
            val isUnreserved = code in 'a'.code..'z'.code ||
                code in 'A'.code..'Z'.code ||
                code in '0'.code..'9'.code ||
                code == '-'.code || code == '.'.code || code == '_'.code || code == '~'.code

            if (isUnreserved) {
                append(code.toChar())
            } else {
                append('%').append("%02X".format(byte))
            }
        }
    }

    private fun escapeOption(value: String): String = value.replace("'", "''")
}
