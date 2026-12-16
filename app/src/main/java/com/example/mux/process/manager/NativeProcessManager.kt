package com.example.mux.process.manager

import android.content.Context
import android.os.Build
import com.example.mux.process.model.LogSource
import com.example.mux.process.model.ProcessAction
import com.example.mux.process.model.ProcessStatus
import com.example.mux.process.model.ProcessTag
import com.example.mux.process.repository.ProcessLogRepository
import com.example.mux.process.sandbox.ProcessSandbox
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.InputStream
import java.io.InputStreamReader
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Raised when a binary is not packaged for the current ABI. */
class BinaryNotFoundException(
    val binaryName: String,
    val searchedDir: File?,
) : IllegalStateException(
    "Binary '$binaryName' is not packaged in ${searchedDir?.absolutePath ?: "nativeLibraryDir (unavailable)"}",
)

/** Raised when the child process died during the startup probe window. */
class ProcessStartupException(
    val tag: ProcessTag,
    val exitCode: Int,
    val stderr: List<String>,
) : IllegalStateException(
    buildString {
        append("Process $tag exited with code $exitCode during startup")
        stderr.lastOrNull()?.let { append(": ").append(it) }
    },
)

/**
 * Launches and supervises native binaries.
 *
 * Every operation that touches the OS — resolving the executable, creating the sandbox
 * directories, `ProcessBuilder.start()`, stream draining and termination — runs on
 * [Dispatchers.IO]. Nothing here blocks the caller's thread.
 *
 * Failures are reported, never simulated: an unresolvable binary or a process that dies
 * during the startup probe surfaces as `Result.failure` carrying the real exit code and
 * the captured `stderr` tail.
 */
