package com.example.mux.ui.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.mux.MuxApplication
import com.example.mux.process.manager.NativeProcessManager
import com.example.mux.process.model.LogSource
import com.example.mux.process.model.ProcessLogEntry
import com.example.mux.process.model.ProcessStatus
import com.example.mux.process.model.ProcessTag
import com.example.mux.process.rclone.RcloneProcessController
import com.example.mux.process.repository.ProcessLogRepository
import com.example.mux.process.tuna.TunaConfig
import com.example.mux.process.tuna.TunaProcessController
import com.example.mux.service.LocalNetworkAccess
import com.example.mux.service.ServerHost
import com.example.mux.service.ServiceBackedServerHost
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class LogSourceFilter { ALL, STDOUT, STDERR }
enum class LogTagFilter { ALL, RCLONE, TUNA }

data class DashboardUiState(
    val rcloneStatus: ProcessStatus = ProcessStatus(tag = ProcessTag.RCLONE, isRunning = false),
    val tunaStatus: ProcessStatus = ProcessStatus(tag = ProcessTag.TUNA, isRunning = false),
    val sourceFilter: LogSourceFilter = LogSourceFilter.ALL,
    val tagFilter: LogTagFilter = LogTagFilter.ALL,
    val isAutoScrollEnabled: Boolean = true,
    val statusMessage: String? = null,
    /** `true` when the OS revoked the foreground state; the server must be restarted. */
    val isRestartRequired: Boolean = false,
)

class DashboardViewModel(
    private val nativeProcessManager: NativeProcessManager,
    private val rcloneProcessController: RcloneProcessController,
    private val tunaProcessController: TunaProcessController,
    private val processLogRepository: ProcessLogRepository,
    private val serverHost: ServerHost,
    private val isLocalNetworkGranted: () -> Boolean = { true },
) : ViewModel() {

    private val _sourceFilter = MutableStateFlow(LogSourceFilter.ALL)
    private val _tagFilter = MutableStateFlow(LogTagFilter.ALL)
    private val _isAutoScrollEnabled = MutableStateFlow(true)
    private val _statusMessage = MutableStateFlow<String?>(null)

    private data class Filters(
        val source: LogSourceFilter,
        val tag: LogTagFilter,
        val autoScroll: Boolean,
        val message: String?,
    )

    private val filtersFlow = combine(
        _sourceFilter,
        _tagFilter,
        _isAutoScrollEnabled,
        _statusMessage,
    ) { source, tag, autoScroll, message -> Filters(source, tag, autoScroll, message) }

    val uiState: StateFlow<DashboardUiState> = combine(
        nativeProcessManager.processStatuses,
        serverHost.restartRequired,
        filtersFlow,
    ) { statuses, restartRequired, filters ->
        DashboardUiState(
            rcloneStatus = statuses[ProcessTag.RCLONE] ?: ProcessStatus(tag = ProcessTag.RCLONE, isRunning = false),
            tunaStatus = statuses[ProcessTag.TUNA] ?: ProcessStatus(tag = ProcessTag.TUNA, isRunning = false),
            sourceFilter = filters.source,
            tagFilter = filters.tag,
            isAutoScrollEnabled = filters.autoScroll,
            statusMessage = filters.message,
            isRestartRequired = restartRequired,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = DashboardUiState(),
    )

    val filteredLogs: StateFlow<List<ProcessLogEntry>> = combine(
        processLogRepository.logs,
        _sourceFilter,
        _tagFilter,
    ) { logs, sourceFilter, tagFilter ->
        logs.filter { entry ->
            val matchSource = when (sourceFilter) {
                LogSourceFilter.ALL -> true
                LogSourceFilter.STDOUT -> entry.source == LogSource.STDOUT
                LogSourceFilter.STDERR -> entry.source == LogSource.STDERR
            }
            val matchTag = when (tagFilter) {
                LogTagFilter.ALL -> true
                LogTagFilter.RCLONE -> entry.processTag == ProcessTag.RCLONE
                LogTagFilter.TUNA -> entry.processTag == ProcessTag.TUNA
            }
            matchSource && matchTag
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
    )

    fun startRclone() {
        viewModelScope.launch {
            if (!isLocalNetworkGranted()) {
                processLogRepository.addLog(
                    ProcessTag.RCLONE,
                    LogSource.STDERR,
                    "[SYSTEM] Refusing to start SFTP server: local network access is denied, so " +
                        "inbound connections would be silently dropped by the platform. " +
                        "Grant the 'Nearby devices' permission and retry.",
                )
                _statusMessage.value = LOCAL_NETWORK_DENIED_MESSAGE
                return@launch
            }

            serverHost.start(ProcessTag.RCLONE)
            serverHost.clearRestartRequired()
            val result = rcloneProcessController.startServer()
            _statusMessage.value = result.fold(
                onSuccess = { "SFTP server started." },
                onFailure = {
                    serverHost.stop(ProcessTag.RCLONE)
                    "Failed to start SFTP server: ${it.message}"
                },
            )
        }
    }

    fun stopRclone() {
        viewModelScope.launch {
            val success = rcloneProcessController.stopServer()
            serverHost.stop(ProcessTag.RCLONE)
            _statusMessage.value = if (success) "SFTP server stopped." else "Failed to stop SFTP server"
        }
    }

    fun startTuna(config: TunaConfig = TunaConfig()) {
        viewModelScope.launch {
            serverHost.start(ProcessTag.TUNA)
            serverHost.clearRestartRequired()
            val result = tunaProcessController.startTunnel(config)
            _statusMessage.value = result.fold(
                onSuccess = { "Tuna tunnel started." },
                onFailure = {
                    serverHost.stop(ProcessTag.TUNA)
                    "Failed to start Tuna tunnel: ${it.message}"
                },
            )
        }
    }

    fun stopTuna() {
        viewModelScope.launch {
            val success = tunaProcessController.stopTunnel()
            serverHost.stop(ProcessTag.TUNA)
            _statusMessage.value = if (success) "Tuna tunnel stopped." else "Failed to stop Tuna tunnel"
        }
    }

    fun setSourceFilter(filter: LogSourceFilter) {
        _sourceFilter.value = filter
    }

    fun setTagFilter(filter: LogTagFilter) {
        _tagFilter.value = filter
    }

    fun toggleAutoScroll() {
        _isAutoScrollEnabled.update { !it }
    }

    fun clearLogs() {
        processLogRepository.clearLogs()
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun getFormattedLogsText(): String {
        return filteredLogs.value.joinToString("\n") { entry ->
            "[${entry.processTag}][${entry.source}] ${entry.formattedTimestamp}: ${entry.message}"
        }
    }

    companion object {
        internal const val LOCAL_NETWORK_DENIED_MESSAGE =
            "Cannot start the SFTP server: local network access is denied. On Android 17+ this " +
                "permission is required to accept incoming connections — without it, clients " +
                "hang on 'Connecting…' instead of connecting. Grant 'Nearby devices' for Mux in " +
                "system settings."
    }

    class Factory(
        private val app: MuxApplication = MuxApplication.instance,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return DashboardViewModel(
                nativeProcessManager = app.nativeProcessManager,
                rcloneProcessController = app.rcloneProcessController,
                tunaProcessController = app.tunaProcessController,
                processLogRepository = app.processLogRepository,
                serverHost = ServiceBackedServerHost(app),
                isLocalNetworkGranted = { LocalNetworkAccess.isGranted(app) },
            ) as T
        }
    }
}
