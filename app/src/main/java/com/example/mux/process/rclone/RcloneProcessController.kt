package com.example.mux.process.rclone

import com.example.mux.process.manager.BinaryManager
import com.example.mux.process.manager.NativeProcessManager
import com.example.mux.process.model.ProcessStatus
import com.example.mux.process.model.ProcessTag
import com.example.mux.process.repository.ProcessLogRepository
import com.example.mux.process.tuna.TunaConfig
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File

class RcloneProcessController(
    private val processManager: NativeProcessManager,
    private val binaryManager: BinaryManager,
    private val configManager: RcloneConfigManager,
    private val logRepository: ProcessLogRepository,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    /** The packaged executable, or `null` when it is not shipped for this ABI. */
    val rcloneBinary: File? get() = binaryManager.findBinary(BINARY_NAME)

    /**
     * Builds the full argv for `rclone serve <protocol>`.
     *
     * Emitted flags are limited to what the *selected backend* actually defines: rclone aborts
     * with `unknown flag` before binding the port, so a flag borrowed from another subcommand is
     * a hard startup failure rather than a no-op.
     */
    fun buildCommand(config: RcloneConfig = configManager.loadConfig()): List<String> {
        val executable = rcloneBinary?.absolutePath ?: BINARY_NAME
        val protocol = config.protocol
        val extraFlags = config.extraFlags

        return buildList {
            add(executable)
            add(SERVE_COMMAND)
            add(protocol.backend)
            add(config.rootPath)

            add(ADDR_FLAG)
            add(":${config.port}")

            val userName = config.userName?.takeIf { it.isNotBlank() }
            val password = config.password?.takeIf { it.isNotBlank() }
            if (protocol.supportsAuthentication && userName != null && password != null) {
                add(USER_FLAG)
                add(userName)
                add(PASS_FLAG)
                add(password)
            } else if (protocol == ServerProtocol.SFTP &&
                !hasFlag(NO_AUTH_FLAG, extraFlags) &&
                !hasFlag(AUTHORIZED_KEYS_FLAG, extraFlags)
            ) {
                add(NO_AUTH_FLAG)
            }

            if (!hasLogLevel(extraFlags)) {
                add(VERBOSE_FLAG)
            }

            add(VFS_CACHE_MODE_FLAG)
            add(config.effectiveVfsCacheMode.value)

            add(CACHE_DIR_FLAG)
            add(configManager.vfsCacheDir.absolutePath)

            // Skips a stat+modtime round-trip per file. Trade-off: clients see an upload time
            // rather than the original mtime, which is exactly what fast bulk transfers want.
            add(NO_MODTIME_FLAG)

            if (protocol != ServerProtocol.SFTP && !hasFlag(BUFFER_SIZE_FLAG, extraFlags)) {
                // Larger transfer buffers mean fewer read/write syscalls per gigabyte.
                add(BUFFER_SIZE_FLAG)
                add(DEFAULT_BUFFER_SIZE)
            }

            addAll(extraFlags)
        }
    }

    fun tunnelConfig(config: RcloneConfig = configManager.loadConfig()): TunaConfig? {
        val tunnelProtocol = config.protocol.tunnelProtocol ?: return null
        return TunaConfig(
            localPort = config.port,
            protocol = tunnelProtocol,
            subdomain = config.tunnelSubdomain,
        )
    }

    suspend fun startServer(config: RcloneConfig? = null): Result<ProcessStatus> =
        withContext(ioDispatcher) {
            val resolved = config ?: configManager.loadConfig()

            if (!configManager.validateConfig(resolved)) {
                return@withContext Result.failure(
                    IllegalArgumentException(
                        "Invalid rclone config: port ${resolved.port}, root ${resolved.rootPath}"
                    )
                )
            }

            configManager.vfsCacheDir.mkdirs()

            processManager.startProcess(
                tag = ProcessTag.RCLONE,
                command = buildCommand(resolved),
                workingDir = File(resolved.rootPath).takeIf { it.isDirectory } ?: configManager.serverDir,
            )
        }

    suspend fun stopServer(): Boolean = processManager.stopProcess(ProcessTag.RCLONE)

    fun isServerRunning(): Boolean = processManager.isProcessRunning(ProcessTag.RCLONE)

    fun getServerStatus(): ProcessStatus = processManager.getProcessStatus(ProcessTag.RCLONE)

    fun observeLogs(): Flow<String> = logRepository.logStream
        .filter { it.processTag == ProcessTag.RCLONE }
        .map { "[${it.source}] ${it.formattedTimestamp}: ${it.message}" }

    /** One-line hint for the dashboard subtitle, e.g. `sftp -P 2022 user@<device-ip>`. */
    fun buildConnectionHint(config: RcloneConfig = configManager.loadConfig()): String =
        when (config.protocol) {
            ServerProtocol.SFTP -> "sftp -P ${config.port} ${config.userName ?: "Anonymous"}@<device-ip>"
            ServerProtocol.WEBDAV, ServerProtocol.HTTP -> "http://<device-ip>:${config.port}"
            ServerProtocol.NFS -> "mount -t nfs -o " +
                "${ClientConnectionHelper.nfsMountOptions(config.port)} " +
                "<device-ip>:/ ${ClientConnectionHelper.NFS_MOUNT_POINT}"

            ServerProtocol.RSYNC -> "rsync://<device-ip>:${ServerProtocol.RSYNC.daemonPort}/" +
                "${config.rsync.safeModuleName}/"
        }

    private fun hasFlag(flag: String, flags: List<String>): Boolean =
        flags.any { it == flag || it.startsWith("$flag=") }

    private fun hasLogLevel(flags: List<String>): Boolean =
        flags.any { SHORT_VERBOSE.matches(it) || it == LOG_LEVEL_FLAG || it.startsWith("$LOG_LEVEL_FLAG=") }

    companion object {
        private const val BINARY_NAME = "rclone"
        private const val SERVE_COMMAND = "serve"

        private const val ADDR_FLAG = "--addr"
        private const val USER_FLAG = "--user"
        private const val PASS_FLAG = "--pass"
        private const val NO_AUTH_FLAG = "--no-auth"
        private const val AUTHORIZED_KEYS_FLAG = "--authorized-keys"
        private const val LOG_LEVEL_FLAG = "--log-level"
        private const val VERBOSE_FLAG = "-v"
        private const val VFS_CACHE_MODE_FLAG = "--vfs-cache-mode"
        private const val CACHE_DIR_FLAG = "--cache-dir"
        private const val NO_MODTIME_FLAG = "--no-modtime"
        private const val BUFFER_SIZE_FLAG = "--buffer-size"

        const val DEFAULT_BUFFER_SIZE = "64M"

        /** Matches `-v`, `-vv`, `-vvv`, ... but not `--verbose`. */
        private val SHORT_VERBOSE = Regex("-v+")
    }
}
