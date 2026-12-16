package com.example.mux.process.rclone

import com.example.mux.process.model.ProcessTag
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
 * Which binary serves a [ServerProtocol].
 *
 * Almost every protocol is an `rclone serve <backend>` backend, which is why they all share one
 * process, one config file and one command builder. rsync is the exception: rclone has no rsync
 * backend, so it needs its own daemon, its own `rsyncd.conf` and its own [ProcessTag].
 */
enum class ServedBy {
    /** `rclone serve <backend>`, driven by [RcloneProcessController]. */
    RCLONE,

    /** The standalone `rsync --daemon`, driven by `RsyncDaemonController`. */
    RSYNC,
}

/**
 * How a client's connection string must be assembled by `ClientConnectionHelper`.
 *
 * This is metadata about the *client-side* rclone backend, not about the server. It exists so the
 * helper can emit a correct connection string from structured values instead of re-deriving host
 * and port by chopping up an already-formatted URL.
 *
 * @property backend rclone's client-side backend name, which is also the
 *   `rclone serve <backend>` token.
 * @property addressOption the backend option that carries the whole `scheme://host:port` URL, or
 *   `null` when the backend takes `host` + `port` as separate options (`sftp`, `nfs`, `rsync`).
 *   WebDAV can also be driven by `--webdav-url`, but the explicit `url` form is used here.
 */
enum class RemoteSpecShape(
    val backend: String,
    val addressOption: String?,
) {
    /** `:webdav,url='…',vendor=other:`. */
    URL_WITH_VENDOR("webdav", "url"),

    /** `:http,url='…':` — a read-only browser server with no `vendor` concept. */
    URL("http", "url"),

    /** `:sftp,host='…',port=…:` */
    HOST_PORT("sftp", null),

    /** `:nfs,host='…',port=…:` */
    HOST_PORT_NFS("nfs", null),

    /** `:rsync,host='…',port=…:` — the only shape that emits an `rsync://` destination. */
    HOST_PORT_RSYNC("rsync", null),
}

/**
 * A file-transfer protocol Mux can expose the device's storage over.
 *
 * Most values map 1:1 onto `rclone serve <backend>` ([backend] is the literal argv token), which
 * keeps the command builder, the Tuna tunnel alignment and the client-connection helper in sync.
 * [ServedBy.RSYNC] protocols bypass rclone entirely — see [servedBy].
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
 * @param supportsAuthentication whether the daemon accepts `--user`/`--pass`. When `false` the
 *   credential controls are hidden and the flags are never emitted — rclone aborts with
 *   `unknown flag` before binding the port, so borrowing another backend's flag is a hard
 *   startup failure rather than a no-op.
 * @param servedBy which binary runs this protocol. Defaults to [ServedBy.RCLONE]; rsync is the
 *   only protocol that needs a different daemon.
 * @param clientUrlScheme the scheme to paste into a browser/Finder, or `null` for NFS, whose
 *   export path is `host:/` with the port carried in the mount options.
 * @param remoteSpec how `ClientConnectionHelper` assembles this protocol's rclone connection
 *   string.
 */
enum class ServerProtocol(
    val backend: String,
    val defaultPort: Int,
    val tunnelProtocol: TunnelProtocol?,
    val label: String,
    val direction: TransferDirection = TransferDirection.BIDIRECTIONAL,
    val supportsAuthentication: Boolean = true,
    val servedBy: ServedBy = ServedBy.RCLONE,
    val clientUrlScheme: String? = null,
    val remoteSpec: RemoteSpecShape = RemoteSpecShape.HOST_PORT,
) {
    /** `rclone serve sftp` — Finder, WinSCP, `sshfs`, `rclone mount`. */
    SFTP(
        backend = "sftp",
        defaultPort = 2022,
        tunnelProtocol = TunnelProtocol.TCP,
        label = "SFTP",
        clientUrlScheme = "sftp",
        remoteSpec = RemoteSpecShape.HOST_PORT,
    ),

    /** `rclone serve webdav` — Finder `⌘K`, Windows Explorer, browsers, `rclone copy`. */
    WEBDAV(
        backend = "webdav",
        defaultPort = 8080,
        tunnelProtocol = TunnelProtocol.HTTP,
        label = "WebDAV",
        clientUrlScheme = "http",
        remoteSpec = RemoteSpecShape.URL_WITH_VENDOR,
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
        clientUrlScheme = "http",
        remoteSpec = RemoteSpecShape.URL,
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
        remoteSpec = RemoteSpecShape.HOST_PORT_NFS,
    ),

    /**
     * `rsync --daemon` — `rsync -av ./PhoneBackup rsync://<device-ip>:8873/mux/`, which resumes
     * interrupted transfers and sends only changed blocks, so it is the cheapest way to sync a
     * large photo library over Wi-Fi.
     *
     * rclone has no rsync backend, so this is served by its own process ([ServedBy.RSYNC]) and
     * configured through a generated `rsyncd.conf` rather than argv flags.
     *
     * The port is 8873 rather than rsync's IANA 873 because 873 is below 1024: binding it would
     * need `CAP_NET_BIND_SERVICE`, which apps never hold. 8873 is above the privileged range, so
     * an unprivileged app UID can bind it, and clients pass `--port 8873`.
     *
     * `[backend]` is `rsync` because that is also rclone's *client-side* backend name, which
     * keeps `ClientConnectionHelper` able to build a connection string for it.
     */
    RSYNC(
        backend = "rsync",
        defaultPort = 8873,
        tunnelProtocol = TunnelProtocol.TCP,
        label = "rsync",
        servedBy = ServedBy.RSYNC,
        clientUrlScheme = "rsync",
        remoteSpec = RemoteSpecShape.HOST_PORT_RSYNC,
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

    /** `true` when this protocol is served by the standalone rsync daemon rather than rclone. */
    val isRsyncDaemon: Boolean get() = servedBy == ServedBy.RSYNC

    /**
     * The process that serves this protocol, so callers can start, stop and watch the right one.
     *
     * Derived from [servedBy] rather than being a constructor parameter: a protocol cannot be
     * served by one binary under the other binary's tag.
     */
    val processTag: ProcessTag
        get() = when (servedBy) {
            ServedBy.RCLONE -> ProcessTag.RCLONE
            ServedBy.RSYNC -> ProcessTag.RSYNC
        }

    /**
     * The port rsync's daemon actually binds.
     *
     * A standalone `rsyncd` cannot be told to listen elsewhere without editing the config, so the
     * daemon is always pinned to the protocol default rather than the configured
     * `RcloneConfig.port`.
     */
    val daemonPort: Int get() = defaultPort

    companion object {
        /** Parses a persisted value, falling back to [SFTP] for unknown/legacy input. */
        fun fromName(value: String?): ServerProtocol =
            entries.firstOrNull { it.name.equals(value?.trim(), ignoreCase = true) } ?: SFTP
    }
}
