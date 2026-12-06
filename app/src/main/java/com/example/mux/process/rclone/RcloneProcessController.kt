package com.example.mux.process.rclone

import com.example.mux.process.manager.BinaryManager
import com.example.mux.process.manager.NativeProcessManager
import com.example.mux.process.model.ProcessStatus
import com.example.mux.process.model.ProcessTag
import com.example.mux.process.repository.ProcessLogRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import java.io.File

/**
 * Runs `rclone serve sftp` as a managed child process, exposing [RcloneConfig.rootPath]
 * to any SFTP client (Finder, WinSCP, sshfs, rclone mount, ...).
 */
class RcloneProcessController(
    private val processManager: NativeProcessManager,
    private val binaryManager: BinaryManager,
    private val configManager: RcloneConfigManager,
    private val logRepository: ProcessLogRepository,
) {
    /** The packaged executable, or `null` when it is not shipped for this ABI. */
    val rcloneBinary: File? get() = binaryManager.findBinary(BINARY_NAME)

    fun buildCommand(config: RcloneConfig = configManager.loadConfig()): List<String> {
        val executable = rcloneBinary?.absolutePath ?: BINARY_NAME

        val userName = config.userName?.takeIf { it.isNotBlank() }
        val obscuredPassword = config.obscuredPassword?.takeIf { it.isNotBlank() }
        val extraFlags = config.extraFlags

        return buildList {
            add(executable)
            add(SERVE_COMMAND)
            add(SERVE_BACKEND)
            add(config.rootPath)

            add("--addr")
            add(":${config.sftpPort}")

            // rclone only accepts obscured passwords via --pass, so auth flags are
            // emitted only when the user configured a credential pair.
            userName?.let { user ->
                add("--user")
                add(user)
            }
            obscuredPassword?.let { password ->
                add("--pass")
                add(password)
            }

            if (userName == null &&
                obscuredPassword == null &&
                !hasNoAuth(extraFlags) &&
                !hasAuthorizedKeys(extraFlags)
            ) {
                add(NO_AUTH_FLAG)
            }

            if (!hasLogLevel(extraFlags)) {
                add(VERBOSE_FLAG)
            }

            add("--vfs-cache-mode")
            add(config.vfsCacheMode.value)

            add("--cache-dir")
            add(configManager.vfsCacheDir.absolutePath)

            add("--no-modtime")

            if (config.readOnly) {
                add("--read-only")
            }

            addAll(extraFlags)
        }
    }

    suspend fun startServer(config: RcloneConfig = configManager.loadConfig()): Result<ProcessStatus> {
        if (!configManager.validateConfig(config)) {
            return Result.failure(
                IllegalArgumentException("Invalid rclone config: port ${config.sftpPort}, root ${config.rootPath}")
            )
        }

        configManager.vfsCacheDir.mkdirs()

        return processManager.startProcess(
            tag = ProcessTag.RCLONE,
            command = buildCommand(config),
            workingDir = File(config.rootPath).takeIf { it.isDirectory } ?: configManager.serverDir,
        )
    }

    suspend fun stopServer(): Boolean = processManager.stopProcess(ProcessTag.RCLONE)

    fun isServerRunning(): Boolean = processManager.isProcessRunning(ProcessTag.RCLONE)

    fun getServerStatus(): ProcessStatus = processManager.getProcessStatus(ProcessTag.RCLONE)

    fun observeLogs(): Flow<String> = logRepository.logStream
        .filter { it.processTag == ProcessTag.RCLONE }
        .map { "[${it.source}] ${it.formattedTimestamp}: ${it.message}" }

    /** e.g. `sftp -P 2022 user@<device-ip>` — handy for the dashboard subtitle. */
    fun buildConnectionHint(config: RcloneConfig = configManager.loadConfig()): String {
        val user = config.userName ?: "Anonymous"
        return "sftp -P ${config.sftpPort} $user@<device-ip>"
    }

    private fun hasNoAuth(flags: List<String>): Boolean =
        flags.any { it == NO_AUTH_FLAG || it.startsWith("$NO_AUTH_FLAG=") }

    private fun hasAuthorizedKeys(flags: List<String>): Boolean =
        flags.any { it == AUTHORIZED_KEYS_FLAG || it.startsWith("$AUTHORIZED_KEYS_FLAG=") }

    private fun hasLogLevel(flags: List<String>): Boolean =
        flags.any { SHORT_VERBOSE.matches(it) || it == LOG_LEVEL_FLAG || it.startsWith("$LOG_LEVEL_FLAG=") }

    companion object {
        private const val BINARY_NAME = "rclone"
        private const val SERVE_COMMAND = "serve"
        private const val SERVE_BACKEND = "sftp"
        private const val NO_AUTH_FLAG = "--no-auth"
        private const val AUTHORIZED_KEYS_FLAG = "--authorized-keys"
        private const val LOG_LEVEL_FLAG = "--log-level"
        private const val VERBOSE_FLAG = "-v"

        /** Matches `-v`, `-vv`, `-vvv`, ... but not `--verbose`. */
        private val SHORT_VERBOSE = Regex("-v+")
    }
}
