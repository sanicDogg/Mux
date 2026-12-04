package ru.mux.app.rclone

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import ru.mux.app.process.manager.BinaryManager
import ru.mux.app.process.manager.NativeProcessManager
import ru.mux.app.process.model.ProcessStatus
import ru.mux.app.process.model.ProcessTag
import ru.mux.app.process.repository.ProcessLogRepository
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
    val rcloneBinaryFile: File
        get() = binaryManager.getBinaryFile("rclone")

    fun buildCommand(config: RcloneConfig = configManager.loadConfig()): List<String> {
        val executable = if (rcloneBinaryFile.exists()) {
            rcloneBinaryFile.absolutePath
        } else {
            "rclone"
        }

        return buildList {
            add(executable)
            add(SERVE_COMMAND)
            add(SERVE_BACKEND)
            add(config.rootPath)

            add("--addr")
            add(":${config.sftpPort}")

            // rclone only accepts obscured passwords via --pass, so auth flags are
            // emitted only when the user configured a credential pair.
            config.userName?.let { user ->
                add("--user")
                add(user)
            }
            config.obscuredPassword?.let { password ->
                add("--pass")
                add(password)
            }

            add("--vfs-cache-mode")
            add(config.vfsCacheMode.value)

            if (config.readOnly) {
                add("--read-only")
            }

            addAll(config.extraFlags)
        }
    }

    fun startServer(config: RcloneConfig = configManager.loadConfig()): Result<ProcessStatus> {
        if (!configManager.validateConfig(config)) {
            return Result.failure(
                IllegalArgumentException("Invalid rclone config: port ${config.sftpPort}, root ${config.rootPath}")
            )
        }

        val binaryFile = binaryManager.extractBinaryFromAssets("rclone", "rclone")
        binaryManager.makeExecutable(binaryFile)

        val command = buildCommand(config)
        return processManager.startProcess(
            tag = ProcessTag.RCLONE,
            command = command,
            workingDir = File(config.rootPath).takeIf { it.isDirectory } ?: configManager.serverDir,
        )
    }

    fun stopServer(): Boolean {
        return processManager.stopProcess(ProcessTag.RCLONE)
    }

    fun isServerRunning(): Boolean {
        return processManager.isProcessRunning(ProcessTag.RCLONE)
    }

    fun getServerStatus(): ProcessStatus {
        return processManager.getProcessStatus(ProcessTag.RCLONE)
    }

    fun observeLogs(): Flow<String> {
        return logRepository.logStream
            .filter { it.processTag == ProcessTag.RCLONE }
            .map { "[${it.source}] ${it.formattedTimestamp}: ${it.message}" }
    }

    /** e.g. `sftp -P 2022 user@<device-ip>` — handy for the dashboard subtitle. */
    fun buildConnectionHint(config: RcloneConfig = configManager.loadConfig()): String {
        val user = config.userName ?: "Anonymous"
        return "sftp -P ${config.sftpPort} $user@<device-ip>"
    }

    companion object {
        private const val SERVE_COMMAND = "serve"
        private const val SERVE_BACKEND = "sftp"
    }
}
