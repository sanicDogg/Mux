package com.example.mux.process.rclone

import com.example.mux.process.tuna.TunaPublicUrl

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
 * Deliberately free of Android types so the exact strings shown to the user are unit-testable.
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

    private fun build(route: ConnectionRoute, config: RcloneConfig): ClientConnectionDetails {
        val userName = if (config.protocol.isRsyncDaemon) config.rsync.userName else config.userName
            ?.takeIf { it.isNotBlank() }
            ?.takeIf { config.protocol.supportsAuthentication }
        val plainPassword = plainPassword(config)
        val baseUrl = baseUrl(route, config)

        return ClientConnectionDetails(
            route = route,
            protocol = config.protocol,
            url = if (config.protocol.isRsyncDaemon) {
                "$baseUrl/${config.rsync.safeModuleName}"
            } else {
                withUserInfo(baseUrl, userName, plainPassword)
            },
            command = command(config, baseUrl),
            userName = userName,
            password = plainPassword,
            summary = "${config.protocol.label} · ${route.label} · port ${config.listeningPort}",
        )
    }

    private fun command(config: RcloneConfig, baseUrl: String): String =
        when (config.protocol) {
            ServerProtocol.NFS -> buildNfsMountCommand(
                host = baseUrl.substringBefore(":"),
                port = config.port,
            )

            ServerProtocol.RSYNC -> buildRsyncCommand(config, baseUrl)

            ServerProtocol.WEBDAV, ServerProtocol.HTTP, ServerProtocol.SFTP ->
                buildRcloneCommand(config, baseUrl)
        }

    /**
     * A push to the rsync daemon, ready to paste into a shell.
     *
     * `--partial --progress` is what makes rsync worth having over WebDAV here: an interrupted
     * photo sync resumes instead of restarting, and only changed blocks move on the next run.
     * The trailing slash on `$sampleSource` is deliberately absent so the folder itself is created
     * inside the module rather than its contents being merged into the module root.
     */
    fun buildRsyncCommand(
        config: RcloneConfig,
        baseUrl: String,
        sampleSource: String = SAMPLE_SOURCE,
    ): String {
        val userPrefix = config.userName
            ?.takeIf { it.isNotBlank() && config.protocol.supportsAuthentication }
            ?.let { "${percentEncode(it)}@" }
            .orEmpty()
        val destination = baseUrl.substringAfter("://")

        return "rsync -av --partial --progress $sampleSource " +
            "rsync://$userPrefix${destination}/${config.rsync.safeModuleName}/"
    }

    private fun baseUrl(route: ConnectionRoute, config: RcloneConfig): String = when (route) {
        is ConnectionRoute.Local -> when (config.protocol) {
            // WebDAV and HTTP are both plain HTTP servers; a browser cannot speak sftp://.
            ServerProtocol.WEBDAV, ServerProtocol.HTTP -> "http://${route.host}:${config.port}"
            ServerProtocol.SFTP -> "sftp://${route.host}:${config.port}"
            // An NFS export is `host:/` — the port travels in the mount options, not the address.
            ServerProtocol.NFS -> nfsExport(route.host)
            // The daemon's port is the protocol default, never the configured rclone port.
            ServerProtocol.RSYNC -> "rsync://${route.host}:${config.listeningPort}"
        }

        is ConnectionRoute.Tuna -> when (config.protocol) {
            // An HTTP tunnel terminates TLS for us, so Tuna's own URL is the one to paste.
            ServerProtocol.WEBDAV, ServerProtocol.HTTP -> route.endpoint.url
            // A TCP tunnel just forwards a port; the scheme has to be rebuilt around it.
            ServerProtocol.SFTP -> "sftp://${route.endpoint.authority}"
            ServerProtocol.RSYNC -> "rsync://${route.endpoint.authority}"
            // Unreachable: forTuna() refuses protocols that declare no tunnel mode.
            ServerProtocol.NFS -> nfsExport(route.endpoint.host)
        }
    }

    private fun nfsExport(host: String): String = "$host:/"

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

    /** Inlines credentials the way Finder, Explorer and browsers expect them. */
    private fun withUserInfo(url: String, userName: String?, password: String?): String {
        if ((userName == null) || (password == null)) return url

        val separator = url.indexOf("://")
        if (separator < 0) return url

        val scheme = url.substring(0, separator + 3)
        val rest = url.substring(separator + 3)
        return "$scheme${percentEncode(userName)}:${percentEncode(password)}@$rest"
    }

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
        baseUrl: String,
        sampleSource: String = SAMPLE_SOURCE,
    ): String {
        val remote = "\":${buildRemoteSpec(config, baseUrl)}:\""

        return if (config.protocol.isReadOnly) {
            "rclone copy $remote $sampleSource --transfers=$TRANSFERS -P"
        } else {
            "rclone copy $sampleSource $remote " +
                "--transfers=$TRANSFERS --modify-window=$MODIFY_WINDOW -P"
        }
    }

    /** The `backend,option=value,…` body of the connection string, unquoted. */
    private fun buildRemoteSpec(config: RcloneConfig, baseUrl: String): String {
        val options = buildList {
            when (config.protocol) {
                ServerProtocol.WEBDAV -> {
                    add("url='${escapeOption(baseUrl)}'")
                    // "other" makes rclone send plain, standard WebDAV verbs instead of
                    // Nextcloud/ownCloud-specific ones.
                    add("vendor=other")
                }

                // The http and sftp backends have no `vendor` concept; both take url/host+port.
                ServerProtocol.HTTP -> add("url='${escapeOption(baseUrl)}'")

                // These backends have no `url` option; they take the parts separately.
                ServerProtocol.SFTP, ServerProtocol.NFS, ServerProtocol.RSYNC -> {
                    add("host='${escapeOption(baseUrl.substringAfter("://").substringBefore(":"))}'")
                    add("port=${config.listeningPort}")
                }
            }

            config.userName?.takeIf { it.isNotBlank() }?.let { add("user='${escapeOption(it)}'") }

            // Every backend password option requires the obscured form, never the plain text.
            obscuredForBackend(config)?.let { add("pass='${escapeOption(it)}'") }
        }

        return "${config.protocol.backend},${options.joinToString(",")}"
    }

    /** The password as a human reads it, when it can be recovered. */
    private fun plainPassword(config: RcloneConfig): String? = when (config.protocol) {
        ServerProtocol.RSYNC -> config.rsync.password?.takeIf { it.isNotBlank() }

        ServerProtocol.WEBDAV, ServerProtocol.HTTP ->
            config.password?.takeIf { it.isNotBlank() }

        ServerProtocol.SFTP -> config.password
            ?.takeIf { it.isNotBlank() }
            ?.let { ServerCredentialsGenerator.reveal(it) }

        ServerProtocol.NFS -> null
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
        ServerProtocol.RSYNC -> config.rsync.password
            ?.takeIf { it.isNotBlank() }
            ?.let { ServerCredentialsGenerator.obscure(it) }
        ServerProtocol.NFS -> null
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
