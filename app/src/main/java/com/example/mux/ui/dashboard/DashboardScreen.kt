package com.example.mux.ui.dashboard

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.mux.R
import com.example.mux.process.model.LogSource
import com.example.mux.process.model.ProcessAction
import com.example.mux.process.model.ProcessLogEntry
import com.example.mux.process.model.ProcessStatus
import com.example.mux.process.model.ProcessTag
import com.example.mux.process.rclone.ClientConnectionDetails
import com.example.mux.process.rclone.ClientConnectionHelper
import com.example.mux.process.rclone.RcloneConfig
import com.example.mux.process.rclone.RsyncSettings
import com.example.mux.process.rclone.ServerProtocol
import com.example.mux.process.rclone.ServerSettings
import com.example.mux.service.LocalNetworkAccess
import com.example.mux.service.SharedStorageAccess
import com.example.mux.ui.components.ProcessStatusCard
import com.example.mux.ui.components.WarningBanner
import com.example.mux.ui.theme.MuxTheme
import com.example.mux.ui.theme.spacing

@Composable
fun DashboardScreen(
    viewModel: DashboardViewModel,
    onOpenTerminalInspector: () -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState? = null,
    bottomInset: Dp = 0.dp
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val logs by viewModel.filteredLogs.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val clipboardLabel = stringResource(R.string.console_clipboard_label)
    val copiedMessage = stringResource(R.string.console_logs_copied)

    var isSharedStorageGranted by remember { mutableStateOf(SharedStorageAccess.isGranted(context)) }
    var isLocalNetworkGranted by remember { mutableStateOf(LocalNetworkAccess.isGranted(context)) }
    LifecycleResumeEffect(context) {
        isLocalNetworkGranted = LocalNetworkAccess.isGranted(context)
        isSharedStorageGranted = SharedStorageAccess.isGranted(context)
        onPauseOrDispose { }
    }

    LaunchedEffect(state.statusMessage) {
        state.statusMessage?.let { msg ->
            snackbarHostState?.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    DashboardContent(
        rcloneStatus = state.rcloneStatus,
        rsyncStatus = state.rsyncStatus,
        tunaStatus = state.tunaStatus,
        pendingActions = state.pendingActions,
        config = state.config,
        connections = state.connections,
        rsyncConnections = state.rsyncConnections,
        isRestartRequired = state.isRestartRequired,
        isLocalNetworkDenied = LocalNetworkAccess.isPermissionRequired() && !isLocalNetworkGranted,
        onLocalNetworkGranted = { isLocalNetworkGranted = true },
        isSharedStorageDenied = SharedStorageAccess.isPermissionRequired() && !isSharedStorageGranted,
        servedRoot = state.config?.rclone?.rootPath,
        onOpenStorageSettings = { SharedStorageAccess.openPermissionSettings(context) },
        logs = logs,
        sourceFilter = state.sourceFilter,
        tagFilter = state.tagFilter,
        isAutoScrollEnabled = state.isAutoScrollEnabled,
        onStartRclone = { viewModel.startRclone() },
        onStopRclone = { viewModel.stopRclone() },
        onStartRsync = { viewModel.startRsync() },
        onStopRsync = { viewModel.stopRsync() },
        onRsyncModuleNameChanged = { viewModel.setRsyncModuleName(it) },
        onRsyncFolderChanged = { viewModel.setRsyncFolder(it) },
        onGenerateRsyncCredentials = { viewModel.generateRsyncCredentials() },
        onClearRsyncCredentials = { viewModel.clearRsyncCredentials() },
        onStartTuna = { viewModel.startTuna() },
        onStopTuna = { viewModel.stopTuna() },
        onProtocolSelected = { viewModel.selectProtocol(it) },
        onGenerateCredentials = { viewModel.generateCredentials() },
        onClearCredentials = { viewModel.updatePassThroughCredentials() },
        onSourceFilterSelected = { viewModel.setSourceFilter(it) },
        onTagFilterSelected = { viewModel.setTagFilter(it) },
        onToggleAutoScroll = { viewModel.toggleAutoScroll() },
        onClearLogs = { viewModel.clearLogs() },
        onCopyLogs = {
            val text = viewModel.getFormattedLogsText()
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText(clipboardLabel, text))
            Toast.makeText(context, copiedMessage, Toast.LENGTH_SHORT).show()
        },
        onOpenTerminalInspector = onOpenTerminalInspector,
        modifier = modifier,
        bottomInset = bottomInset
    )
}

@Composable
fun DashboardContent(
    rcloneStatus: ProcessStatus,
    tunaStatus: ProcessStatus,
    rsyncStatus: ProcessStatus = ProcessStatus(tag = ProcessTag.RSYNC, isRunning = false),
    pendingActions: Map<ProcessTag, ProcessAction> = emptyMap(),
    config: ServerSettings? = null,
    connections: List<ClientConnectionDetails> = emptyList(),
    rsyncConnections: List<ClientConnectionDetails> = emptyList(),
    isRestartRequired: Boolean = false,
    isLocalNetworkDenied: Boolean = false,
    onLocalNetworkGranted: () -> Unit = {},
    isSharedStorageDenied: Boolean = false,
    servedRoot: String? = null,
    onOpenStorageSettings: () -> Unit = {},
    logs: List<ProcessLogEntry>,
    sourceFilter: LogSourceFilter,
    tagFilter: LogTagFilter,
    isAutoScrollEnabled: Boolean,
    onStartRclone: () -> Unit,
    onStopRclone: () -> Unit,
    onStartRsync: () -> Unit = {},
    onStopRsync: () -> Unit = {},
    onStartTuna: () -> Unit,
    onStopTuna: () -> Unit,
    onProtocolSelected: (ServerProtocol) -> Unit = {},
    onGenerateCredentials: () -> Unit = {},
    onClearCredentials: () -> Unit = {},
    onRsyncModuleNameChanged: (String) -> Unit = {},
    onRsyncFolderChanged: (String?) -> Unit = {},
    onGenerateRsyncCredentials: () -> Unit = {},
    onClearRsyncCredentials: () -> Unit = {},
    onSourceFilterSelected: (LogSourceFilter) -> Unit,
    onTagFilterSelected: (LogTagFilter) -> Unit,
    onToggleAutoScroll: () -> Unit,
    onClearLogs: () -> Unit,
    onCopyLogs: () -> Unit,
    onOpenTerminalInspector: () -> Unit,
    modifier: Modifier = Modifier,
    bottomInset: Dp = 0.dp
) {
    val spacing = MaterialTheme.spacing
    // The dashboard is constrained to the available screen height: status cards
    // take their intrinsic size and the console card fills the remaining space.
    val scrollState = rememberScrollState()
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(spacing.screenMargin),
        verticalArrangement = Arrangement.spacedBy(spacing.sectionGap)
    ) {
        if (isLocalNetworkDenied) {
            LocalNetworkAccessBanner(
                isDenied = true,
                onGranted = onLocalNetworkGranted,
            )
        }

        if (isRestartRequired) {
            RestartRequiredBanner(onRestart = onStartRclone)
        }

        if (isSharedStorageDenied) {
            StorageAccessBanner(
                servedRoot = servedRoot,
                onOpenSettings = onOpenStorageSettings,
            )
        }

        val windowSizeClass = currentWindowAdaptiveInfoV2().windowSizeClass
        val useTwoColumns = windowSizeClass.isWidthAtLeastBreakpoint(600)
        val rcloneConfig = config?.rclone
        val rsyncConfig = config?.rsync
        val protocol = rcloneConfig?.protocol ?: ServerProtocol.SFTP

        val serverSubtitle = if (rcloneConfig == null) {
            stringResource(R.string.dashboard_file_server_subtitle_stopped)
        } else {
            stringResource(
                R.string.dashboard_file_server_subtitle_running,
                protocol.backend,
                rcloneConfig.listeningPort,
            )
        }
        val rsyncSubtitle = if (rsyncConfig == null) {
            stringResource(R.string.dashboard_rsync_subtitle_stopped)
        } else {
            stringResource(
                R.string.dashboard_rsync_subtitle_running,
                rsyncConfig.port,
            )
        }

        val rcloneTransport = protocol.tunnelProtocol
        val tunaSubtitle = when {
            rcloneTransport != null -> stringResource(
                R.string.dashboard_tuna_subtitle_running,
                rcloneTransport.value,
                rcloneConfig?.listeningPort ?: protocol.defaultPort,
            )
            rsyncStatus.isRunning -> stringResource(
                R.string.dashboard_tuna_subtitle_running,
                ServerProtocol.RSYNC.tunnelProtocol?.value.orEmpty(),
                rsyncConfig?.port ?: ServerProtocol.RSYNC.daemonPort,
            )
            config == null -> stringResource(R.string.dashboard_tuna_subtitle_stopped)
            // NFS is unauthenticated, so there is no tunnel to describe.
            else -> stringResource(R.string.dashboard_tuna_subtitle_unavailable)
        }

        val isTunnelAvailable = rcloneTransport != null || rsyncStatus.isRunning

        if (useTwoColumns) {
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.sectionGap)) {
                ProcessStatusCard(
                    title = stringResource(R.string.dashboard_file_server_title),
                    status = rcloneStatus,
                    subtitle = serverSubtitle,
                    onStartClick = onStartRclone,
                    onStopClick = onStopRclone,
                    pendingAction = pendingActions[ProcessTag.RCLONE],
                    modifier = Modifier.weight(1f)
                )
                ProcessStatusCard(
                    title = stringResource(R.string.dashboard_rsync_title),
                    status = rsyncStatus,
                    subtitle = rsyncSubtitle,
                    onStartClick = onStartRsync,
                    onStopClick = onStopRsync,
                    pendingAction = pendingActions[ProcessTag.RSYNC],
                    modifier = Modifier.weight(1f)
                )
            }
        } else {
            ProcessStatusCard(
                title = stringResource(R.string.dashboard_file_server_title),
                status = rcloneStatus,
                subtitle = serverSubtitle,
                onStartClick = onStartRclone,
                onStopClick = onStopRclone,
                pendingAction = pendingActions[ProcessTag.RCLONE]
            )
        }

        if (rcloneConfig != null) {
            ServerSetupCard(
                config = rcloneConfig,
                isServerRunning = rcloneStatus.isRunning,
                onProtocolSelected = onProtocolSelected,
                onGenerateCredentials = onGenerateCredentials,
                onClearCredentials = onClearCredentials,
            )
        }

        if (connections.isNotEmpty()) {
            ConnectionCard(
                connections = connections,
                title = stringResource(R.string.connection_title),
            )
        }

        if (!useTwoColumns) {
            ProcessStatusCard(
                title = stringResource(R.string.dashboard_rsync_title),
                status = rsyncStatus,
                subtitle = rsyncSubtitle,
                onStartClick = onStartRsync,
                onStopClick = onStopRsync,
                pendingAction = pendingActions[ProcessTag.RSYNC]
            )
        }

        if (rsyncConfig != null) {
            RsyncSetupCard(
                config = rsyncConfig,
                fallbackRootPath = rcloneConfig?.rootPath.orEmpty(),
                isDaemonRunning = rsyncStatus.isRunning,
                onModuleNameChanged = onRsyncModuleNameChanged,
                onFolderChanged = onRsyncFolderChanged,
                onGenerateCredentials = onGenerateRsyncCredentials,
                onClearCredentials = onClearRsyncCredentials,
            )
        }

        if (rsyncConnections.isNotEmpty()) {
            ConnectionCard(
                connections = rsyncConnections,
                title = stringResource(R.string.connection_title_rsync),
            )
        }

        ProcessStatusCard(
            title = stringResource(R.string.dashboard_tuna_title),
            status = tunaStatus,
            subtitle = tunaSubtitle,
            onStartClick = onStartTuna,
            onStopClick = onStopTuna,
            isStartEnabled = isTunnelAvailable,
            pendingAction = pendingActions[ProcessTag.TUNA],
        )

        ConsoleLogCard(
            logs = logs,
            sourceFilter = sourceFilter,
            tagFilter = tagFilter,
            isAutoScrollEnabled = isAutoScrollEnabled,
            onSourceFilterSelected = onSourceFilterSelected,
            onTagFilterSelected = onTagFilterSelected,
            onToggleAutoScroll = onToggleAutoScroll,
            onClearLogs = onClearLogs,
            onCopyLogs = onCopyLogs,
            onOpenInspector = onOpenTerminalInspector,
            modifier = Modifier
                .fillMaxWidth()
                .height(CONSOLE_HEIGHT)
                .padding(bottom = bottomInset)
        )
    }
}

