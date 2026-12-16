package com.example.mux.process.rclone

/** `rclone --vfs-cache-mode` values. */
enum class VfsCacheMode(val value: String) {
    OFF("off"),
    MINIMAL("minimal"),
    WRITES("writes"),
    FULL("full"),
    ;

    val hasWrites: Boolean get() = this == WRITES || this == FULL

    companion object {
        fun fromValue(value: String?): VfsCacheMode =
            entries.firstOrNull { it.value.equals(value?.trim(), ignoreCase = true) } ?: OFF
    }
}

/**
 * Everything the two daemons need, in one persisted snapshot.
 *
 * The two daemons are independent processes with independent *kinds* of setting, so each keeps
 * its own model: [rclone] holds the `rclone serve <protocol>` configuration and [rsync] holds the
 * standalone `rsync --daemon` configuration. Nothing is derived from the other side, which is why
 * there is no `asRsyncConfig` conversion and no shared credential/port field to reinterpret.
 *
 * @property rclone the `rclone serve <protocol>` settings.
 * @property rsync the standalone `rsync --daemon` settings.
 */
data class ServerSettings(
    val rclone: RcloneConfig = RcloneConfig(),
    val rsync: RsyncSettings = RsyncSettings(),
)

/**
 * Settings for `rclone serve <protocol>`.
 *
 * @param rootPath local directory exposed to clients.
 * @param protocol which backend to serve; also decides the tunnel protocol and default port.
 * @param port loopback port bound by the server and forwarded by the Tuna tunnel. This is the
 *   rclone server's own port only — the rsync daemon keeps its port in [RsyncSettings.port].
 * @param userName HTTP Basic / SFTP user name. Leave `null` (together with [password]) for a
 *   passwordless server; that is only acceptable on a trusted local Wi-Fi.
 * @param password the credential's second half. **Encoding depends on [protocol]**: SFTP only
 *   accepts an *obscured* value (`rclone obscure <plain>`), WebDAV takes the plain text.
 * @param vfsCacheMode rclone's VFS cache. [VfsCacheMode.OFF] streams straight through, which is
 *   what large sequential transfers want; NFS lifts it to a writable mode, see
 *   [effectiveVfsCacheMode].
 * @param tunnelSubdomain preferred Tuna subdomain, so the public URL is predictable instead of
 *   random. `null` lets Tuna pick.
 * @param extraFlags raw extra argv tokens, appended verbatim.
 */
data class RcloneConfig(
    val rootPath: String = "",
    val protocol: ServerProtocol = ServerProtocol.SFTP,
    val port: Int = protocol.defaultPort,
    val userName: String? = null,
    val password: String? = null,
    val vfsCacheMode: VfsCacheMode = VfsCacheMode.OFF,
    val tunnelSubdomain: String? = null,
    val extraFlags: List<String> = emptyList(),
) {

    /**
     * `true` when either half of the credential pair is missing.
     *
     * rclone silently serves without auth when only one of `--user`/`--pass` can be emitted, so a
     * single missing half is just as anonymous as both. This is `||` — and
     * [RsyncSettings.isAnonymous] uses the same rule so the two cards cannot disagree about what
     * "anonymous" means.
     */
    val isPasswordless: Boolean
        get() = userName.isNullOrBlank() || password.isNullOrBlank()

    val effectiveVfsCacheMode: VfsCacheMode
        get() = protocol.minimumWriteCacheMode
            ?.takeIf { !vfsCacheMode.hasWrites }
            ?: vfsCacheMode

    /** The port this server actually binds and the tunnel forwards. */
    val listeningPort: Int get() = port

    companion object {
        val PORT_RANGE = 1024..65535

        val WELL_KNOWN_DEFAULT_PORTS = ServerProtocol.entries.map { it.defaultPort }.toSet()
    }
}

/**
 * Settings for the independent `rsync --daemon`.
 */
data class RsyncSettings(
    val moduleName: String = DEFAULT_RSYNC_MODULE,
    val path: String? = null,
    val userName: String? = null,
    val password: String? = null,
    val port: Int = ServerProtocol.RSYNC.defaultPort,
) {
    /** [moduleName] reduced to a legal ini section name and `rsync://` path segment. */
    val safeModuleName: String
        get() = moduleName
            .trim()
            .filter { it.isLetterOrDigit() || it == '_' || it == '-' }
            .takeIf { it.isNotEmpty() }
            ?: DEFAULT_RSYNC_MODULE

    val isAnonymous: Boolean
        get() = userName.isNullOrBlank() || password.isNullOrBlank()

    fun rootPath(fallbackRootPath: String): String =
        path?.takeIf { it.isNotBlank() } ?: fallbackRootPath

    companion object {
        const val DEFAULT_RSYNC_MODULE = "mux"
    }
}
