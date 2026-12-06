package com.example.mux.process

import com.example.mux.process.manager.BinaryManager
import com.example.mux.process.manager.NativeProcessManager
import com.example.mux.process.rclone.RcloneConfig
import com.example.mux.process.rclone.RcloneConfigManager
import com.example.mux.process.rclone.RcloneProcessController
import com.example.mux.process.rclone.VfsCacheMode
import com.example.mux.process.repository.DefaultProcessLogRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class RcloneProcessControllerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = UnconfinedTestDispatcher()
    private val testScope = TestScope(testDispatcher)

    private lateinit var logRepository: DefaultProcessLogRepository
    private lateinit var processManager: NativeProcessManager
    private lateinit var binaryManager: BinaryManager
    private lateinit var configManager: RcloneConfigManager
    private lateinit var rcloneController: RcloneProcessController

    @Before
    fun setup() {
        tempFolder.create()
        logRepository = DefaultProcessLogRepository(coroutineScope = testScope)
        processManager = NativeProcessManager(logRepository, coroutineScope = testScope)
        binaryManager = BinaryManager(nativeLibraryDir = null)
        configManager = RcloneConfigManager(tempFolder.root)
        rcloneController = RcloneProcessController(
            processManager = processManager,
            binaryManager = binaryManager,
            configManager = configManager,
            logRepository = logRepository,
        )
    }

    @Test
    fun `buildCommand produces rclone serve sftp invocation`() {
        val config = RcloneConfig(rootPath = tempFolder.root.absolutePath, sftpPort = 2022)
        val command = rcloneController.buildCommand(config)

        assertEquals("serve", command[1])
        assertEquals("sftp", command[2])
        assertEquals(tempFolder.root.absolutePath, command[3])
        assertTrue(command.contains("--addr"))
        assertTrue(command.contains(":2022"))
        assertTrue(command.contains("--vfs-cache-mode"))
    }

    @Test
    fun `buildCommand points the VFS cache inside app storage`() {
        val command = rcloneController.buildCommand(RcloneConfig(rootPath = tempFolder.root.absolutePath))

        val cacheDirIndex = command.indexOf("--cache-dir")
        assertTrue(cacheDirIndex >= 0)
        assertEquals(configManager.vfsCacheDir.absolutePath, command[cacheDirIndex + 1])
    }

    @Test
    fun `buildCommand always includes no-modtime`() {
        val command = rcloneController.buildCommand(RcloneConfig(rootPath = tempFolder.root.absolutePath))

        assertTrue(command.contains("--no-modtime"))
    }

    @Test
    fun `buildCommand omits credentials when not configured`() {
        val config = RcloneConfig(rootPath = tempFolder.root.absolutePath)
        val command = rcloneController.buildCommand(config)

        assertFalse(command.contains("--user"))
        assertFalse(command.contains("--pass"))
        assertFalse(command.contains("--read-only"))
    }

    @Test
    fun `buildCommand adds no-auth when no credentials are configured`() {
        val config = RcloneConfig(rootPath = tempFolder.root.absolutePath)
        val command = rcloneController.buildCommand(config)

        assertTrue(command.contains("--no-auth"))
    }

    @Test
    fun `buildCommand treats blank credentials as absent and adds no-auth`() {
        val config = RcloneConfig(
            rootPath = tempFolder.root.absolutePath,
            userName = "   ",
            obscuredPassword = "",
        )
        val command = rcloneController.buildCommand(config)

        assertFalse(command.contains("--user"))
        assertFalse(command.contains("--pass"))
        assertTrue(command.contains("--no-auth"))
    }

    @Test
    fun `buildCommand omits no-auth when a user name is configured`() {
        val config = RcloneConfig(rootPath = tempFolder.root.absolutePath, userName = "muxuser")
        val command = rcloneController.buildCommand(config)

        assertTrue(command.contains("--user"))
        assertFalse(command.contains("--no-auth"))
    }

    @Test
    fun `buildCommand omits no-auth when authorized-keys is supplied via extra flags`() {
        val config = RcloneConfig(
            rootPath = tempFolder.root.absolutePath,
            extraFlags = listOf("--authorized-keys", "/data/keys/authorized_keys"),
        )
        val command = rcloneController.buildCommand(config)

        assertFalse(command.contains("--no-auth"))
        assertTrue(command.contains("--authorized-keys"))
    }

    @Test
    fun `buildCommand omits no-auth when no-auth is already supplied via extra flags`() {
        val config = RcloneConfig(
            rootPath = tempFolder.root.absolutePath,
            extraFlags = listOf("--no-auth"),
        )
        val command = rcloneController.buildCommand(config)

        assertEquals(1, command.count { it == "--no-auth" })
    }

    @Test
    fun `buildCommand adds verbose logging by default`() {
        val command = rcloneController.buildCommand(RcloneConfig(rootPath = tempFolder.root.absolutePath))

        assertTrue(command.contains("-v"))
    }

    @Test
    fun `buildCommand does not duplicate verbosity when a log level is supplied`() {
        val config = RcloneConfig(
            rootPath = tempFolder.root.absolutePath,
            extraFlags = listOf("--log-level", "DEBUG"),
        )
        val command = rcloneController.buildCommand(config)

        assertEquals(1, command.count { it == "--log-level" })
        assertFalse(command.contains("-v"))
        assertFalse(command.contains("-vv"))
    }

    @Test
    fun `buildCommand does not duplicate verbosity when -vv is supplied`() {
        val config = RcloneConfig(
            rootPath = tempFolder.root.absolutePath,
            extraFlags = listOf("-vv"),
        )
        val command = rcloneController.buildCommand(config)

        assertTrue(command.contains("-vv"))
        assertFalse(command.contains("-v"))
    }

    @Test
    fun `buildCommand includes credentials, read-only and extra flags when configured`() {
        val config = RcloneConfig(
            rootPath = tempFolder.root.absolutePath,
            sftpPort = 2222,
            userName = "muxuser",
            obscuredPassword = "obscured-secret",
            vfsCacheMode = VfsCacheMode.WRITES,
            readOnly = true,
            extraFlags = listOf("--log-level", "DEBUG"),
        )
        val command = rcloneController.buildCommand(config)

        assertTrue(command.contains("--user"))
        assertTrue(command.contains("muxuser"))
        assertTrue(command.contains("--pass"))
        assertTrue(command.contains("obscured-secret"))
        assertFalse(command.contains("--no-auth"))
        assertTrue(command.contains("--read-only"))
        assertTrue(command.contains("writes"))
        assertEquals(listOf("--log-level", "DEBUG"), command.takeLast(2))
    }

    @Test
    fun `startServer rejects an invalid port without spawning a process`() = testScope.runTest {
        val result = rcloneController.startServer(
            RcloneConfig(rootPath = tempFolder.root.absolutePath, sftpPort = 22)
        )

        assertTrue(result.isFailure)
        assertFalse(rcloneController.isServerRunning())
    }

    @Test
    fun `startServer fails when the binary is not packaged for this ABI`() = testScope.runTest {
        val result = rcloneController.startServer(
            RcloneConfig(rootPath = tempFolder.root.absolutePath, sftpPort = 2022)
        )

        assertTrue(result.isFailure)
        assertFalse(rcloneController.isServerRunning())
    }

    @Test
    fun `isServerRunning returns false initially`() {
        assertFalse(rcloneController.isServerRunning())
    }

    @Test
    fun `buildConnectionHint shows port and user`() {
        val hint = rcloneController.buildConnectionHint(
            RcloneConfig(rootPath = tempFolder.root.absolutePath, sftpPort = 2022, userName = "muxuser")
        )
        assertEquals("sftp -P 2022 muxuser@<device-ip>", hint)
    }
}
