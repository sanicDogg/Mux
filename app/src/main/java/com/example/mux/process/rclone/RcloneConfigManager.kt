package com.example.mux.process.rclone

import java.io.File
import java.util.Properties

/**
 * Persists [RcloneConfig] to a properties file and prepares the served root directory.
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

    init {
        if (!configFile.exists()) {
            saveConfig(defaultConfig())
            createReadmeFile()
        }
    }

    fun defaultConfig(): RcloneConfig = RcloneConfig(rootPath = resolveRootPath())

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

    fun loadConfig(): RcloneConfig {
        if (!configFile.exists()) return defaultConfig()

        val props = Properties()
        configFile.inputStream().use { props.load(it) }

        val protocol = ServerProtocol.fromName(props.getProperty(KEY_PROTOCOL))

        return RcloneConfig(
            rootPath = props.getProperty(KEY_ROOT)?.takeIf { it.isNotBlank() }
                ?: defaultRootDir.absolutePath,
            protocol = protocol,
            port = (props.getProperty(KEY_PORT) ?: props.getProperty(KEY_PORT_LEGACY))
                ?.toIntOrNull()
                ?: protocol.defaultPort,
            userName = props.getProperty(KEY_USER)?.takeIf { it.isNotBlank() },
            password = props.getProperty(KEY_PASS)?.takeIf { it.isNotBlank() },
            vfsCacheMode = VfsCacheMode.fromValue(props.getProperty(KEY_VFS_CACHE)),
            tunnelSubdomain = props.getProperty(KEY_TUNNEL_SUBDOMAIN)?.takeIf { it.isNotBlank() },
            extraFlags = props.getProperty(KEY_EXTRA_FLAGS)
                ?.split("\n")
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?: emptyList(),
            rsync = RsyncSettings(
                moduleName = props.getProperty(KEY_RSYNC_MODULE)?.takeIf { it.isNotBlank() }
                    ?: RcloneConfig.DEFAULT_RSYNC_MODULE,
                path = props.getProperty(KEY_RSYNC_PATH)?.takeIf { it.isNotBlank() },
                userName = props.getProperty(KEY_RSYNC_USER)?.takeIf { it.isNotBlank() },
                password = props.getProperty(KEY_RSYNC_PASS)?.takeIf { it.isNotBlank() },
            ),
        )
    }

    fun saveConfig(config: RcloneConfig): File {
        if (!serverDir.exists()) {
            serverDir.mkdirs()
        }

        val props = Properties().apply {
            setProperty(KEY_ROOT, config.rootPath)
            setProperty(KEY_PROTOCOL, config.protocol.name)
            setProperty(KEY_PORT, config.port.toString())
            setProperty(KEY_USER, config.userName.orEmpty())
            setProperty(KEY_PASS, config.password.orEmpty())
            setProperty(KEY_VFS_CACHE, config.vfsCacheMode.value)
            setProperty(KEY_TUNNEL_SUBDOMAIN, config.tunnelSubdomain.orEmpty())
            setProperty(KEY_EXTRA_FLAGS, config.extraFlags.joinToString("\n"))
            setProperty(KEY_RSYNC_MODULE, config.rsync.moduleName)
            setProperty(KEY_RSYNC_PATH, config.rsync.path.orEmpty())
            setProperty(KEY_RSYNC_USER, config.rsync.userName.orEmpty())
            setProperty(KEY_RSYNC_PASS, config.rsync.password.orEmpty())
        }

        configFile.outputStream().use { props.store(it, "Generated by Mux RcloneConfigManager") }
        return configFile
    }

    fun readConfig(): String = if (configFile.exists()) configFile.readText() else ""

    /**
     * Switches the served protocol.
     *
     * The port follows the protocol default **only when it was still the previous protocol's
     * default**; a user-chosen port survives. [RcloneConfig.password] is cleared because its
     * encoding is protocol-specific (SFTP needs the obscured form, WebDAV the plain text), and a
     * port left at 2022 while serving WebDAV would make the tunnel forward to a dead port.
     */
    fun updateProtocol(protocol: ServerProtocol): RcloneConfig {
        val current = loadConfig()
        if (current.protocol == protocol) return current

        val port = if (current.port == current.protocol.defaultPort) protocol.defaultPort else current.port
        val updated = current.copy(
            protocol = protocol,
            port = port,
            password = null,
        )
        saveConfig(updated)
        return updated
    }

    fun updatePort(newPort: Int): RcloneConfig {
        val updated = loadConfig().copy(port = newPort)
        saveConfig(updated)
        return updated
    }

    fun updateRootPath(newRootPath: String): RcloneConfig {
        val updated = loadConfig().copy(rootPath = newRootPath)
        saveConfig(updated)
        return updated
    }

    fun updateCredentials(userName: String?, password: String?): RcloneConfig {
        val updated = loadConfig().copy(
            userName = userName?.takeIf { it.isNotBlank() },
            password = password?.takeIf { it.isNotBlank() },
        )
        saveConfig(updated)
        return updated
    }

    fun updateVfsCacheMode(mode: VfsCacheMode): RcloneConfig {
        val updated = loadConfig().copy(vfsCacheMode = mode)
        saveConfig(updated)
        return updated
    }

    fun updateTunnelSubdomain(subdomain: String?): RcloneConfig {
        val updated = loadConfig().copy(tunnelSubdomain = subdomain?.takeIf { it.isNotBlank() })
        saveConfig(updated)
        return updated
    }

    /** A port must be in the unprivileged range and the root path must be usable. */
    fun validateConfig(config: RcloneConfig): Boolean {
        if (!config.protocol.isRsyncDaemon && config.port !in RcloneConfig.PORT_RANGE) return false
        if (config.rootPath.isBlank()) return false
        return File(config.rootPath).exists() || File(config.rootPath).mkdirs()
    }

    fun updateRsync(settings: RsyncSettings): RcloneConfig {
        val updated = loadConfig().copy(rsync = settings)
        saveConfig(updated)
        return updated
    }

    fun updateRsyncModuleName(name: String): RcloneConfig =
        updateRsync(loadConfig().rsync.copy(moduleName = name))

    fun updateRsyncPath(path: String?): RcloneConfig =
        updateRsync(loadConfig().rsync.copy(path = path?.takeIf { it.isNotBlank() }))

    fun updateRsyncCredentials(userName: String?, password: String?): RcloneConfig =
        updateRsync(
            loadConfig().rsync.copy(
                userName = userName?.takeIf { it.isNotBlank() },
                password = password?.takeIf { it.isNotBlank() },
            )
        )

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
    }
}