class NativeProcessManager(
    private val logRepository: ProcessLogRepository,
    val sandbox: ProcessSandbox? = null,
    val nativeLibraryDir: File? = null,
    private val coroutineScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val stopTimeoutMs: Long = DEFAULT_STOP_TIMEOUT_MS,
    private val startupProbeMs: Long = DEFAULT_STARTUP_PROBE_MS,
) {

    constructor(
        logRepository: ProcessLogRepository,
        context: Context,
        coroutineScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    ) : this(
        logRepository = logRepository,
        sandbox = ProcessSandbox.from(context),
        nativeLibraryDir = context.applicationInfo.nativeLibraryDir?.let(::File),
        coroutineScope = coroutineScope,
    )

    /** A running child plus everything needed to shut it down cleanly. */
    private class ManagedProcess(
        val tag: ProcessTag,
        val process: Process,
        val command: List<String>,
        val pid: Long?,
    ) {
        val jobs = mutableListOf<Job>()
        val stderrTail = BoundedLineBuffer(STDERR_TAIL_LINES)

        /** Set by [stopProcess] so the monitor does not overwrite the terminal status. */
        @Volatile
        var stopping = false

        @Volatile
        var closingStreams = false

        val drained = AtomicInteger(0)
    }

    private val activeProcesses = ConcurrentHashMap<ProcessTag, ManagedProcess>()

    private val _processStatuses = MutableStateFlow<Map<ProcessTag, ProcessStatus>>(emptyMap())
    val processStatuses: StateFlow<Map<ProcessTag, ProcessStatus>> = _processStatuses.asStateFlow()

    private val _pendingActions = MutableStateFlow<Map<ProcessTag, ProcessAction>>(emptyMap())
    val pendingActions: StateFlow<Map<ProcessTag, ProcessAction>> = _pendingActions.asStateFlow()

    /**
     * Starts [command] under [tag].
     *
     * @return the published [ProcessStatus] on success, or a failure carrying the reason
     *   (binary missing, `IOException` from `start()`, or a non-zero exit during the probe).
     */
    suspend fun startProcess(
        tag: ProcessTag,
        command: List<String>,
        workingDir: File? = null,
        environment: Map<String, String> = emptyMap(),
    ): Result<ProcessStatus> {
        publishAction(tag, ProcessAction.START)
        return try {
            withContext(ioDispatcher) { launch(tag, command, workingDir, environment) }
        } finally {
            clearAction(tag, ProcessAction.START)
        }
    }

    private fun launch(
        tag: ProcessTag,
        command: List<String>,
        workingDir: File?,
        environment: Map<String, String>,
    ): Result<ProcessStatus> {
        if (isProcessRunning(tag)) {
            return Result.failure(
                IllegalStateException("Process with tag $tag is already running."),
            )
        }

        val executable = resolveExecutable(tag, command.firstOrNull())
            ?: return Result.failure(
                BinaryNotFoundException(command.firstOrNull().orEmpty(), nativeLibraryDir),
            )

        val resolvedCommand = command.toMutableList().apply { this[0] = executable.absolutePath }

        val process = try {
            ProcessBuilder(resolvedCommand).apply {
                workingDir?.let(::directory)
                sandbox?.let { environment().putAll(it.asEnvironment()) }
                if (environment.isNotEmpty()) environment().putAll(environment)
            }.start()
        } catch (e: Exception) {
            logRepository.addLog(tag, LogSource.STDERR, "[SYSTEM] Failed to start $tag: ${e.message}")
            return Result.failure(e)
        }

        val managed = ManagedProcess(tag, process, resolvedCommand, extractPid(process))
        activeProcesses[tag] = managed

        managed.jobs += coroutineScope.launch(Dispatchers.IO) {
            streamLog(managed, LogSource.STDOUT, process.inputStream)
        }
        managed.jobs += coroutineScope.launch(Dispatchers.IO) {
            streamLog(managed, LogSource.STDERR, process.errorStream)
        }

        // Startup probe: a process that dies immediately (bad flag, busy port, missing
        // interpreter) must surface as a failure instead of a phantom "running" state.
        if (awaitExit(process, startupProbeMs)) {
            return finishStartupFailure(managed)
        }

        val status = ProcessStatus(
            tag = tag,
            isRunning = true,
            pid = managed.pid,
            command = resolvedCommand,
        )
        updateStatus(tag, status)
        logRepository.addLog(
            tag,
            LogSource.STDOUT,
            "[SYSTEM] Started $tag (PID: ${managed.pid ?: "unknown"}) with command: ${redacted(resolvedCommand)}",
        )

        managed.jobs += coroutineScope.launch(Dispatchers.IO) { monitor(managed) }

        return Result.success(status)
    }

    /** Drains a pipe until EOF. Runs on [Dispatchers.IO]; never propagates exceptions. */
    private fun streamLog(managed: ManagedProcess, source: LogSource, input: InputStream) {
        try {
            BufferedReader(InputStreamReader(input)).use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    if (source == LogSource.STDERR) managed.stderrTail.add(line)
                    logRepository.addLog(managed.tag, source, line)
                }
            }
        } catch (e: Exception) {
            if (!managed.closingStreams) {
                logRepository.addLog(
                    managed.tag,
                    LogSource.STDERR,
                    "[SYSTEM] ${source.name} reader closed: ${e.message}",
                )
            }
        } finally {
            managed.drained.incrementAndGet()
        }
    }

    /** Blocks until the child exits, then publishes the real exit code. */
    private fun monitor(managed: ManagedProcess) {
        val exitCode = runCatching { managed.process.waitFor() }.getOrDefault(UNKNOWN_EXIT_CODE)

        awaitDrain(managed)

        activeProcesses.remove(managed.tag, managed)
        closeQuietly(managed.process)

        if (managed.stopping) return

        updateStatus(
            managed.tag,
            ProcessStatus(
                tag = managed.tag,
                isRunning = false,
                pid = managed.pid,
                exitCode = exitCode,
                command = managed.command,
                errorMessage = managed.stderrTail.snapshot().lastOrNull()
                    .takeIf { exitCode != ProcessStatus.EXIT_OK },
            ),
        )
        logRepository.addLog(
            managed.tag,
            if (exitCode == 0) LogSource.STDOUT else LogSource.STDERR,
            "[SYSTEM] Process ${managed.tag} exited with code $exitCode",
        )
    }

    private fun finishStartupFailure(managed: ManagedProcess): Result<ProcessStatus> {
        val exitCode = runCatching { managed.process.exitValue() }.getOrDefault(UNKNOWN_EXIT_CODE)

        // Let the readers drain the pipe so the stderr tail is complete before reporting.
        awaitDrain(managed)

        activeProcesses.remove(managed.tag, managed)
        managed.jobs.forEach { it.cancel() }
        closeQuietly(managed.process)

        updateStatus(
            managed.tag,
            ProcessStatus(
                tag = managed.tag,
                isRunning = false,
                pid = managed.pid,
                exitCode = exitCode,
                command = managed.command,
                errorMessage = managed.stderrTail.snapshot().lastOrNull()
                    .takeIf { exitCode != ProcessStatus.EXIT_OK },
            ),
        )

        if (exitCode == ProcessStatus.EXIT_OK) {
            logRepository.addLog(
                managed.tag,
                LogSource.STDOUT,
                "[SYSTEM] Process ${managed.tag} completed with code 0",
            )
            return Result.success(getProcessStatus(managed.tag))
        }

        val stderr = managed.stderrTail.snapshot()
        logRepository.addLog(
            managed.tag,
            LogSource.STDERR,
            "[SYSTEM] Process ${managed.tag} failed to start (exit code $exitCode)" +
                (stderr.lastOrNull()?.let { ": $it" } ?: ""),
        )
        return Result.failure(ProcessStartupException(managed.tag, exitCode, stderr))
    }

    /**
     * Stops [tag]: SIGTERM, then SIGKILL after [stopTimeoutMs], then closes the streams.
     *
     * @return `true` when the process is gone (or was not running), `false` when the
     *   termination itself threw.
     */
    suspend fun stopProcess(tag: ProcessTag): Boolean {
        publishAction(tag, ProcessAction.STOP)
        return try {
            withContext(ioDispatcher) { stopNow(tag) }
        } finally {
            clearAction(tag, ProcessAction.STOP)
        }
    }

    /** Blocking body of [stopProcess]; runs entirely on [ioDispatcher]. */
    private fun stopNow(tag: ProcessTag): Boolean {
        val managed = activeProcesses.remove(tag)
        if (managed == null) {
            return true
        }

        managed.stopping = true

        updateStatus(
            tag,
            ProcessStatus(
                tag = tag,
                isRunning = false,
                pid = managed.pid,
                exitCode = null,
                command = managed.command,
            ),
        )

        return try {
            if (isProcessAlive(managed.process)) {
                managed.process.destroy() // SIGTERM
            }

            var exited = awaitExit(managed.process, stopTimeoutMs)
            if (!exited) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    managed.process.destroyForcibly() // SIGKILL
                } else {
                    managed.process.destroy()
                }
                exited = awaitExit(managed.process, FORCE_KILL_TIMEOUT_MS)
            }

            awaitDrain(managed)
            managed.closingStreams = true
            managed.jobs.forEach { it.cancel() }
            closeQuietly(managed.process)

            val exitCode = runCatching { managed.process.exitValue() }.getOrNull()
            updateStatus(
                tag,
                ProcessStatus(
                    tag = tag,
                    isRunning = false,
                    pid = managed.pid,
                    exitCode = exitCode,
                    command = managed.command,
                ),
            )
            logRepository.addLog(
                tag,
                if (exited) LogSource.STDOUT else LogSource.STDERR,
                if (exited) {
                    "[SYSTEM] Stopped $tag (exit code ${exitCode ?: "unknown"})"
                } else {
                    "[SYSTEM] Force-killed $tag after ${stopTimeoutMs}ms SIGTERM timeout"
                },
            )
            true
        } catch (e: Exception) {
            logRepository.addLog(tag, LogSource.STDERR, "[SYSTEM] Error stopping $tag: ${e.message}")
            updateStatus(tag, ProcessStatus(tag = tag, isRunning = false, pid = managed.pid, command = managed.command))
            false
        }
    }

    suspend fun stopAllProcesses() {
        activeProcesses.keys.toList().forEach { stopProcess(it) }
    }

    /**
     * Fire-and-forget shutdown for non-suspending callers (e.g. `Service.onDestroy`).
     * Runs on the manager's own scope so it outlives the calling component.
     */
    fun stopAllProcessesAsync() {
        coroutineScope.launch { stopAllProcesses() }
    }

    fun isProcessRunning(tag: ProcessTag): Boolean {
        val managed = activeProcesses[tag] ?: return false
        return isProcessAlive(managed.process)
    }

    fun getProcessStatus(tag: ProcessTag): ProcessStatus {
        val managed = activeProcesses[tag]
        return _processStatuses.value[tag]
            ?: ProcessStatus(tag = tag, isRunning = managed != null && isProcessAlive(managed.process))
    }

    fun shutdown() {
        coroutineScope.cancel()
    }

    /**
     * Substitutes `argv[0]` of the requested command with the packaged executable for this ABI.
     * Nothing outside [nativeLibraryDir] is ever considered.
     */
    private fun resolveExecutable(tag: ProcessTag, requested: String?): File? {
        if (requested.isNullOrBlank()) return null

        val absolute = File(requested)
        if (absolute.isAbsolute && absolute.isFile) return absolute

        val dir = nativeLibraryDir ?: return null
        if (!dir.isDirectory) return null

        val cleaned = absolute.name.removePrefix("lib").removeSuffix(".so")
        val tagName = tag.name.lowercase()

        return sequenceOf("lib$cleaned.so", cleaned, "lib$tagName.so", tagName)
            .map { File(dir, it) }
            .firstOrNull { it.isFile }
    }

    private fun awaitDrain(managed: ManagedProcess) {
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(READER_DRAIN_TIMEOUT_MS)
        while (managed.drained.get() < DRAINED_PIPE_COUNT && System.nanoTime() < deadline) {
            runCatching { Thread.sleep(POLL_INTERVAL_MS) }
        }
    }

    /** Publishes [action] for [tag] so the UI can react before any process work completes. */
    private fun publishAction(tag: ProcessTag, action: ProcessAction) {
        _pendingActions.update { current -> current + (tag to action) }
    }

    /** Clears [action] for [tag], but never the opposite action of a request that overtook it. */
    private fun clearAction(tag: ProcessTag, action: ProcessAction) {
        _pendingActions.update { current ->
            if (current[tag] == action) current - tag else current
        }
    }

    /** Waits up to [timeoutMs] for the child to exit. Blocking; call from [Dispatchers.IO]. */
    private fun awaitExit(process: Process, timeoutMs: Long): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            return runCatching { process.waitFor(timeoutMs, TimeUnit.MILLISECONDS) }.getOrDefault(false)
        }
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
        while (System.nanoTime() < deadline) {
            if (!isProcessAlive(process)) return true
            runCatching { Thread.sleep(POLL_INTERVAL_MS) }
        }
        return !isProcessAlive(process)
    }

    private fun isProcessAlive(process: Process): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            process.isAlive
        } else {
            try {
                process.exitValue()
                false
            } catch (_: IllegalThreadStateException) {
                true
            }
        }

    private fun closeQuietly(process: Process) {
        listOf(process.inputStream, process.errorStream, process.outputStream).forEach {
            runCatching { it.close() }
        }
    }

    /** Reads the PID from `Process.toString()`; no reflection on non-SDK internals. */
    private fun extractPid(process: Process): Long? =
        runCatching { PID_PATTERN.find(process.toString())?.groupValues?.getOrNull(1)?.toLongOrNull() }
            .getOrNull()

    /** Replaces the `--pass` value so credentials never reach the log console. */
    private fun redacted(command: List<String>): String {
        val masked = command.toMutableList()
        masked.forEachIndexed { index, token ->
            when {
                token == PASS_FLAG && index + 1 < masked.size -> masked[index + 1] = MASK
                token.startsWith("$PASS_FLAG=") -> masked[index] = "$PASS_FLAG=$MASK"
            }
        }
        return masked.joinToString(" ")
    }

    private fun updateStatus(tag: ProcessTag, status: ProcessStatus) {
        _processStatuses.update { current -> current + (tag to status) }
    }

    /** Fixed-size FIFO of the most recent stderr lines, used for startup diagnostics. */
    private class BoundedLineBuffer(private val capacity: Int) {
        private val lines = ArrayDeque<String>(capacity)

        @Synchronized
        fun add(line: String) {
            if (lines.size >= capacity) lines.removeFirst()
            lines.addLast(line)
        }

        @Synchronized
        fun snapshot(): List<String> = lines.toList()
    }

    companion object {
        private const val DEFAULT_STOP_TIMEOUT_MS = 2_000L
        private const val DEFAULT_STARTUP_PROBE_MS = 300L
        private const val FORCE_KILL_TIMEOUT_MS = 500L
        private const val READER_DRAIN_TIMEOUT_MS = 250L
        private const val POLL_INTERVAL_MS = 25L
        private const val STDERR_TAIL_LINES = 64

        private const val DRAINED_PIPE_COUNT = 2

        private const val UNKNOWN_EXIT_CODE = ProcessStatus.EXIT_UNKNOWN
        private const val PASS_FLAG = "--pass"
        private const val MASK = "***"

        private val PID_PATTERN = Regex("""pid=(\d+)""")
    }
}