@Composable
private fun RestartRequiredBanner(onRestart: () -> Unit) {
    WarningBanner(
        title = stringResource(R.string.service_restart_required_title),
        body = stringResource(R.string.service_restart_required_body),
        action = {
            TextButton(onClick = onRestart) {
                Text(stringResource(R.string.service_restart_required_action))
            }
        },
    )
}

private val CONSOLE_HEIGHT = 360.dp

private fun dashboardPreviewLogs(): List<ProcessLogEntry> = listOf(
    ProcessLogEntry(
        id = 1L,
        timestamp = 1_756_288_800_000L,
        processTag = ProcessTag.RCLONE,
        source = LogSource.STDOUT,
        message = "[SYSTEM] Started process RCLONE (PID: 4321)"
    ),
    ProcessLogEntry(
        id = 2L,
        timestamp = 1_756_288_801_000L,
        processTag = ProcessTag.RCLONE,
        source = LogSource.STDOUT,
        message = "rclone serve sftp: serving local directory with a deliberately long line that must wrap instead of being clipped"
    ),
    ProcessLogEntry(
        id = 3L,
        timestamp = 1_756_288_802_000L,
        processTag = ProcessTag.TUNA,
        source = LogSource.STDERR,
        message = "[SYSTEM] Failed to start tunnel"
    )
)

