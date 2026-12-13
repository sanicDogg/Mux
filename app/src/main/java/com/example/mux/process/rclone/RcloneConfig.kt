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

    companion object {
        val PORT_RANGE = 1024..65535
    }
}
