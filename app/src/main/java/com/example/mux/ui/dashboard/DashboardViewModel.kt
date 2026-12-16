package com.example.mux.ui.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.mux.MuxApplication
import com.example.mux.process.manager.NativeProcessManager
import com.example.mux.process.model.LogSource
import com.example.mux.process.model.ProcessAction
import com.example.mux.process.model.ProcessLogEntry
import com.example.mux.process.model.ProcessStatus
import com.example.mux.process.model.ProcessTag
import com.example.mux.process.rclone.ClientConnectionDetails
import com.example.mux.process.rclone.ClientConnectionHelper
import com.example.mux.process.rclone.RcloneConfigManager
import com.example.mux.process.rclone.RcloneProcessController
import com.example.mux.process.rclone.ServerCredentialsGenerator
import com.example.mux.process.rclone.ServerProtocol
import com.example.mux.process.rclone.ServerSettings
import com.example.mux.process.repository.ProcessLogRepository
import com.example.mux.process.rsync.RsyncDaemonController
import com.example.mux.process.tuna.TunaProcessController
import com.example.mux.process.tuna.TunaPublicUrl
import com.example.mux.service.LocalAddressResolver
import com.example.mux.service.LocalNetworkAccess
import com.example.mux.service.ServerHost
import com.example.mux.service.ServiceBackedServerHost
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class LogSourceFilter { ALL, STDOUT, STDERR }
enum class LogTagFilter { ALL, RCLONE, RSYNC, TUNA }

data class DashboardUiState(
    val rcloneStatus: ProcessStatus = ProcessStatus(tag = ProcessTag.RCLONE, isRunning = false),
    val rsyncStatus: ProcessStatus = ProcessStatus(tag = ProcessTag.RSYNC, isRunning = false),
    val tunaStatus: ProcessStatus = ProcessStatus(tag = ProcessTag.TUNA, isRunning = false),
    val pendingActions: Map<ProcessTag, ProcessAction> = emptyMap(),
    val config: ServerSettings? = null,
    val localHost: String? = null,
    val tunaEndpoint: TunaPublicUrl? = null,
    /** Route to the rclone file server, e.g. a WebDAV URL. */
    val connections: List<ClientConnectionDetails> = emptyList(),
    val rsyncConnections: List<ClientConnectionDetails> = emptyList(),
    val sourceFilter: LogSourceFilter = LogSourceFilter.ALL,
    val tagFilter: LogTagFilter = LogTagFilter.ALL,
    val isAutoScrollEnabled: Boolean = true,
    val statusMessage: String? = null,
    /** `true` when the OS revoked the foreground state; the server must be restarted. */
    val isRestartRequired: Boolean = false,
) {
    val activeProtocol: ServerProtocol get() = config?.rclone?.protocol ?: ServerProtocol.SFTP

    /** `true` when either server is up, so the dashboard can pick a sensible default. */
    val isAnyServerRunning: Boolean get() = rcloneStatus.isRunning || rsyncStatus.isRunning

    /** `true` when the Tuna tunnel can reach a running server. */
    val isTunnelUseful: Boolean
        get() = rcloneStatus.isRunning || rsyncStatus.isRunning
}

