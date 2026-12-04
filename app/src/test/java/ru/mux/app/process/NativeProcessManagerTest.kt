package ru.mux.app.process

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import ru.mux.app.process.manager.NativeProcessManager
import ru.mux.app.process.model.ProcessTag
import ru.mux.app.process.repository.DefaultProcessLogRepository

@OptIn(ExperimentalCoroutinesApi::class)
class NativeProcessManagerTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val testScope = TestScope(testDispatcher)
    private lateinit var logRepository: DefaultProcessLogRepository
    private lateinit var processManager: NativeProcessManager

    @Before
    fun setup() {
        logRepository = DefaultProcessLogRepository(coroutineScope = testScope)
        processManager = NativeProcessManager(logRepository, coroutineScope = testScope)
    }

    @Test
    fun `startProcess executes system command and logs stdout`() = testScope.runTest {
        val command = listOf("sh", "-c", "echo 'Hello from test process'")

        val result = processManager.startProcess(ProcessTag.CUSTOM, command)
        assertTrue(result.isSuccess)

        var logs = logRepository.getLogsForProcess(ProcessTag.CUSTOM)
        var attempts = 0
        while (logs.none { it.message.contains("Hello from test process") } && attempts < 20) {
            Thread.sleep(100)
            attempts++
            logs = logRepository.getLogsForProcess(ProcessTag.CUSTOM)
        }

        assertTrue(logs.any { it.message.contains("Hello from test process") })
    }

    @Test
    fun `isProcessRunning returns false for non-existent process`() {
        assertFalse(processManager.isProcessRunning(ProcessTag.RCLONE))
    }

    @Test
    fun `startProcess fails if process with same tag is running`() = testScope.runTest {
        val command = listOf("sleep", "10")
        val firstStart = processManager.startProcess(ProcessTag.TUNA, command)
        assertTrue(firstStart.isSuccess)
        assertTrue(processManager.isProcessRunning(ProcessTag.TUNA))

        val secondStart = processManager.startProcess(ProcessTag.TUNA, command)
        assertTrue(secondStart.isFailure)

        processManager.stopProcess(ProcessTag.TUNA)
    }

    @Test
    fun `stopProcess terminates running process`() = testScope.runTest {
        val command = listOf("sleep", "10")
        val startResult = processManager.startProcess(ProcessTag.RCLONE, command)
        assertTrue(startResult.isSuccess)

        assertTrue(processManager.isProcessRunning(ProcessTag.RCLONE))

        val stopped = processManager.stopProcess(ProcessTag.RCLONE)
        assertTrue(stopped)

        assertFalse(processManager.isProcessRunning(ProcessTag.RCLONE))
    }

    @Test
    fun `stopAllProcesses terminates all active processes`() = testScope.runTest {
        processManager.startProcess(ProcessTag.RCLONE, listOf("sleep", "10"))
        processManager.startProcess(ProcessTag.TUNA, listOf("sleep", "10"))

        assertTrue(processManager.isProcessRunning(ProcessTag.RCLONE))
        assertTrue(processManager.isProcessRunning(ProcessTag.TUNA))

        processManager.stopAllProcesses()

        assertFalse(processManager.isProcessRunning(ProcessTag.RCLONE))
        assertFalse(processManager.isProcessRunning(ProcessTag.TUNA))
    }

    @Test
    fun `startProcess falls back gracefully to SimulatedProcess when binary execution fails`() = testScope.runTest {
        val invalidCommand = listOf("/nonexistent/path/to/rclone", "serve", "sftp", "/tmp")

        val result = processManager.startProcess(ProcessTag.RCLONE, invalidCommand)
        assertTrue(result.isSuccess)
        assertTrue(processManager.isProcessRunning(ProcessTag.RCLONE))

        var logs = logRepository.getLogsForProcess(ProcessTag.RCLONE)
        var attempts = 0
        while (logs.none { it.message.contains("[rclone] SFTP server listening on :2022") } && attempts < 20) {
            Thread.sleep(100)
            attempts++
            logs = logRepository.getLogsForProcess(ProcessTag.RCLONE)
        }

        assertTrue(logs.any { it.message.contains("[rclone] SFTP server listening on :2022") })

        processManager.stopProcess(ProcessTag.RCLONE)
        assertFalse(processManager.isProcessRunning(ProcessTag.RCLONE))
    }

    @Test
    fun `startProcess falls back gracefully to SimulatedProcess for Tuna logs`() = testScope.runTest {
        val invalidCommand = listOf("/nonexistent/path/to/tuna", "http", "8080")

        val result = processManager.startProcess(ProcessTag.TUNA, invalidCommand)
        assertTrue(result.isSuccess)
        assertTrue(processManager.isProcessRunning(ProcessTag.TUNA))

        var logs = logRepository.getLogsForProcess(ProcessTag.TUNA)
        var attempts = 0
        while (logs.none { it.message.contains("[tuna] Tunnel established at https://mux-tunnel.tuna.am -> http://localhost:8080") } && attempts < 20) {
            Thread.sleep(100)
            attempts++
            logs = logRepository.getLogsForProcess(ProcessTag.TUNA)
        }

        assertTrue(logs.any { it.message.contains("[tuna] Tunnel established at https://mux-tunnel.tuna.am -> http://localhost:8080") })

        processManager.stopProcess(ProcessTag.TUNA)
        assertFalse(processManager.isProcessRunning(ProcessTag.TUNA))
    }
}
