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
import com.example.mux.service.ProcessServerService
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
)

class DashboardViewModel(
    private val nativeProcessManager: NativeProcessManager,
    private val rcloneProcessController: RcloneProcessController,
    private val tunaProcessController: TunaProcessController,
    private val processLogRepository: ProcessLogRepository,
    /** Promotes the app to a foreground process before a server is spawned. */
    private val foregroundServiceStarter: () -> Unit = {},
) : ViewModel() {

    private val _sourceFilter = MutableStateFlow(LogSourceFilter.ALL)
    private val _tagFilter = MutableStateFlow(LogTagFilter.ALL)
    private val _isAutoScrollEnabled = MutableStateFlow(true)
    private val _statusMessage = MutableStateFlow<String?>(null)

    val uiState: StateFlow<DashboardUiState> = combine(
        nativeProcessManager.processStatuses,
        _sourceFilter,
        _tagFilter,
        _isAutoScrollEnabled,
        _statusMessage,
    ) { statuses, sourceFilter, tagFilter, isAutoScroll, statusMessage ->
        val rcloneStatus = statuses[ProcessTag.RCLONE] ?: ProcessStatus(tag = ProcessTag.RCLONE, isRunning = false)
        val tunaStatus = statuses[ProcessTag.TUNA] ?: ProcessStatus(tag = ProcessTag.TUNA, isRunning = false)

        DashboardUiState(
            rcloneStatus = rcloneStatus,
            tunaStatus = tunaStatus,
            sourceFilter = sourceFilter,
            tagFilter = tagFilter,
            isAutoScrollEnabled = isAutoScroll,
            statusMessage = statusMessage,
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
            foregroundServiceStarter()
            val result = rcloneProcessController.startServer()
            _statusMessage.value = result.fold(
                onSuccess = { "SFTP server started." },
                onFailure = { "Failed to start SFTP server: ${it.message}" },
            )
        }
    }

    fun stopRclone() {
        viewModelScope.launch {
            val success = rcloneProcessController.stopServer()
            if (!success) {
                _statusMessage.value = "Failed to stop SFTP server"
            } else {
                _statusMessage.value = "SFTP server stopped."
            }
        }
    }

    fun startTuna(config: TunaConfig = TunaConfig()) {
        viewModelScope.launch {
            foregroundServiceStarter()
            val result = tunaProcessController.startTunnel(config)
            _statusMessage.value = result.fold(
                onSuccess = { "Tuna tunnel started." },
                onFailure = { "Failed to start Tuna tunnel: ${it.message}" },
            )
        }
    }

    fun stopTuna() {
        viewModelScope.launch {
            val success = tunaProcessController.stopTunnel()
            if (!success) {
                _statusMessage.value = "Failed to stop Tuna tunnel"
            } else {
                _statusMessage.value = "Tuna tunnel stopped."
            }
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
                foregroundServiceStarter = { ProcessServerService.start(app) },
            ) as T
        }
    }
}