class DashboardViewModel(
    private val nativeProcessManager: NativeProcessManager,
    private val rcloneProcessController: RcloneProcessController,
    private val rsyncDaemonController: RsyncDaemonController,
    private val tunaProcessController: TunaProcessController,
    private val configManager: RcloneConfigManager,
    private val processLogRepository: ProcessLogRepository,
    private val serverHost: ServerHost,
    private val isLocalNetworkGranted: () -> Boolean = { true },
    private val resolveLocalHost: () -> String? = { null },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    private val _sourceFilter = MutableStateFlow(LogSourceFilter.ALL)
    private val _tagFilter = MutableStateFlow(LogTagFilter.ALL)
    private val _isAutoScrollEnabled = MutableStateFlow(true)
    private val _statusMessage = MutableStateFlow<String?>(null)
    private val _config = MutableStateFlow<ServerSettings?>(null)
    private val _localHost = MutableStateFlow<String?>(null)

    init {
        viewModelScope.launch {
            _config.value = withContext(ioDispatcher) { configManager.loadConfig() }
        }
        refreshLocalHost()
    }

    private data class Filters(
        val source: LogSourceFilter,
        val tag: LogTagFilter,
        val autoScroll: Boolean,
        val message: String?,
    )

    private data class ServerStatuses(
        val rclone: ProcessStatus,
        val rsync: ProcessStatus,
        val tuna: ProcessStatus,
    )

    private val filtersFlow = combine(
        _sourceFilter,
        _tagFilter,
        _isAutoScrollEnabled,
        _statusMessage,
    ) { source, tag, autoScroll, message -> Filters(source, tag, autoScroll, message) }

    private val statusesFlow: Flow<ServerStatuses> = nativeProcessManager.processStatuses
        .map { statuses ->
            ServerStatuses(
                rclone = statuses[ProcessTag.RCLONE]
                    ?: ProcessStatus(tag = ProcessTag.RCLONE, isRunning = false),
                rsync = statuses[ProcessTag.RSYNC]
                    ?: ProcessStatus(tag = ProcessTag.RSYNC, isRunning = false),
                tuna = statuses[ProcessTag.TUNA]
                    ?: ProcessStatus(tag = ProcessTag.TUNA, isRunning = false),
            )
        }

    private val tunaEndpointFlow: Flow<TunaPublicUrl?> = processLogRepository.logs
        .map { logs -> TunaPublicUrl.fromLogs(logs.asSequence().filter { it.processTag == ProcessTag.TUNA }.map { it.message }) }
        .distinctUntilChanged()

    private data class ProcessSnapshot(
        val statuses: ServerStatuses,
        val pendingActions: Map<ProcessTag, ProcessAction>,
    )

    private val processFlow: Flow<ProcessSnapshot> = combine(
        statusesFlow,
        nativeProcessManager.pendingActions,
    ) { statuses, pendingActions -> ProcessSnapshot(statuses, pendingActions) }

    val uiState: StateFlow<DashboardUiState> = combine(
        processFlow,
        serverHost.restartRequired,
        filtersFlow,
        _config,
        _localHost,
    ) { processes, restartRequired, filters, config, localHost ->
        StatusSnapshot(processes, restartRequired, filters, config, localHost)
    }.combine(tunaEndpointFlow) { snapshot, announcedEndpoint ->
        snapshot.toUiState(announcedEndpoint)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = DashboardUiState(),
    )

    private data class StatusSnapshot(
        val processes: ProcessSnapshot,
        val restartRequired: Boolean,
        val filters: Filters,
        val config: ServerSettings?,
        val localHost: String?,
    ) {
        fun toUiState(announcedEndpoint: TunaPublicUrl?): DashboardUiState {
            val statuses = processes.statuses
            val tunaEndpoint = announcedEndpoint?.takeIf { statuses.tuna.isRunning }

            return DashboardUiState(
                rcloneStatus = statuses.rclone,
                rsyncStatus = statuses.rsync,
                tunaStatus = statuses.tuna,
                pendingActions = processes.pendingActions,
                config = config,
                localHost = localHost,
                tunaEndpoint = tunaEndpoint,
                connections = config?.let { settings ->
                    val rclone = settings.rclone
                    listOfNotNull(
                        ClientConnectionHelper.forLocal(rclone, localHost),
                        ClientConnectionHelper.forTuna(rclone, tunaEndpoint),
                    )
                }.orEmpty(),
                rsyncConnections = config?.let { settings ->
                    val rsync = settings.rsync
                    listOfNotNull(
                        ClientConnectionHelper.forLocal(rsync, localHost),
                        ClientConnectionHelper.forTuna(rsync, tunaEndpoint),
                    )
                }.orEmpty(),
                sourceFilter = filters.source,
                tagFilter = filters.tag,
                isAutoScrollEnabled = filters.autoScroll,
                statusMessage = filters.message,
                isRestartRequired = restartRequired,
            )
        }
    }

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
                LogTagFilter.RSYNC -> entry.processTag == ProcessTag.RSYNC
                LogTagFilter.TUNA -> entry.processTag == ProcessTag.TUNA
            }
            matchSource && matchTag
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
    )

    /**
     * Switches the rclone file server's protocol.
     *
     * Every rclone backend shares one port and one binary, so a live server is restarted with the
     * new argv instead of being left running against the old one.
     */
    fun selectProtocol(protocol: ServerProtocol) {
        viewModelScope.launch {
            if (protocol.isRsyncDaemon) return@launch

            val wasRunning = rcloneProcessController.isServerRunning()
            if (wasRunning) {
                rcloneProcessController.stopServer()
                serverHost.stop(ProcessTag.RCLONE)
            }

            val updated = withContext(ioDispatcher) { configManager.updateProtocol(protocol) }
            _config.value = updated
            _statusMessage.value = if (wasRunning) {
                "Server stopped: ${protocol.label} needs a restart."
            } else {
                "Switched to ${protocol.label} on port ${updated.rclone.listeningPort}."
            }
        }
    }

    /** Regenerates Basic-Auth credentials and persists them in the protocol's encoding. */
    fun generateCredentials() {
        viewModelScope.launch {
            val credentials = ServerCredentialsGenerator.generate()
            val updated = withContext(ioDispatcher) {
                configManager.updateCredentials(credentials)
            }
            _config.value = updated

            // A password only takes effect when the server is restarted.
            if (rcloneProcessController.isServerRunning()) {
                restartServer(updated)
            } else {
                _statusMessage.value =
                    "Credentials generated for ${updated.rclone.protocol.label}."
            }
        }
    }

    fun updatePassThroughCredentials() {
        viewModelScope.launch {
            val updated = withContext(ioDispatcher) {
                configManager.updateCredentials(null, null)
            }
            _config.value = updated
            if (rcloneProcessController.isServerRunning()) {
                restartServer(updated)
            } else {
                _statusMessage.value = "Passwordless mode enabled."
            }
        }
    }

    fun startRclone() {
        viewModelScope.launch {
            if (!isLocalNetworkGranted()) {
                processLogRepository.addLog(
                    ProcessTag.RCLONE,
                    LogSource.STDERR,
                    "[SYSTEM] Refusing to start the ${activeProtocol().label} server: local network " +
                        "access is denied, so inbound connections would be silently dropped by the " +
                        "platform. Grant the 'Nearby devices' permission and retry.",
                )
                _statusMessage.value = LOCAL_NETWORK_DENIED_MESSAGE
                return@launch
            }

            val config = _config.value ?: withContext(ioDispatcher) { configManager.loadConfig() }
            serverHost.start(ProcessTag.RCLONE)
            serverHost.clearRestartRequired()
            val result = rcloneProcessController.startServer(config)
            _statusMessage.value = result.fold(
                onSuccess = {
                    "${config.rclone.protocol.label} server started on port " +
                        "${config.rclone.listeningPort}."
                },
                onFailure = {
                    serverHost.stop(ProcessTag.RCLONE)
                    "Failed to start ${config.rclone.protocol.label} server: ${it.message}"
                },
            )
            refreshLocalHost()
        }
    }

    fun stopRclone() {
        viewModelScope.launch {
            val success = rcloneProcessController.stopServer()
            serverHost.stop(ProcessTag.RCLONE)
            _statusMessage.value = if (success) "File server stopped." else "Failed to stop server"
            refreshLocalHost()
        }
    }

    fun startRsync() {
        viewModelScope.launch {
            if (!isLocalNetworkGranted()) {
                processLogRepository.addLog(
                    ProcessTag.RSYNC,
                    LogSource.STDERR,
                    "[SYSTEM] Refusing to start the rsync daemon: local network access is denied, " +
                        "so inbound connections would be silently dropped by the platform.",
                )
                _statusMessage.value = LOCAL_NETWORK_DENIED_MESSAGE
                return@launch
            }

            val config = _config.value ?: withContext(ioDispatcher) { configManager.loadConfig() }
            serverHost.start(ProcessTag.RSYNC)
            serverHost.clearRestartRequired()
            val result = rsyncDaemonController.startDaemon(config)
            _statusMessage.value = result.fold(
                onSuccess = {
                    "rsync daemon started on port ${config.rsync.port}."
                },
                onFailure = {
                    serverHost.stop(ProcessTag.RSYNC)
                    "Failed to start rsync daemon: ${it.message}"
                },
            )
            refreshLocalHost()
        }
    }

    fun stopRsync() {
        viewModelScope.launch {
            val success = rsyncDaemonController.stopDaemon()
            serverHost.stop(ProcessTag.RSYNC)
            _statusMessage.value = if (success) "rsync daemon stopped." else "Failed to stop rsync daemon"
            refreshLocalHost()
        }
    }

    /** Regenerates the rsync daemon's own credential pair (plaintext, unlike rclone's). */
    fun generateRsyncCredentials() {
        viewModelScope.launch {
            val credentials = ServerCredentialsGenerator.generate()
            val updated = withContext(ioDispatcher) {
                configManager.updateRsyncCredentials(credentials.userName, credentials.password)
            }
            _config.value = updated

            if (rsyncDaemonController.isDaemonRunning()) {
                restartRsync(updated)
            } else {
                _statusMessage.value = "rsync credentials generated."
            }
        }
    }

    fun clearRsyncCredentials() {
        viewModelScope.launch {
            val updated = withContext(ioDispatcher) { configManager.updateRsyncCredentials(null, null) }
            _config.value = updated
            if (rsyncDaemonController.isDaemonRunning()) {
                restartRsync(updated)
            } else {
                _statusMessage.value = "rsync daemon is now anonymous."
            }
        }
    }

    fun setRsyncModuleName(name: String) {
        viewModelScope.launch {
            val updated = withContext(ioDispatcher) { configManager.updateRsyncModuleName(name) }
            _config.value = updated
            if (rsyncDaemonController.isDaemonRunning()) {
                restartRsync(updated)
            } else {
                _statusMessage.value = "rsync module renamed to \"${updated.rsync.safeModuleName}\"."
            }
        }
    }

    fun setRsyncFolder(path: String?) {
        viewModelScope.launch {
            val updated = withContext(ioDispatcher) { configManager.updateRsyncPath(path) }
            _config.value = updated
            if (rsyncDaemonController.isDaemonRunning()) {
                restartRsync(updated)
            } else {
                val folder = updated.rsync.rootPath(updated.rclone.rootPath)
                _statusMessage.value = "rsync is now sharing $folder."
            }
        }
    }

    private suspend fun restartRsync(settings: ServerSettings) {
        rsyncDaemonController.stopDaemon()
        serverHost.start(ProcessTag.RSYNC)
        val result = rsyncDaemonController.startDaemon(settings)
        _statusMessage.value = result.fold(
            onSuccess = { "Restarted rsync daemon with the new credentials." },
            onFailure = {
                serverHost.stop(ProcessTag.RSYNC)
                "Failed to restart rsync daemon: ${it.message}"
            },
        )
    }

    fun startTuna() {
        viewModelScope.launch {
            val config = _config.value ?: withContext(ioDispatcher) { configManager.loadConfig() }
            val tunnel = rcloneProcessController.tunnelConfig(config)
                ?: rsyncDaemonController.tunnelConfig(config).takeIf {
                    rsyncDaemonController.isDaemonRunning()
                }
            if (tunnel == null) {
                // NFS is unauthenticated: a public URL would expose the storage read-write.
                _statusMessage.value =
                    TUNNEL_UNAVAILABLE_MESSAGE.format(config.rclone.protocol.label)
                return@launch
            }

            serverHost.start(ProcessTag.TUNA)
            serverHost.clearRestartRequired()
            val result = tunaProcessController.startTunnel(tunnel)
            _statusMessage.value = result.fold(
                onSuccess = {
                    "Tuna tunnel started: ${tunnel.protocol.value} ${tunnel.localPort}."
                },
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

    fun refreshLocalHost() {
        viewModelScope.launch {
            _localHost.value = withContext(ioDispatcher) { resolveLocalHost() }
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

    private fun activeProtocol(): ServerProtocol =
        _config.value?.rclone?.protocol ?: ServerProtocol.SFTP

    /** Restarts the rclone file server after a credential change. */
    private suspend fun restartServer(settings: ServerSettings) {
        rcloneProcessController.stopServer()
        serverHost.start(ProcessTag.RCLONE)
        val result = rcloneProcessController.startServer(settings)
        if (result.isFailure) serverHost.stop(ProcessTag.RCLONE)
        _statusMessage.value = result.fold(
            onSuccess = {
                "Restarted ${settings.rclone.protocol.label} with the new credentials."
            },
            onFailure = { "Failed to restart server: ${it.message}" },
        )
    }

    companion object {
        internal const val TUNNEL_UNAVAILABLE_MESSAGE =
            "%s cannot be tunnelled: it has no authentication, so a public URL would expose " +
                "your storage to anyone who has the link. Use WebDAV, SFTP or HTTP to connect " +
                "from outside your network."

        internal const val LOCAL_NETWORK_DENIED_MESSAGE =
            "Cannot start the file server: local network access is denied. On Android 17+ this " +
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
                rsyncDaemonController = app.rsyncDaemonController,
                tunaProcessController = app.tunaProcessController,
                configManager = app.rcloneConfigManager,
                processLogRepository = app.processLogRepository,
                serverHost = ServiceBackedServerHost(app),
                isLocalNetworkGranted = { LocalNetworkAccess.isGranted(app) },
                resolveLocalHost = { LocalAddressResolver.resolve(app) },
            ) as T
        }
    }
}
