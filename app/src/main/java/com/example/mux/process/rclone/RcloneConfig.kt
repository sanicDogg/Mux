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
 * Settings for `rclone serve <protocol>`.
 *
 * @param rootPath local directory exposed to clients.
 * @param protocol which backend to serve; also decides the tunnel protocol and default port.
 * @param port loopback port bound by the server and forwarded by the Tuna tunnel.
 * @param userName HTTP Basic / SFTP user name. Leave `null` (together with [password]) for a
 *   passwordless server; that is only acceptable on a trusted local Wi-Fi.
 * @param password the credential's second half. **Encoding depends on [protocol]**: SFTP only
 *   accepts an *obscured* value (`rclone obscure <plain>`), WebDAV takes the plain text.
 * @param vfsCacheMode rclone's VFS cache. [VfsCacheMode.OFF] streams straight through, which is
 *   what large sequential transfers want; NFS lifts it to a writable mode, see
 *   [effectiveVfsCacheMode].
 * @param tunnelSubdomain preferred Tuna subdomain, so the public URL is predictable instead of
 *   random. `null` lets Tuna pick.
 * @param rsync settings for the independent `rsync --daemon`, which runs beside the rclone server
 *   and therefore cannot share its protocol, port or credentials.
 */
data class RcloneConfig(
    val rootPath: String,
    val protocol: ServerProtocol = ServerProtocol.SFTP,
    val port: Int = protocol.defaultPort,
    val userName: String? = null,
    val password: String? = null,
    val vfsCacheMode: VfsCacheMode = VfsCacheMode.OFF,
    val tunnelSubdomain: String? = null,
    val extraFlags: List<String> = emptyList(),
    val rsync: RsyncSettings = RsyncSettings(),
) {

    /**
     * `true` when neither half of the credential pair is set. rclone then serves anonymously
     * (WebDAV) or unsafe-defaults (SFTP invents a random password unless `--no-auth` is passed).
     */
    val isPasswordless: Boolean
        get() = userName.isNullOrBlank() && password.isNullOrBlank()

    val effectiveVfsCacheMode: VfsCacheMode
        get() = protocol.minimumWriteCacheMode
            ?.takeIf { !vfsCacheMode.hasWrites }
            ?: vfsCacheMode

    val listeningPort: Int
        get() = if (protocol.isRsyncDaemon) protocol.daemonPort else port

    val asRsyncConfig: RcloneConfig
        get() = copy(
            protocol = ServerProtocol.RSYNC,
            port = ServerProtocol.RSYNC.daemonPort,
            userName = rsync.userName,
            password = rsync.password,
            rootPath = rsyncRootPath,
        )

    val rsyncRootPath: String
        get() = rsync.path?.takeIf { it.isNotBlank() } ?: rootPath

    companion object {
        val PORT_RANGE = 1024..65535

        val WELL_KNOWN_DEFAULT_PORTS = ServerProtocol.entries.map { it.defaultPort }.toSet()

        const val DEFAULT_RSYNC_MODULE = "mux"
    }
}

/**
 * Settings for the independent `rsync --daemon`.
 *
 * Deliberately separate from [RcloneConfig.userName]/[RcloneConfig.password]: those hold a value
 * encoded for the *rclone* backend (obscured for SFTP, plain for WebDAV), while `rsyncd.conf`
 * accepts nothing but plain text. Sharing one field would silently hand rclone's obscured blob to
 * rsync and break every authenticated transfer.
 *
 * @param moduleName the `[module]` section in `rsyncd.conf`, and the path segment clients use
 *   (`rsync://host:8873/<module>/`).
 * @param path the directory this module exports, or `null` to inherit [RcloneConfig.rootPath].
 *   `rsyncd` is given the resolved target as `path =` in `rsyncd.conf`, so this is a real
 *   filesystem path — never a `content://` tree URI from the system folder picker.
 * @param userName client user name, or `null` for an anonymous module.
 * @param password plain-text secret stored in a 0600 `rsyncd.secrets` file.
 */
data class RsyncSettings(
    val moduleName: String = RcloneConfig.DEFAULT_RSYNC_MODULE,
    val path: String? = null,
    val userName: String? = null,
    val password: String? = null,
) {
    val safeModuleName: String
        get() = moduleName
            .trim()
            .filter { it.isLetterOrDigit() || it == '_' || it == '-' }
            .takeIf { it.isNotEmpty() }
            ?: RcloneConfig.DEFAULT_RSYNC_MODULE

    val isAnonymous: Boolean
        get() = userName.isNullOrBlank() || password.isNullOrBlank()
}
