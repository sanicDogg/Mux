package com.example.mux.process.rclone

import com.example.mux.process.tuna.TunnelProtocol

/**
 * A file-transfer protocol Mux can expose the device's storage over.
 *
 * Every value maps 1:1 onto `rclone serve <backend>` ([backend] is the literal argv token), so
 * adding a protocol — e.g. `RSYNC("rsync", 873, TunnelProtocol.TCP)` — automatically updates the
 * command builder, the Tuna tunnel alignment and the client-connection helper.
 *
 * @param backend the `rclone serve <backend>` token.
 * @param defaultPort the loopback port the server binds to, **and** the port the Tuna tunnel
 *   forwards (they must match or the tunnel forwards to nothing).
 * @param tunnelProtocol how the tunnel exposes that port to the internet. WebDAV is plain
 *   HTTP (`tuna http 8080`), SFTP is raw TCP (`tuna tcp 2022`).
 * @param label short human-readable name for the UI.
 */
enum class ServerProtocol(
    val backend: String,
    val defaultPort: Int,
    val tunnelProtocol: TunnelProtocol,
    val label: String,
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
    ;

    companion object {
        /** Parses a persisted value, falling back to [SFTP] for unknown/legacy input. */
        fun fromName(value: String?): ServerProtocol =
            entries.firstOrNull { it.name.equals(value?.trim(), ignoreCase = true) } ?: SFTP
    }
}