@Preview(name = "Compact large font", showBackground = true, widthDp = 360, heightDp = 900, fontScale = 1.5f)
@Preview(name = "Expanded", showBackground = true, widthDp = 900, heightDp = 700)
@Composable
private fun DashboardScreenPreview() {
    MuxTheme(dynamicColor = false) {
        val previewRclone = RcloneConfig(
            rootPath = "/storage/emulated/0",
            protocol = ServerProtocol.WEBDAV,
        )
        val previewRsync = RsyncSettings()
        DashboardContent(
            rcloneStatus = ProcessStatus(tag = ProcessTag.RCLONE, isRunning = true, pid = 4321),
            rsyncStatus = ProcessStatus(tag = ProcessTag.RSYNC, isRunning = true, pid = 9876),
            tunaStatus = ProcessStatus(tag = ProcessTag.TUNA, isRunning = false, exitCode = 1),
            config = ServerSettings(rclone = previewRclone, rsync = previewRsync),
            connections = listOfNotNull(
                ClientConnectionHelper.forLocal(previewRclone, "192.168.1.42")
            ),
            rsyncConnections = listOfNotNull(
                ClientConnectionHelper.forLocal(previewRsync, "192.168.1.42")
            ),
            logs = dashboardPreviewLogs(),
            sourceFilter = LogSourceFilter.ALL,
            tagFilter = LogTagFilter.ALL,
            isAutoScrollEnabled = true,
            onStartRclone = {},
            onStartTuna = {},
            onStopRclone = {},
            onStopTuna = {},
            onSourceFilterSelected = {},
            onTagFilterSelected = {},
            onToggleAutoScroll = {},
            onClearLogs = {},
            onCopyLogs = {},
            onOpenTerminalInspector = {}
        )
    }
}

