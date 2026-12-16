package com.example.mux.process

import com.example.mux.process.rclone.RcloneConfig
import com.example.mux.process.rclone.RcloneConfigManager
import com.example.mux.process.rclone.RsyncSettings
import com.example.mux.process.rclone.ServerProtocol
import com.example.mux.process.rclone.ServerSettings
import com.example.mux.process.rclone.VfsCacheMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class RcloneConfigManagerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var configManager: RcloneConfigManager

    @Before
    fun setup() {
        tempFolder.create()
        configManager = RcloneConfigManager(tempFolder.root)
    }

    @Test
    fun `initialization creates default config file and readme`() {
        assertTrue(configManager.configFile.exists())
        assertTrue(configManager.configFile.length() > 0)
        assertTrue(File(configManager.defaultRootDir, "README.txt").exists())
    }

    @Test
    fun `default config serves SFTP on port 2022`() {
        val config = configManager.loadConfig().rclone
        assertEquals(ServerProtocol.SFTP, config.protocol)
        assertEquals(ServerProtocol.SFTP.defaultPort, config.port)
        assertNull(config.userName)
        assertNull(config.password)
        assertEquals(VfsCacheMode.OFF, config.vfsCacheMode)
        assertNull(config.tunnelSubdomain)
    }

    @Test
    fun `default rsync settings are anonymous on the daemon port`() {
        val rsync = configManager.loadConfig().rsync

        assertEquals(RsyncSettings.DEFAULT_RSYNC_MODULE, rsync.moduleName)
        assertEquals(ServerProtocol.RSYNC.daemonPort, rsync.port)
        assertNull(rsync.path)
        assertTrue(rsync.isAnonymous)
    }

    @Test
    fun `default config falls back to app storage when shared storage is unreadable`() {
        val config = RcloneConfigManager(tempFolder.root)
            .defaultConfig()

        // A JVM test host has no readable /storage/emulated/0/DCIM, so the fallback must kick in.
        assertTrue(
            "unreadable shared storage must fall back to the app-private root",
            config.rclone.rootPath == configManager.defaultRootDir.absolutePath,
        )
    }

    @Test
    fun `resolveRootPath serves shared storage when the probe directory is readable`() {
        val shared = tempFolder.newFolder("emulated")
        val probe = File(shared, "DCIM")
        probe.mkdirs()
        File(probe, "photo.jpg").writeText("x")

        val manager = RcloneConfigManager(tempFolder.newFolder("app-files"))
        assertEquals(shared.absolutePath, manager.resolveRootPath(sharedRoot = shared))
    }

    @Test
    fun `resolveRootPath falls back when shared storage exists but is empty to the app`() {
        val shared = tempFolder.newFolder("locked-emulated")
        File(shared, "DCIM").mkdirs()

        val manager = RcloneConfigManager(tempFolder.newFolder("app-files-fallback"))
        assertEquals(
            manager.defaultRootDir.absolutePath,
            manager.resolveRootPath(sharedRoot = shared),
        )
    }

    @Test
    fun `saveConfig and loadConfig correctly roundtrip values`() {
        val original = ServerSettings(
            rclone = RcloneConfig(
                rootPath = tempFolder.root.absolutePath,
                protocol = ServerProtocol.WEBDAV,
                port = 8080,
                userName = "muxuser",
                password = "plain-secret",
                vfsCacheMode = VfsCacheMode.WRITES,
                tunnelSubdomain = "my-mux",
                extraFlags = listOf("--log-level", "DEBUG"),
            ),
            rsync = RsyncSettings(
                moduleName = "photos",
                path = "/storage/emulated/0/DCIM",
                userName = "rsyncuser",
                password = "rsync-secret",
            ),
        )

        configManager.saveConfig(original)
        val parsed = configManager.loadConfig()

        assertEquals(ServerProtocol.WEBDAV, parsed.rclone.protocol)
        assertEquals(8080, parsed.rclone.port)
        assertEquals("muxuser", parsed.rclone.userName)
        assertEquals("plain-secret", parsed.rclone.password)
        assertEquals(VfsCacheMode.WRITES, parsed.rclone.vfsCacheMode)
        assertEquals("my-mux", parsed.rclone.tunnelSubdomain)
        assertEquals(listOf("--log-level", "DEBUG"), parsed.rclone.extraFlags)
        assertEquals("photos", parsed.rsync.moduleName)
        assertEquals("/storage/emulated/0/DCIM", parsed.rsync.path)
        assertEquals("rsyncuser", parsed.rsync.userName)
        assertEquals("rsync-secret", parsed.rsync.password)
    }

    @Test
    fun `updateConfig applies a transform and persists it`() {
        val updated = configManager.updateConfig { current ->
            current.copy(rclone = current.rclone.copy(vfsCacheMode = VfsCacheMode.FULL))
        }

        assertEquals(VfsCacheMode.FULL, updated.rclone.vfsCacheMode)
        assertEquals(VfsCacheMode.FULL, configManager.loadConfig().rclone.vfsCacheMode)
    }

    @Test
    fun `updateConfig can change both daemons at once`() {
        val updated = configManager.updateConfig { current ->
            current.copy(
                rclone = current.rclone.copy(port = 9000),
                rsync = current.rsync.copy(moduleName = "backup"),
            )
        }

        assertEquals(9000, updated.rclone.port)
        assertEquals("backup", updated.rsync.moduleName)

        val reloaded = configManager.loadConfig()
        assertEquals(9000, reloaded.rclone.port)
        assertEquals("backup", reloaded.rsync.moduleName)
    }

    @Test
    fun `updateRclone leaves the rsync half untouched`() {
        configManager.updateRsyncModuleName("photos")

        configManager.updateRclone { it.copy(port = 9100) }

        val loaded = configManager.loadConfig()
        assertEquals(9100, loaded.rclone.port)
        assertEquals("photos", loaded.rsync.moduleName)
    }

    @Test
    fun `updateProtocol switches the port and drops the protocol-specific password`() {
        configManager.saveConfig(
            ServerSettings(
                rclone = RcloneConfig(
                    rootPath = tempFolder.root.absolutePath,
                    protocol = ServerProtocol.SFTP,
                    port = 2022,
                    userName = "mux",
                    password = "obscured",
                ),
            )
        )

        val updated = configManager.updateProtocol(ServerProtocol.WEBDAV).rclone

        assertEquals(ServerProtocol.WEBDAV, updated.protocol)
        assertEquals(
            "the port must follow the protocol or the tunnel forwards to a dead port",
            ServerProtocol.WEBDAV.defaultPort,
            updated.port,
        )
        assertNull("an SFTP-obscured password is invalid for WebDAV", updated.password)
        assertEquals("mux", updated.userName)
        assertEquals(ServerProtocol.WEBDAV, configManager.loadConfig().rclone.protocol)
    }

    @Test
    fun `updateProtocol keeps a user-chosen port`() {
        configManager.saveConfig(
            ServerSettings(
                rclone = RcloneConfig(
                    rootPath = tempFolder.root.absolutePath,
                    protocol = ServerProtocol.SFTP,
                    port = 9022,
                ),
            )
        )

        val updated = configManager.updateProtocol(ServerProtocol.WEBDAV)

        assertEquals(9022, updated.rclone.port)
    }

    @Test
    fun `updatePort modifies port in config file`() {
        configManager.updatePort(9999)
        assertEquals(9999, configManager.loadConfig().rclone.port)
    }

    @Test
    fun `legacy sftpPort key is still honoured`() {
        // Re-write only the legacy key to simulate a config written by the previous version.
        configManager.configFile.writeText(
            "root=${tempFolder.root.absolutePath}\nsftpPort=2424\n"
        )

        assertEquals(2424, configManager.loadConfig().rclone.port)
        assertNotEquals(0, configManager.loadConfig().rclone.port)
    }

    @Test
    fun `updateRootPath modifies exposed directory`() {
        val newRoot = tempFolder.newFolder("shared").absolutePath
        configManager.updateRootPath(newRoot)
        assertEquals(newRoot, configManager.loadConfig().rclone.rootPath)
    }

    @Test
    fun `updateRsyncPath persists without touching the file server root`() {
        val serverRoot = tempFolder.newFolder("server").absolutePath
        val rsyncFolder = tempFolder.newFolder("Camera").absolutePath
        configManager.updateRootPath(serverRoot)

        configManager.updateRsyncPath(rsyncFolder)

        val loaded = configManager.loadConfig()
        assertEquals(rsyncFolder, loaded.rsync.path)
        assertEquals(rsyncFolder, loaded.rsync.rootPath(loaded.rclone.rootPath))
        // The whole point of the separate field: the rclone server must not move with it.
        assertEquals(serverRoot, loaded.rclone.rootPath)
    }

    @Test
    fun `updateRsyncPath with null restores inheritance from the server root`() {
        val rsyncFolder = tempFolder.newFolder("Camera").absolutePath
        configManager.updateRsyncPath(rsyncFolder)

        configManager.updateRsyncPath(null)

        val loaded = configManager.loadConfig()
        assertNull(loaded.rsync.path)
        assertEquals(loaded.rclone.rootPath, loaded.rsync.rootPath(loaded.rclone.rootPath))
    }

    @Test
    fun `a config written before rsyncPath existed still loads`() {
        // Forward compatibility matters here: upgrade in place must not lose the module name or
        // silently start exporting a different directory.
        val legacy = configManager.configFile
        val props = java.util.Properties().apply {
            load(legacy.inputStream())
            remove("rsyncPath")
            setProperty("root", "/storage/emulated/0")
            setProperty("rsyncModuleName", "photos")
        }
        legacy.outputStream().use { props.store(it, "legacy") }

        val loaded = configManager.loadConfig()

        assertNull(loaded.rsync.path)
        assertEquals("photos", loaded.rsync.moduleName)
        assertEquals("/storage/emulated/0", loaded.rsync.rootPath(loaded.rclone.rootPath))
    }

    @Test
    fun `a config written before rsyncPort existed falls back to the daemon port`() {
        val legacy = configManager.configFile
        val props = java.util.Properties().apply {
            load(legacy.inputStream())
            remove("rsyncPort")
        }
        legacy.outputStream().use { props.store(it, "legacy") }

        assertEquals(ServerProtocol.RSYNC.daemonPort, configManager.loadConfig().rsync.port)
    }

    @Test
    fun `updateCredentials stores and clears credentials`() {
        configManager.updateCredentials("alice", "obscured")
        assertEquals("alice", configManager.loadConfig().rclone.userName)
        assertEquals("obscured", configManager.loadConfig().rclone.password)

        configManager.updateCredentials("", "")
        assertNull(configManager.loadConfig().rclone.userName)
        assertNull(configManager.loadConfig().rclone.password)
    }

    @Test
    fun `updateVfsCacheMode persists`() {
        configManager.updateVfsCacheMode(VfsCacheMode.FULL)

        assertEquals(VfsCacheMode.FULL, configManager.loadConfig().rclone.vfsCacheMode)
    }

    @Test
    fun `a stale readOnly property is ignored on load and dropped on save`() {
        configManager.saveConfig(ServerSettings(RcloneConfig(rootPath = tempFolder.root.absolutePath)))
        configManager.configFile.appendText("\nreadOnly=true\n")

        val parsed = configManager.loadConfig()
        assertEquals(ServerProtocol.SFTP, parsed.rclone.protocol)
        assertEquals(tempFolder.root.absolutePath, parsed.rclone.rootPath)

        configManager.saveConfig(parsed)
        assertFalse("the key must not survive a save", "readOnly" in configManager.readConfig())
    }

    @Test
    fun `updateTunnelSubdomain persists and clears`() {
        configManager.updateTunnelSubdomain("my-mux")
        assertEquals("my-mux", configManager.loadConfig().rclone.tunnelSubdomain)

        configManager.updateTunnelSubdomain(" ")
        assertNull(configManager.loadConfig().rclone.tunnelSubdomain)
    }

    @Test
    fun `updateRsyncCredentials stores a plain text pair independent of the server pair`() {
        configManager.updateCredentials("mux", "obscured")
        configManager.updateRsyncCredentials("rsyncuser", "rsync-secret")

        val loaded = configManager.loadConfig()
        assertEquals("rsyncuser", loaded.rsync.userName)
        assertEquals("rsync-secret", loaded.rsync.password)
        // The rclone pair must not be reinterpreted for the daemon.
        assertEquals("mux", loaded.rclone.userName)
        assertEquals("obscured", loaded.rclone.password)
    }

    @Test
    fun `validateConfig rejects privileged or out of range ports`() {
        val base = configManager.loadConfig()

        assertTrue(configManager.validateConfig(base))
        assertFalse(configManager.validateConfig(base.copy(rclone = base.rclone.copy(port = 22))))
        assertFalse(configManager.validateConfig(base.copy(rclone = base.rclone.copy(port = 70000))))
        assertFalse(configManager.validateConfig(base.copy(rclone = base.rclone.copy(rootPath = ""))))
    }

    @Test
    fun `validateRsync accepts the daemon port and rejects a missing folder`() {
        val rsyncFolder = tempFolder.newFolder("Camera").absolutePath
        val base = configManager.loadConfig()

        assertTrue(configManager.validateRsync(base))
        assertTrue(
            configManager.validateRsync(
                base.copy(rsync = base.rsync.copy(path = rsyncFolder))
            )
        )
        assertFalse(
            configManager.validateRsync(
                base.copy(rsync = base.rsync.copy(path = File(tempFolder.root, "gone").absolutePath))
            )
        )
    }
}
