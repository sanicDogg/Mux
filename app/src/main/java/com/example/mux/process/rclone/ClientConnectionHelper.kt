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
 * @param rcloneCommand copy-paste CLI command for scripted backups.
 * @param userName / [password] credentials to show as separate copyable fields; [password] is
 *   `null` when only an obscured (non-reversible) value is available.
 * @param summary short subtitle, e.g. `WebDAV · Local Wi-Fi · port 8080`.
 */
data class ClientConnectionDetails(
    val route: ConnectionRoute,
    val protocol: ServerProtocol,
    val url: String,
    val rcloneCommand: String,
    val userName: String?,
    val password: String?,
    val summary: String,
) {
    val isAuthenticated: Boolean get() = userName != null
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

    fun forLocal(config: RcloneConfig, host: String?): ClientConnectionDetails? =
        host?.takeIf { it.isNotBlank() }?.let { build(ConnectionRoute.Local(it), config) }

    fun forTuna(config: RcloneConfig, endpoint: TunaPublicUrl?): ClientConnectionDetails? =
        endpoint?.let { build(ConnectionRoute.Tuna(it), config) }

    /** Convenience: the local route wins when it exists, Tuna is the fallback. */
    fun preferred(
        config: RcloneConfig,
        localHost: String?,
        tunaEndpoint: TunaPublicUrl?,
    ): ClientConnectionDetails? =
        forLocal(config, localHost) ?: forTuna(config, tunaEndpoint)

    private fun build(route: ConnectionRoute, config: RcloneConfig): ClientConnectionDetails {
        val userName = config.userName?.takeIf { it.isNotBlank() }
        val plainPassword = plainPassword(config)
        val baseUrl = baseUrl(route, config)

        return ClientConnectionDetails(
            route = route,
            protocol = config.protocol,
            url = withUserInfo(baseUrl, userName, plainPassword),
            rcloneCommand = buildRcloneCommand(config, baseUrl),
            userName = userName,
            password = plainPassword,
            summary = "${config.protocol.label} · ${route.label} · port ${config.port}",
        )
    }

    private fun baseUrl(route: ConnectionRoute, config: RcloneConfig): String = when (route) {
        is ConnectionRoute.Local -> when (config.protocol) {
            ServerProtocol.WEBDAV -> "http://${route.host}:${config.port}"
            ServerProtocol.SFTP -> "sftp://${route.host}:${config.port}"
        }

        is ConnectionRoute.Tuna -> when (config.protocol) {
            // An HTTP tunnel terminates TLS for us, so Tuna's own URL is the one to paste.
            ServerProtocol.WEBDAV -> route.endpoint.url
            // A TCP tunnel just forwards a port; the scheme has to be rebuilt around it.
            ServerProtocol.SFTP -> "sftp://${route.endpoint.authority}"
        }
    }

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
     * A single-line `rclone copy` that mirrors a local folder onto the device.
     *
     * Uses the connection-string remote form (`:webdav,url='…':`) rather than `--flag` pairs so
     * the whole destination is one token the user can edit in place.
     */
    fun buildRcloneCommand(
        config: RcloneConfig,
        baseUrl: String,
        sampleSource: String = SAMPLE_SOURCE,
    ): String {
        val backend = config.protocol.backend
        val options = buildList {
            when (config.protocol) {
                ServerProtocol.WEBDAV -> {
                    add("url='${escapeOption(stripScheme(baseUrl))}'")
                    // "other" makes rclone send plain, standard WebDAV verbs instead of
                    // Nextcloud/ownCloud-specific ones.
                    add("vendor=other")
                }

                ServerProtocol.SFTP -> {
                    add("host='${escapeOption(baseUrl.substringAfter("://").substringBefore(":"))}'")
                    add("port=${config.port}")
                }
            }

            config.userName?.takeIf { it.isNotBlank() }?.let { add("user='${escapeOption(it)}'") }

            // Every backend password option requires the obscured form, never the plain text.
            obscuredForBackend(config)?.let { add("pass='${escapeOption(it)}'") }
        }

        return "rclone copy $sampleSource :$backend,${options.joinToString(",")}: " +
            "--transfers=$TRANSFERS --modify-window=$MODIFY_WINDOW"
    }

    /** The password as a human reads it, when it can be recovered. */
    private fun plainPassword(config: RcloneConfig): String? = when (config.protocol) {
        ServerProtocol.WEBDAV -> config.password?.takeIf { it.isNotBlank() }
        ServerProtocol.SFTP -> config.password
            ?.takeIf { it.isNotBlank() }
            ?.let { ServerCredentialsGenerator.reveal(it) }
    }

    /**
     * The `pass` option for [config]'s backend, always in rclone's obscured form.
     *
     * SFTP already stores the obscured value (rclone refuses plain text there). WebDAV stores the
     * plain text, so it is obscured here — with rclone's own key, because the client's `rclone` is
     * what has to decrypt it.
     */
    private fun obscuredForBackend(config: RcloneConfig): String? = when (config.protocol) {
        ServerProtocol.SFTP -> config.password?.takeIf { it.isNotBlank() }
        ServerProtocol.WEBDAV -> config.password
            ?.takeIf { it.isNotBlank() }
            ?.let { ServerCredentialsGenerator.obscure(it) }
    }

    /** Drops the `http(s)://` prefix; rclone wants a bare `host:port` URL. */
    private fun stripScheme(url: String): String = url.substringAfter("://", url)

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

    /** rclone's connection-string parser treats `,` and `'` as delimiters. */
    private fun escapeOption(value: String): String =
        value.replace("'", "''").replace(",", "\\,")
}
