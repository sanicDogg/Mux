package com.example.mux.process

import com.example.mux.process.rclone.RcloneConfig
import com.example.mux.process.rclone.RcloneConfigManager
import com.example.mux.process.rclone.VfsCacheMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun `default config serves the default root on port 2022`() {
        val config = configManager.loadConfig()
        assertEquals(configManager.defaultRootDir.absolutePath, config.rootPath)
        assertEquals(RcloneConfig.DEFAULT_SFTP_PORT, config.sftpPort)
        assertNull(config.userName)
        assertNull(config.obscuredPassword)
        assertFalse(config.readOnly)
        assertEquals(VfsCacheMode.OFF, config.vfsCacheMode)
    }

    @Test
    fun `saveConfig and loadConfig correctly roundtrip values`() {
        val original = RcloneConfig(
            rootPath = tempFolder.root.absolutePath,
            sftpPort = 2222,
            userName = "muxuser",
            obscuredPassword = "obscured-secret",
            vfsCacheMode = VfsCacheMode.WRITES,
            readOnly = true,
            extraFlags = listOf("--log-level", "DEBUG"),
        )

        configManager.saveConfig(original)
        val parsed = configManager.loadConfig()

        assertEquals(2222, parsed.sftpPort)
        assertEquals("muxuser", parsed.userName)
        assertEquals("obscured-secret", parsed.obscuredPassword)
        assertEquals(VfsCacheMode.WRITES, parsed.vfsCacheMode)
        assertTrue(parsed.readOnly)
        assertEquals(listOf("--log-level", "DEBUG"), parsed.extraFlags)
    }

    @Test
    fun `updatePort modifies port in config file`() {
        configManager.updatePort(9999)
        assertEquals(9999, configManager.loadConfig().sftpPort)
    }

    @Test
    fun `updateRootPath modifies exposed directory`() {
        val newRoot = tempFolder.newFolder("shared").absolutePath
        configManager.updateRootPath(newRoot)
        assertEquals(newRoot, configManager.loadConfig().rootPath)
    }

    @Test
    fun `updateCredentials stores and clears credentials`() {
        configManager.updateCredentials("alice", "obscured")
        assertEquals("alice", configManager.loadConfig().userName)
        assertEquals("obscured", configManager.loadConfig().obscuredPassword)

        configManager.updateCredentials("", "")
        assertNull(configManager.loadConfig().userName)
        assertNull(configManager.loadConfig().obscuredPassword)
    }

    @Test
    fun `updateVfsCacheMode and updateReadOnly persist`() {
        configManager.updateVfsCacheMode(VfsCacheMode.FULL)
        configManager.updateReadOnly(true)

        assertEquals(VfsCacheMode.FULL, configManager.loadConfig().vfsCacheMode)
        assertTrue(configManager.loadConfig().readOnly)
    }

    @Test
    fun `validateConfig rejects privileged or out of range ports`() {
        val base = configManager.loadConfig()

        assertTrue(configManager.validateConfig(base))
        assertFalse(configManager.validateConfig(base.copy(sftpPort = 22)))
        assertFalse(configManager.validateConfig(base.copy(sftpPort = 70000)))
        assertFalse(configManager.validateConfig(base.copy(rootPath = "")))
    }
}
