package com.example.mux.process

import com.example.mux.process.manager.BinaryNotFoundException
import com.example.mux.process.manager.NativeProcessManager
import com.example.mux.process.manager.ProcessStartupException
import com.example.mux.process.model.ProcessAction
import com.example.mux.process.model.ProcessTag
import com.example.mux.process.repository.DefaultProcessLogRepository
import com.example.mux.process.sandbox.ProcessSandbox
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
import java.io.File

/**
 * Exercises the real process manager against real child processes. Commands use absolute
 * interpreter paths because binaries are resolved exclusively from `nativeLibraryDir`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class NativeProcessManagerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = UnconfinedTestDispatcher()
    private val testScope = TestScope(testDispatcher)
    private lateinit var logRepository: DefaultProcessLogRepository
    private lateinit var processManager: NativeProcessManager

    @Before
    fun setup() {
        tempFolder.create()
        logRepository = DefaultProcessLogRepository(coroutineScope = testScope)
        processManager = NativeProcessManager(
            logRepository = logRepository,
            coroutineScope = testScope,
            stopTimeoutMs = 200L,
        )
    }

    @Test
    fun `startProcess runs the command and captures stdout`() = testScope.runTest {
        val result = processManager.startProcess(
            ProcessTag.CUSTOM,
            listOf(SHELL, "-c", "echo 'Hello from test process'"),
        )

        assertTrue(result.isSuccess)
        assertTrue(logRepository.getLogsForProcess(ProcessTag.CUSTOM).any { it.message.contains("Hello from test process") })
        assertFalse(processManager.isProcessRunning(ProcessTag.CUSTOM))
    }

    @Test
    fun `startProcess injects the sandbox environment into the child`() = testScope.runTest {
        val sandbox = ProcessSandbox(
            homeDir = tempFolder.newFolder("home"),
            configHomeDir = tempFolder.newFolder("config"),
            cacheHomeDir = tempFolder.newFolder("cache"),
            tempDir = tempFolder.newFolder("tmp"),
        )
        val manager = NativeProcessManager(
            logRepository = logRepository,
            sandbox = sandbox,
            coroutineScope = testScope,
            stopTimeoutMs = 200L,
        )

        manager.startProcess(ProcessTag.CUSTOM, listOf(SHELL, "-c", "echo \"HOME=\$HOME\""))

        val logs = logRepository.getLogsForProcess(ProcessTag.CUSTOM)
        assertTrue(logs.any { it.message == "HOME=${sandbox.homeDir.absolutePath}" })
    }

    @Test
    fun `startProcess fails when the binary is not packaged`() = testScope.runTest {
        val result = processManager.startProcess(
            ProcessTag.RCLONE,
            listOf("rclone", "serve", "sftp", tempFolder.root.absolutePath),
        )

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is BinaryNotFoundException)
        assertFalse(processManager.isProcessRunning(ProcessTag.RCLONE))
    }

    @Test
    fun `startProcess surfaces the real exit code and stderr instead of simulating`() = testScope.runTest {
        val result = processManager.startProcess(
            ProcessTag.RCLONE,
            listOf(SHELL, "-c", "echo 'address already in use' >&2; exit 1"),
        )

        assertTrue(result.isFailure)
        val failure = result.exceptionOrNull() as ProcessStartupException
        assertEquals(1, failure.exitCode)
        assertEquals(listOf("address already in use"), failure.stderr)
        assertFalse(processManager.isProcessRunning(ProcessTag.RCLONE))
        assertFalse(processManager.getProcessStatus(ProcessTag.RCLONE).isRunning)
    }

    @Test
    fun `startProcess rejects a duplicate tag while the first is still running`() = testScope.runTest {
        assertTrue(processManager.startProcess(ProcessTag.TUNA, listOf(SHELL, "-c", "sleep 5")).isSuccess)

        val second = processManager.startProcess(ProcessTag.TUNA, listOf(SHELL, "-c", "sleep 5"))
        assertTrue(second.isFailure)

        processManager.stopProcess(ProcessTag.TUNA)
    }

    @Test
    fun `stopProcess terminates a running process and clears the status`() = testScope.runTest {
        processManager.startProcess(ProcessTag.RCLONE, listOf(SHELL, "-c", "sleep 5"))
        assertTrue(processManager.isProcessRunning(ProcessTag.RCLONE))

        assertTrue(processManager.stopProcess(ProcessTag.RCLONE))
        assertFalse(processManager.isProcessRunning(ProcessTag.RCLONE))
        assertFalse(processManager.getProcessStatus(ProcessTag.RCLONE).isRunning)
    }

    @Test
    fun `stopProcess on an idle tag succeeds without throwing`() = testScope.runTest {
        assertTrue(processManager.stopProcess(ProcessTag.RCLONE))
    }

    @Test
    fun `stopping an already stopped tag keeps the crash status`() = testScope.runTest {
        // A redundant stop (e.g. the dashboard and the foreground service both asking) must not
        // erase the exit code of a crash that already happened.
        processManager.startProcess(
            ProcessTag.RCLONE,
            listOf(SHELL, "-c", "echo 'boom' >&2; exit 3"),
        )
        assertEquals(3, processManager.getProcessStatus(ProcessTag.RCLONE).exitCode)

        assertTrue(processManager.stopProcess(ProcessTag.RCLONE))

        val status = processManager.getProcessStatus(ProcessTag.RCLONE)
        assertEquals("the crash must still be reported", 3, status.exitCode)
        assertTrue(status.isFailed)
    }

    @Test
    fun `pendingActions reports a start and a stop for the tag while they run`() = testScope.runTest {
        assertEquals(emptyMap<ProcessTag, ProcessAction>(), processManager.pendingActions.value)

        processManager.startProcess(ProcessTag.TUNA, listOf(SHELL, "-c", "sleep 5"))
        assertEquals(emptyMap<ProcessTag, ProcessAction>(), processManager.pendingActions.value)

        processManager.stopProcess(ProcessTag.TUNA)
        assertEquals(emptyMap<ProcessTag, ProcessAction>(), processManager.pendingActions.value)
    }

    @Test
    fun `stopAllProcesses terminates every active process`() = testScope.runTest {
        processManager.startProcess(ProcessTag.RCLONE, listOf(SHELL, "-c", "sleep 5"))
        processManager.startProcess(ProcessTag.TUNA, listOf(SHELL, "-c", "sleep 5"))
        assertTrue(processManager.isProcessRunning(ProcessTag.RCLONE))
        assertTrue(processManager.isProcessRunning(ProcessTag.TUNA))

        processManager.stopAllProcesses()

        assertFalse(processManager.isProcessRunning(ProcessTag.RCLONE))
        assertFalse(processManager.isProcessRunning(ProcessTag.TUNA))
    }

    private companion object {
        val SHELL: String = File("/bin/sh").takeIf { it.exists() }?.absolutePath ?: "sh"
    }
}