@Preview(name = "All files access denied", showBackground = true, widthDp = 420, heightDp = 900)
@Composable
private fun DashboardSharedStorageDeniedPreview() {
    MuxTheme(dynamicColor = false) {
        DashboardContent(
            rcloneStatus = ProcessStatus(tag = ProcessTag.RCLONE, isRunning = true, pid = 4321),
            tunaStatus = ProcessStatus(tag = ProcessTag.TUNA, isRunning = false, exitCode = 1),
            isSharedStorageDenied = true,
            servedRoot = "files/rclone-root",
            logs = dashboardPreviewLogs(),
            sourceFilter = LogSourceFilter.ALL,
            tagFilter = LogTagFilter.ALL,
            isAutoScrollEnabled = true,
            onStartRclone = {},
            onStartTuna = {},
            onStopRclone = {},
            onStopTuna = {},
            onSourceFilterSelected = {},
            onTagFilterSelected = {},
            onToggleAutoScroll = {},
            onClearLogs = {},
            onCopyLogs = {},
            onOpenTerminalInspector = {}
        )
    }
}

@Preview(name = "Local network denied", showBackground = true, widthDp = 420, heightDp = 900)
@Composable
private fun DashboardLocalNetworkDeniedPreview() {
    MuxTheme(dynamicColor = false) {
        DashboardContent(
            rcloneStatus = ProcessStatus(tag = ProcessTag.RCLONE, isRunning = true, pid = 4321),
            tunaStatus = ProcessStatus(tag = ProcessTag.TUNA, isRunning = false, exitCode = 1),
            isLocalNetworkDenied = true,
            logs = dashboardPreviewLogs(),
            sourceFilter = LogSourceFilter.ALL,
            tagFilter = LogTagFilter.ALL,
            isAutoScrollEnabled = true,
            onStartRclone = {},
            onStartTuna = {},
            onStopRclone = {},
            onStopTuna = {},
            onSourceFilterSelected = {},
            onTagFilterSelected = {},
            onToggleAutoScroll = {},
            onClearLogs = {},
            onCopyLogs = {},
            onOpenTerminalInspector = {}
        )
    }
}