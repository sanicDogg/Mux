package com.example.mux.process.tuna

import com.example.mux.process.manager.BinaryManager
import com.example.mux.process.manager.NativeProcessManager
import com.example.mux.process.model.ProcessStatus
import com.example.mux.process.model.ProcessTag
import com.example.mux.process.repository.ProcessLogRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import java.io.File

enum class TunnelProtocol(val value: String) {
    HTTP("http"),
    HTTPS("https"),
    TCP("tcp"),
    UDP("udp")
}

data class TunaConfig(
    val localPort: Int = 8080,
    val protocol: TunnelProtocol = TunnelProtocol.HTTP,
    val remoteHost: String? = null,
    val subdomain: String? = null,
    val customFlags: List<String> = emptyList(),
)

class TunaProcessController(
    private val processManager: NativeProcessManager,
    private val binaryManager: BinaryManager,
    private val logRepository: ProcessLogRepository
) {
    /** The packaged executable, or `null` when it is not shipped for this ABI. */
    val tunaBinary: File? get() = binaryManager.findBinary(BINARY_NAME)

    fun buildCommand(config: TunaConfig): List<String> {
        val executable = tunaBinary?.absolutePath ?: BINARY_NAME

        val command = mutableListOf<String>()
        command.add(executable)
        command.add(config.protocol.value)
        command.add(config.localPort.toString())

        config.subdomain?.let {
            command.add("--subdomain")
            command.add(it)
        }

        config.remoteHost?.let {
            command.add("--remote-host")
            command.add(it)
        }

        if (config.customFlags.isNotEmpty()) {
            command.addAll(config.customFlags)
        }

        return command
    }

    suspend fun startTunnel(config: TunaConfig): Result<ProcessStatus> =
        processManager.startProcess(
            tag = ProcessTag.TUNA,
            command = buildCommand(config),
            workingDir = processManager.sandbox?.homeDir,
        )

    suspend fun stopTunnel(): Boolean = processManager.stopProcess(ProcessTag.TUNA)

    fun isTunnelRunning(): Boolean = processManager.isProcessRunning(ProcessTag.TUNA)

    fun getTunnelStatus(): ProcessStatus = processManager.getProcessStatus(ProcessTag.TUNA)

    fun observeLogs(): Flow<String> = logRepository.logStream
        .filter { it.processTag == ProcessTag.TUNA }
        .map { "[${it.source}] ${it.formattedTimestamp}: ${it.message}" }

    companion object {
        private const val BINARY_NAME = "tuna"
    }
}
