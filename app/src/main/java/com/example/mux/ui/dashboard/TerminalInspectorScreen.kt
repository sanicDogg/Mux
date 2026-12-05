package com.example.mux.ui.dashboard

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.mux.R
import com.example.mux.process.model.LogSource
import com.example.mux.process.model.ProcessLogEntry
import com.example.mux.process.model.ProcessTag
import com.example.mux.ui.theme.MuxTheme
import com.example.mux.ui.theme.spacing

/**
 * Full-height detail destination for the live terminal. Shares the hoisted
 * [DashboardViewModel] with the dashboard so filters, autoscroll and log state
 * survive navigating here and back. The top app bar (title + back) is owned by
 * MainScreen; this screen only renders a compact control toolbar above a
 * weighted terminal. No outer vertical scroll: LazyColumn owns log scrolling.
 */
@Composable
fun TerminalInspectorScreen(
    viewModel: DashboardViewModel,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState? = null
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val logs by viewModel.filteredLogs.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val clipboardLabel = stringResource(R.string.console_clipboard_label)
    val copiedMessage = stringResource(R.string.console_logs_copied)

    LaunchedEffect(state.statusMessage) {
        state.statusMessage?.let { msg ->
            snackbarHostState?.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    TerminalInspectorContent(
        logs = logs,
        sourceFilter = state.sourceFilter,
        tagFilter = state.tagFilter,
        isAutoScrollEnabled = state.isAutoScrollEnabled,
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
        modifier = modifier
    )
}

@Composable
fun TerminalInspectorContent(
    logs: List<ProcessLogEntry>,
    sourceFilter: LogSourceFilter,
    tagFilter: LogTagFilter,
    isAutoScrollEnabled: Boolean,
    onSourceFilterSelected: (LogSourceFilter) -> Unit,
    onTagFilterSelected: (LogTagFilter) -> Unit,
    onToggleAutoScroll: () -> Unit,
    onClearLogs: () -> Unit,
    onCopyLogs: () -> Unit,
    modifier: Modifier = Modifier
) {
    val spacing = MaterialTheme.spacing
    val listState = rememberLazyListState()
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(spacing.screenMargin),
        verticalArrangement = Arrangement.spacedBy(spacing.compactPadding)
    ) {
        ConsoleActions(
            isAutoScrollEnabled = isAutoScrollEnabled,
            onToggleAutoScroll = onToggleAutoScroll,
            onCopyLogs = onCopyLogs,
            onClearLogs = onClearLogs,
            modifier = Modifier.fillMaxWidth()
        )
        ConsoleFilterControls(
            sourceFilter = sourceFilter,
            tagFilter = tagFilter,
            onSourceFilterSelected = onSourceFilterSelected,
            onTagFilterSelected = onTagFilterSelected
        )
        TerminalLogViewArea(
            logs = logs,
            listState = listState,
            isAutoScrollEnabled = isAutoScrollEnabled,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        )
    }
}

private fun inspectorPreviewLogs(): List<ProcessLogEntry> = listOf(
    ProcessLogEntry(1L, 1_756_288_800_000L, ProcessTag.RCLONE, LogSource.STDOUT, "[SYSTEM] Started process RCLONE (PID: 4321)"),
    ProcessLogEntry(2L, 1_756_288_801_000L, ProcessTag.RCLONE, LogSource.STDOUT, "rclone serve sftp: serving local directory with a deliberately long line that must wrap instead of being clipped"),
    ProcessLogEntry(3L, 1_756_288_802_000L, ProcessTag.TUNA, LogSource.STDERR, "[SYSTEM] Failed to start tunnel")
)

@Preview(name = "Compact large font", showBackground = true, widthDp = 360, heightDp = 900, fontScale = 1.5f)
@Preview(name = "Expanded", showBackground = true, widthDp = 900, heightDp = 700)
@Composable
private fun TerminalInspectorContentPreview() {
    MuxTheme(dynamicColor = false) {
        TerminalInspectorContent(
            logs = inspectorPreviewLogs(),
            sourceFilter = LogSourceFilter.ALL,
            tagFilter = LogTagFilter.ALL,
            isAutoScrollEnabled = true,
            onSourceFilterSelected = {},
            onTagFilterSelected = {},
            onToggleAutoScroll = {},
            onClearLogs = {},
            onCopyLogs = {}
        )
    }
}

@Preview(name = "Empty compact large font", showBackground = true, widthDp = 360, heightDp = 700, fontScale = 1.5f)
@Composable
private fun EmptyTerminalInspectorContentPreview() {
    MuxTheme(dynamicColor = false) {
        TerminalInspectorContent(
            logs = emptyList(),
            sourceFilter = LogSourceFilter.STDERR,
            tagFilter = LogTagFilter.TUNA,
            isAutoScrollEnabled = false,
            onSourceFilterSelected = {},
            onTagFilterSelected = {},
            onToggleAutoScroll = {},
            onClearLogs = {},
            onCopyLogs = {}
        )
    }
}