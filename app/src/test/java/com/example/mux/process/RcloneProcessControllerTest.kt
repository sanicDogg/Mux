package com.example.mux.process

import com.example.mux.process.rclone.RcloneConfig
import com.example.mux.process.rclone.RcloneConfigManager
import com.example.mux.process.rclone.RcloneProcessController
import com.example.mux.process.rclone.VfsCacheMode
import com.example.mux.process.manager.BinaryManager
import com.example.mux.process.manager.NativeProcessManager
import com.example.mux.process.repository.DefaultProcessLogRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
        binaryManager = BinaryManager(tempFolder.root)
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
    fun `buildCommand omits credentials when not configured`() {
        val config = RcloneConfig(rootPath = tempFolder.root.absolutePath)
        val command = rcloneController.buildCommand(config)

        assertFalse(command.contains("--user"))
        assertFalse(command.contains("--pass"))
        assertFalse(command.contains("--read-only"))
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
        assertTrue(command.contains("--read-only"))
        assertTrue(command.contains("writes"))
        assertEquals(listOf("--log-level", "DEBUG"), command.takeLast(2))
    }

    @Test
    fun `startServer rejects invalid port without spawning a process`() {
        val result = rcloneController.startServer(
            RcloneConfig(rootPath = tempFolder.root.absolutePath, sftpPort = 22)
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
