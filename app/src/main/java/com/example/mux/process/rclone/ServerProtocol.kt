package com.example.mux.process.rclone

import com.example.mux.process.tuna.TunnelProtocol

/**
 * Which way a client moves data over a [ServerProtocol].
 */
enum class TransferDirection {
    /** The client may read **and** write: backups, uploads, renames. */
    BIDIRECTIONAL,

    /** The client may only read. Used by browser-oriented protocols like plain HTTP. */
    READ_ONLY,
}

/**
 * A file-transfer protocol Mux can expose the device's storage over.
 *
 * Every value maps 1:1 onto `rclone serve <backend>` ([backend] is the literal argv token), so
 * adding a protocol — e.g. `RSYNC("rsync", 873, TunnelProtocol.TCP)` — automatically updates the
 * command builder, the Tuna tunnel alignment and the client-connection helper.
 *
 * @param backend the `rclone serve <backend>` token, which is also rclone's backend name on the
 *   client side (used to build the connection string).
 * @param defaultPort the loopback port the server binds to, **and** the port the Tuna tunnel
 *   forwards (they must match or the tunnel forwards to nothing).
 * @param tunnelProtocol how the tunnel exposes that port to the internet. WebDAV and HTTP are
 *   plain HTTP (`tuna http 8080`), SFTP is raw TCP (`tuna tcp 2022`).
 * @param label short human-readable name for the UI.
 * @param direction whether a client can write back; decides which way `rclone copy` runs.
 */
enum class ServerProtocol(
    val backend: String,
    val defaultPort: Int,
    val tunnelProtocol: TunnelProtocol,
    val label: String,
    val direction: TransferDirection = TransferDirection.BIDIRECTIONAL,
) {
    /** `rclone serve sftp` — Finder, WinSCP, `sshfs`, `rclone mount`. */
    SFTP(
        backend = "sftp",
        defaultPort = 2022,
        tunnelProtocol = TunnelProtocol.TCP,
        label = "SFTP",
    ),

    /** `rclone serve webdav` — Finder `⌘K`, Windows Explorer, browsers, `rclone copy`. */
    WEBDAV(
        backend = "webdav",
        defaultPort = 8080,
        tunnelProtocol = TunnelProtocol.HTTP,
        label = "WebDAV",
    ),

    /**
     * `rclone serve http` — a plain read-only web server: browse and download in any browser,
     * stream media, or pull files with `curl`/`wget`/`rclone copy`. No uploads, no deletes.
     */
    HTTP(
        backend = "http",
        defaultPort = 8080,
        tunnelProtocol = TunnelProtocol.HTTP,
        label = "HTTP",
        direction = TransferDirection.READ_ONLY,
    ),
    ;

    /** `true` when a client can only read, so transfers must be pulled *from* the device. */
    val isReadOnly: Boolean get() = direction == TransferDirection.READ_ONLY

    /** `true` when `rclone serve <backend> --pass` expects the obscured form rather than plain. */
    val requiresObscuredServerPassword: Boolean get() = this == SFTP

    companion object {
        /** Parses a persisted value, falling back to [SFTP] for unknown/legacy input. */
        fun fromName(value: String?): ServerProtocol =
            entries.firstOrNull { it.name.equals(value?.trim(), ignoreCase = true) } ?: SFTP
    }
}
