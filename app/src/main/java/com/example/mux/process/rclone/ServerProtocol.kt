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
 * @param tunnelProtocol how the tunnel exposes that port to the internet, or `null` when the
 *   protocol must not be tunnelled. WebDAV and HTTP are plain HTTP (`tuna http 8080`), SFTP is
 *   raw TCP (`tuna tcp 2022`).
 * @param label short human-readable name for the UI.
 * @param direction whether a client can write back; decides which way `rclone copy` runs.
 * @param supportsAuthentication whether `rclone serve <backend>` accepts `--user`/`--pass`. When
 *   `false` the credential controls are hidden and the flags are never emitted — rclone aborts
 *   with `unknown flag` before binding the port, so borrowing another backend's flag is a hard
 *   startup failure rather than a no-op.
 */
enum class ServerProtocol(
    val backend: String,
    val defaultPort: Int,
    val tunnelProtocol: TunnelProtocol?,
    val label: String,
    val direction: TransferDirection = TransferDirection.BIDIRECTIONAL,
    val supportsAuthentication: Boolean = true,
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

    /**
     * `rclone serve nfs` — an NFSv3 export the OS mounts natively with `mount -t nfs`, which is
     * what makes the device show up as a real drive on Linux and macOS instead of a `⌘K` bookmark.
     *
     * NFS carries no authentication: a client is identified only by the UID/GID in its RPC
     * headers, and rclone serves every caller. [supportsAuthentication] is therefore `false`, and
     * the Tuna tunnel is withheld ([tunnelProtocol] `null`) — a public URL for an unauthenticated,
     * read-write filesystem would hand the device's storage to anyone holding the link.
     *
     * 2049 is above 1024, so an unprivileged app UID can bind it without any capability
     * (a port below 1024 would need `CAP_NET_BIND_SERVICE`, which apps never hold).
     */
    NFS(
        backend = "nfs",
        defaultPort = 2049,
        tunnelProtocol = null,
        label = "NFS",
        supportsAuthentication = false,
    ),
    ;

    /** `true` when a client can only read, so transfers must be pulled *from* the device. */
    val isReadOnly: Boolean get() = direction == TransferDirection.READ_ONLY

    /** `true` when a public tunnel can safely expose this protocol. */
    val isTunnelAvailable: Boolean get() = tunnelProtocol != null

    val minimumWriteCacheMode: VfsCacheMode?
        get() = if (this == NFS) VfsCacheMode.WRITES else null

    /** `true` when `rclone serve <backend> --pass` expects the obscured form rather than plain. */
    val requiresObscuredServerPassword: Boolean get() = this == SFTP

    companion object {
        /** Parses a persisted value, falling back to [SFTP] for unknown/legacy input. */
        fun fromName(value: String?): ServerProtocol =
            entries.firstOrNull { it.name.equals(value?.trim(), ignoreCase = true) } ?: SFTP
    }
}
