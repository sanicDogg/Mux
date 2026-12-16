package com.example.mux.process.rclone

import java.io.File
import java.util.Properties

/**
 * Persists [ServerSettings] to a properties file and prepares the served root directory.
 *
 * Every write goes through [updateConfig], which reads, transforms and writes under one lock. The
 * dashboard updates settings from several coroutines (protocol, port, each credential card), so an
 * unguarded read-modify-write could otherwise drop a concurrent change.
 *
 * @param baseDir app private storage root (e.g. `context.filesDir`).
 */
class RcloneConfigManager(
    private val baseDir: File
) {
    val serverDir: File by lazy {
        File(baseDir, "rclone").apply {
            if (!exists()) {
                mkdirs()
            }
        }
    }

    val configFile: File
        get() = File(serverDir, "rclone-serve.properties")

    /**
     * Location of rclone's VFS cache. Kept inside app-private storage: rclone otherwise
     * falls back to the process temp directory, which the app UID cannot write to.
     */
    val vfsCacheDir: File
        get() = File(baseDir, "rclone-vfs-cache")

    /** App-private directory served by default when shared storage is not readable. */
    val defaultRootDir: File by lazy {
        File(baseDir, "rclone-root").apply {
            if (!exists()) {
                mkdirs()
            }
        }
    }

    /** Guards the read-modify-write cycle in [updateConfig]. */
    private val lock = Any()

    init {
        if (!configFile.exists()) {
            saveConfig(defaultConfig())
            createReadmeFile()
        }
    }

    fun defaultConfig(): ServerSettings = ServerSettings(
        rclone = RcloneConfig(rootPath = resolveRootPath()),
    )

    /**
     * Picks the directory to serve: shared storage (`/storage/emulated/0`) when it is genuinely
     * readable, otherwise the app-private [defaultRootDir].
     *
     * `File("/storage/emulated/0").canRead()` is **not** a usable probe — the root directory
     * itself lists fine even under scoped storage, while every child (`DCIM`, `Download`, …) stays
     * hidden until the user grants "All files access". Probing a child directory is therefore the
     * only reliable test; if it fails we fall back rather than serving a silently empty tree.
     *
     * @param sharedRoot overridable for tests.
     */
    fun resolveRootPath(sharedRoot: File = SHARED_STORAGE_ROOT): String {
        val probe = File(sharedRoot, PROBE_DIR_NAME)
        val sharedReadable = probe.isDirectory && !probe.list().isNullOrEmpty()
        if (sharedReadable) return sharedRoot.absolutePath

        defaultRootDir.mkdirs()
        return defaultRootDir.absolutePath
    }

    fun createReadmeFile() {
        val readme = File(defaultRootDir, "README.txt")
        if (!readme.exists()) {
            readme.writeText(
                """
                Mux File Server (rclone serve sftp | webdav)
                ============================================

                This app-private directory is served when shared storage is not readable.

                To serve /storage/emulated/0 instead, grant "All files access" for Mux
                in system settings, then pick the storage root again in server settings.

                To set a password, use the in-app credential generator; it writes a
                WebDAV-compatible plain password and, for SFTP, the obscured form that
                rclone requires (rclone only accepts obscured passwords via --pass).
                """.trimIndent()
            )
        }
    }

    // --- persistence ----------------------------------------------------------------------

    fun loadConfig(): ServerSettings {
        if (!configFile.exists()) return defaultConfig()

        val props = Properties()
        configFile.inputStream().buffered().use { props.load(it) }

        val protocol = ServerProtocol.fromName(props.getProperty(KEY_PROTOCOL))

        return ServerSettings(
            rclone = RcloneConfig(
                rootPath = props.required(KEY_ROOT) ?: defaultRootDir.absolutePath,
                protocol = protocol,
                port = (props.getProperty(KEY_PORT) ?: props.getProperty(KEY_PORT_LEGACY))
                    ?.toIntOrNull()
                    ?: protocol.defaultPort,
                userName = props.required(KEY_USER),
                password = props.required(KEY_PASS),
                vfsCacheMode = VfsCacheMode.fromValue(props.getProperty(KEY_VFS_CACHE)),
                tunnelSubdomain = props.required(KEY_TUNNEL_SUBDOMAIN),
                extraFlags = props.getProperty(KEY_EXTRA_FLAGS)
                    ?.split("\n")
                    ?.map { it.trim() }
                    ?.filter { it.isNotEmpty() }
                    ?: emptyList(),
            ),
            rsync = RsyncSettings(
                moduleName = props.required(KEY_RSYNC_MODULE) ?: RsyncSettings.DEFAULT_RSYNC_MODULE,
                path = props.required(KEY_RSYNC_PATH),
                userName = props.required(KEY_RSYNC_USER),
                password = props.required(KEY_RSYNC_PASS),
                port = props.getProperty(KEY_RSYNC_PORT)?.toIntOrNull()
                    ?: ServerProtocol.RSYNC.daemonPort,
            ),
        )
    }

    fun saveConfig(settings: ServerSettings): File {
        val props = Properties().apply {
            val rclone = settings.rclone
            setProperty(KEY_ROOT, rclone.rootPath)
            setProperty(KEY_PROTOCOL, rclone.protocol.name)
            setProperty(KEY_PORT, rclone.port.toString())
            setProperty(KEY_USER, rclone.userName.orEmpty())
            setProperty(KEY_PASS, rclone.password.orEmpty())
            setProperty(KEY_VFS_CACHE, rclone.vfsCacheMode.value)
            setProperty(KEY_TUNNEL_SUBDOMAIN, rclone.tunnelSubdomain.orEmpty())
            setProperty(KEY_EXTRA_FLAGS, rclone.extraFlags.joinToString("\n"))

            val rsync = settings.rsync
            setProperty(KEY_RSYNC_MODULE, rsync.moduleName)
            setProperty(KEY_RSYNC_PATH, rsync.path.orEmpty())
            setProperty(KEY_RSYNC_USER, rsync.userName.orEmpty())
            setProperty(KEY_RSYNC_PASS, rsync.password.orEmpty())
            setProperty(KEY_RSYNC_PORT, rsync.port.toString())
        }

        serverDir.mkdirs()
        configFile.outputStream().buffered()
            .use { props.store(it, "Generated by Mux RcloneConfigManager") }
        return configFile
    }

    fun updateConfig(transform: (ServerSettings) -> ServerSettings): ServerSettings =
        synchronized(lock) {
            val updated = transform(loadConfig())
            saveConfig(updated)
            updated
        }

    fun updateRclone(transform: (RcloneConfig) -> RcloneConfig): ServerSettings =
        updateConfig { it.copy(rclone = transform(it.rclone)) }

    fun updateRsync(transform: (RsyncSettings) -> RsyncSettings): ServerSettings =
        updateConfig { it.copy(rsync = transform(it.rsync)) }

    fun readConfig(): String = if (configFile.exists()) configFile.readText() else ""

    // --- rclone server --------------------------------------------------------------------

    /**
     * Switches the served protocol.
     *
     * The port follows the protocol default **only when it was still the previous protocol's
     * default**; a user-chosen port survives. [RcloneConfig.password] is cleared because its
     * encoding is protocol-specific (SFTP needs the obscured form, WebDAV the plain text), and a
     * port left at 2022 while serving WebDAV would make the tunnel forward to a dead port.
     */
    fun updateProtocol(protocol: ServerProtocol): ServerSettings = updateRclone { current ->
        if (current.protocol == protocol) {
            current
        } else {
            current.copy(
                protocol = protocol,
                port = if (current.port == current.protocol.defaultPort) {
                    protocol.defaultPort
                } else {
                    current.port
                },
                password = null,
            )
        }
    }

    fun updatePort(newPort: Int): ServerSettings =
        updateRclone { it.copy(port = newPort) }

    fun updateRootPath(newRootPath: String): ServerSettings =
        updateRclone { it.copy(rootPath = newRootPath) }

    fun updateCredentials(userName: String?, password: String?): ServerSettings =
        updateRclone {
            it.copy(
                userName = userName.normalized(),
                password = password.normalized(),
            )
        }

    /** Applies [credentials] encoded for the current protocol. */
    fun updateCredentials(credentials: ServerCredentials): ServerSettings =
        updateRclone { credentials.applyTo(it) }

    fun updateVfsCacheMode(mode: VfsCacheMode): ServerSettings =
        updateRclone { it.copy(vfsCacheMode = mode) }

    fun updateTunnelSubdomain(subdomain: String?): ServerSettings =
        updateRclone { it.copy(tunnelSubdomain = subdomain.normalized()) }

    // --- rsync daemon ---------------------------------------------------------------------

    fun updateRsyncModuleName(name: String): ServerSettings =
        updateRsync { it.copy(moduleName = name) }

    fun updateRsyncPath(path: String?): ServerSettings =
        updateRsync { it.copy(path = path.normalized()) }

    fun updateRsyncCredentials(userName: String?, password: String?): ServerSettings =
        updateRsync {
            it.copy(
                userName = userName.normalized(),
                password = password.normalized(),
            )
        }

    // --- validation -----------------------------------------------------------------------

    /** A port must be in the unprivileged range and the root path must be usable. */
    fun validateConfig(settings: ServerSettings): Boolean {
        val rclone = settings.rclone
        if (!rclone.protocol.isRsyncDaemon && rclone.port !in RcloneConfig.PORT_RANGE) return false
        if (rclone.rootPath.isBlank()) return false
        return File(rclone.rootPath).exists() || File(rclone.rootPath).mkdirs()
    }

    /** Validates the rsync daemon's own module folder and port. */
    fun validateRsync(settings: ServerSettings): Boolean {
        val rsync = settings.rsync
        if (rsync.port !in RcloneConfig.PORT_RANGE) return false
        val moduleRoot = File(rsync.rootPath(settings.rclone.rootPath))
        return moduleRoot.isDirectory && moduleRoot.canRead()
    }

    companion object {
        val SHARED_STORAGE_ROOT = File("/storage/emulated/0")

        private const val PROBE_DIR_NAME = "DCIM"
        private const val KEY_ROOT = "root"
        private const val KEY_PROTOCOL = "protocol"
        private const val KEY_PORT = "port"
        private const val KEY_PORT_LEGACY = "sftpPort"
        private const val KEY_USER = "user"
        private const val KEY_PASS = "pass"
        private const val KEY_VFS_CACHE = "vfsCacheMode"
        private const val KEY_TUNNEL_SUBDOMAIN = "tunnelSubdomain"
        private const val KEY_EXTRA_FLAGS = "extraFlags"
        private const val KEY_RSYNC_MODULE = "rsyncModuleName"
        private const val KEY_RSYNC_PATH = "rsyncPath"
        private const val KEY_RSYNC_USER = "rsyncUser"
        private const val KEY_RSYNC_PASS = "rsyncPass"
        private const val KEY_RSYNC_PORT = "rsyncPort"

        private fun Properties.required(key: String): String? =
            getProperty(key)?.takeIf { it.isNotBlank() }

        private fun String?.normalized(): String? = this?.takeIf { it.isNotBlank() }
    }
}
