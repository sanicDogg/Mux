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
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.mux.process.model.LogSource
import com.example.mux.process.model.ProcessLogEntry
import com.example.mux.process.model.ProcessStatus
import com.example.mux.process.model.ProcessTag
import com.example.mux.process.tuna.TunaConfig
import com.example.mux.ui.components.ProcessStatusCard
import com.example.mux.ui.theme.MuxTheme

@Composable
fun DashboardScreen(
    viewModel: DashboardViewModel,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState? = null
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val logs by viewModel.filteredLogs.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(state.statusMessage) {
        state.statusMessage?.let { msg ->
            snackbarHostState?.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    // Creating stable lambdas for the content
    val onStartRclone = remember { { viewModel.startRclone() } }
    val onStopRclone = remember { { viewModel.stopRclone() } }
    val onStartTuna = remember { { viewModel.startTuna(TunaConfig()) } }
    val onStopTuna = remember { { viewModel.stopTuna() } }

    val onSourceFilterSelected = remember { { filter: LogSourceFilter -> viewModel.setSourceFilter(filter) } }
    val onTagFilterSelected = remember { { filter: LogTagFilter -> viewModel.setTagFilter(filter) } }
    val onToggleAutoScroll = remember { { viewModel.toggleAutoScroll() } }
    val onClearLogs = remember { { viewModel.clearLogs() } }
    val onCopyLogs = remember { {
        val text = viewModel.getFormattedLogsText()
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Mux Process Logs", text))
        Toast.makeText(context, "Logs copied to clipboard", Toast.LENGTH_SHORT).show()
    } }

    DashboardContent(
        rcloneStatus = state.rcloneStatus,
        tunaStatus = state.tunaStatus,
        logs = logs,
        sourceFilter = state.sourceFilter,
        tagFilter = state.tagFilter,
        isAutoScrollEnabled = state.isAutoScrollEnabled,
        onStartRclone = onStartRclone,
        onStopRclone = onStopRclone,
        onStartTuna = onStartTuna,
        onStopTuna = onStopTuna,
        onSourceFilterSelected = onSourceFilterSelected,
        onTagFilterSelected = onTagFilterSelected,
        onToggleAutoScroll = onToggleAutoScroll,
        onClearLogs = onClearLogs,
        onCopyLogs = onCopyLogs,
        modifier = modifier
    )
}

@Composable
fun DashboardContent(
    rcloneStatus: ProcessStatus,
    tunaStatus: ProcessStatus,
    logs: List<ProcessLogEntry>,
    sourceFilter: LogSourceFilter,
    tagFilter: LogTagFilter,
    isAutoScrollEnabled: Boolean,
    onStartRclone: () -> Unit,
    onStopRclone: () -> Unit,
    onStartTuna: () -> Unit,
    onStopTuna: () -> Unit,
    onSourceFilterSelected: (LogSourceFilter) -> Unit,
    onTagFilterSelected: (LogTagFilter) -> Unit,
    onToggleAutoScroll: () -> Unit,
    onClearLogs: () -> Unit,
    onCopyLogs: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Process Status Cards
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            ProcessStatusCard(
                title = "SFTP Server",
                status = rcloneStatus,
                subtitle = "rclone serve sftp • Port 2022",
                onStartClick = onStartRclone,
                onStopClick = onStopRclone,
                modifier = Modifier.weight(1f)
            )

            ProcessStatusCard(
                title = "Tuna Tunnel",
                status = tunaStatus,
                subtitle = "HTTP Tunnel • 127.0.0.1:8080",
                onStartClick = onStartTuna,
                onStopClick = onStopTuna,
                modifier = Modifier.weight(1f)
            )
        }

        // Live Terminal Console Section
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
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        )
    }
}

@Preview(showBackground = true, widthDp = 800, heightDp = 600)
@Composable
fun DashboardScreenPreview() {
    MuxTheme {
        DashboardContent(
            rcloneStatus = ProcessStatus(tag = ProcessTag.RCLONE, isRunning = true, pid = 4321),
            tunaStatus = ProcessStatus(tag = ProcessTag.TUNA, isRunning = false),
            logs = listOf(
                ProcessLogEntry(processTag = ProcessTag.RCLONE, source = LogSource.STDOUT, message = "[SYSTEM] Started process RCLONE (PID: 4321)"),
                ProcessLogEntry(processTag = ProcessTag.RCLONE, source = LogSource.STDOUT, message = "2026/08/27 10:00:00 INFO  : rclone serve sftp: serving local directory"),
                ProcessLogEntry(processTag = ProcessTag.TUNA, source = LogSource.STDERR, message = "[SYSTEM] Failed to start tunnel")
            ),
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
            onCopyLogs = {}
        )
    }
}
