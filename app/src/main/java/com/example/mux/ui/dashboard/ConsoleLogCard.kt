package com.example.mux.ui.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.VerticalAlignBottom
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.mux.R
import com.example.mux.process.model.LogSource
import com.example.mux.process.model.ProcessLogEntry
import com.example.mux.process.model.ProcessTag
import com.example.mux.ui.components.FilterChipGroup
import com.example.mux.ui.theme.MuxTheme
import com.example.mux.ui.theme.muxColors
import com.example.mux.ui.theme.spacing
import kotlinx.coroutines.flow.distinctUntilChanged

private const val LOG_ITEM_CONTENT_TYPE = "process-log-entry"

@Composable
fun ConsoleLogCard(
    logs: List<ProcessLogEntry>,
    sourceFilter: LogSourceFilter,
    tagFilter: LogTagFilter,
    isAutoScrollEnabled: Boolean,
    onSourceFilterSelected: (LogSourceFilter) -> Unit,
    onTagFilterSelected: (LogTagFilter) -> Unit,
    onToggleAutoScroll: () -> Unit,
    onClearLogs: () -> Unit,
    onCopyLogs: () -> Unit,
    onOpenInspector: () -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val spacing = MaterialTheme.spacing

    Card(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(spacing.itemGap),
            verticalArrangement = Arrangement.spacedBy(spacing.compactPadding)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.console_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                ConsoleActions(
                    isAutoScrollEnabled = isAutoScrollEnabled,
                    onToggleAutoScroll = onToggleAutoScroll,
                    onCopyLogs = onCopyLogs,
                    onClearLogs = onClearLogs,
                    onOpenInspector = onOpenInspector
                )
            }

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
}

/**
 * Shared console action row used by the dashboard card and the full-height
 * Terminal Inspector so both surfaces expose identical controls.
 */
@Composable
fun ConsoleActions(
    isAutoScrollEnabled: Boolean,
    onToggleAutoScroll: () -> Unit,
    onCopyLogs: () -> Unit,
    onClearLogs: () -> Unit,
    onOpenInspector: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val autoScrollLabel = stringResource(R.string.acc_autoscroll)
    val enabledState = stringResource(R.string.state_enabled)
    val disabledState = stringResource(R.string.state_disabled)
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        IconToggleButton(
            checked = isAutoScrollEnabled,
            onCheckedChange = { onToggleAutoScroll() },
            modifier = Modifier.semantics {
                contentDescription = autoScrollLabel
                stateDescription = if (isAutoScrollEnabled) enabledState else disabledState
            }
        ) {
            Icon(
                imageVector = Icons.Rounded.VerticalAlignBottom,
                contentDescription = null,
                tint = if (isAutoScrollEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.muxColors.stopped
            )
        }
        IconButton(onClick = onCopyLogs) {
            Icon(Icons.Rounded.ContentCopy, contentDescription = stringResource(R.string.acc_copy_logs))
        }
        IconButton(onClick = onClearLogs) {
            Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.acc_clear_console_logs))
        }
        if (onOpenInspector != null) {
            IconButton(onClick = onOpenInspector) {
                Icon(Icons.Rounded.OpenInFull, contentDescription = stringResource(R.string.acc_open_terminal_inspector))
            }
        }
    }
}

/**
 * Shared source/tag filter controls. Compact enough to sit above a weighted
 * terminal without introducing any extra scrolling container.
 */
@Composable
fun ConsoleFilterControls(
    sourceFilter: LogSourceFilter,
    tagFilter: LogTagFilter,
    onSourceFilterSelected: (LogSourceFilter) -> Unit,
    onTagFilterSelected: (LogTagFilter) -> Unit,
    modifier: Modifier = Modifier
) {
    val allLabel = stringResource(R.string.filter_all)
    val stdoutLabel = stringResource(R.string.filter_stdout)
    val stderrLabel = stringResource(R.string.filter_stderr)
    val rcloneLabel = stringResource(R.string.tag_rclone)
    val rsyncLabel = stringResource(R.string.tag_rsync)
    val tunaLabel = stringResource(R.string.tag_tuna)
    Column(modifier = modifier.fillMaxWidth()) {
        FilterRow(label = stringResource(R.string.console_source_label)) {
            FilterChipGroup(
                options = LogSourceFilter.entries,
                selectedOption = sourceFilter,
                onOptionSelected = onSourceFilterSelected,
                labelProvider = {
                    when (it) {
                        LogSourceFilter.ALL -> allLabel
                        LogSourceFilter.STDOUT -> stdoutLabel
                        LogSourceFilter.STDERR -> stderrLabel
                    }
                }
            )
        }
        FilterRow(label = stringResource(R.string.console_tag_label)) {
            FilterChipGroup(
                options = LogTagFilter.entries,
                selectedOption = tagFilter,
                onOptionSelected = onTagFilterSelected,
                labelProvider = {
                    when (it) {
                        LogTagFilter.ALL -> allLabel
                        LogTagFilter.RCLONE -> rcloneLabel
                        LogTagFilter.RSYNC -> rsyncLabel
                        LogTagFilter.TUNA -> tunaLabel
                    }
                }
            )
        }
    }
}

@Composable
private fun FilterRow(label: String, content: @Composable () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.compactPadding),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, style = MaterialTheme.typography.labelMedium)
        Box(modifier = Modifier.weight(1f)) { content() }
    }
}

@Composable
fun TerminalLogViewArea(
    logs: List<ProcessLogEntry>,
    listState: LazyListState,
    isAutoScrollEnabled: Boolean,
    modifier: Modifier = Modifier
) {
    // Observe the actual last identity, not just list size. Replacing a log without
    // changing the count still follows the tail; scrolling happens immediately.
    LaunchedEffect(listState, isAutoScrollEnabled) {
        if (!isAutoScrollEnabled) return@LaunchedEffect
        snapshotFlow { logs.lastOrNull()?.id }
            .distinctUntilChanged()
            .collect { id ->
                if (id != null) listState.scrollToItem(logs.lastIndex)
            }
    }

    Surface(
        modifier = modifier,
        color = MaterialTheme.muxColors.terminalBackground,
        shape = MaterialTheme.shapes.small
    ) {
        if (logs.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(MaterialTheme.spacing.contentPadding),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.console_empty),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.muxColors.terminalMuted
                )
            }
        } else {
            val terminalTextStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
            val colors = MaterialTheme.muxColors
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(MaterialTheme.spacing.compactPadding),
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.microGap)
            ) {
                items(
                    items = logs,
                    key = { it.id },
                    contentType = { LOG_ITEM_CONTENT_TYPE }
                ) { entry ->
                    LogItemRow(entry = entry, textStyle = terminalTextStyle, colors = colors)
                }
            }
        }
    }
}

@Composable
fun LogItemRow(
    entry: ProcessLogEntry,
    textStyle: TextStyle,
    colors: com.example.mux.ui.theme.MuxSemanticColors
) {
    val textColor = logTextColor(entry, colors)
    Text(
        text = "[${entry.formattedTimestamp}][${entry.processTag}][${entry.source}] ${entry.message}",
        modifier = Modifier.fillMaxWidth(),
        color = textColor,
        style = textStyle
    )
}

private fun logTextColor(entry: ProcessLogEntry, colors: com.example.mux.ui.theme.MuxSemanticColors): Color = when {
    entry.message.startsWith("[SYSTEM]") -> colors.terminalSystem
    entry.source == LogSource.STDERR -> colors.terminalError
    entry.processTag == ProcessTag.RCLONE -> colors.terminalRclone
    entry.processTag == ProcessTag.RSYNC -> colors.terminalRclone
    entry.processTag == ProcessTag.TUNA -> colors.terminalTuna
    else -> colors.terminalText
}

@Preview(name = "Compact large font", showBackground = true, widthDp = 360, heightDp = 520, fontScale = 1.5f)
@Preview(name = "Expanded", showBackground = true, widthDp = 840, heightDp = 520)
@Composable
private fun ConsoleLogCardPreview() {
    MuxTheme(dynamicColor = false) {
        ConsoleLogCard(
            logs = listOf(
                ProcessLogEntry(1L, 1_756_288_800_000L, ProcessTag.RCLONE, LogSource.STDOUT, "[SYSTEM] Started process RCLONE"),
                ProcessLogEntry(2L, 1_756_288_801_000L, ProcessTag.TUNA, LogSource.STDERR, "A long diagnostic message that wraps cleanly at narrow widths and large font scales")
            ),
            sourceFilter = LogSourceFilter.ALL,
            tagFilter = LogTagFilter.ALL,
            isAutoScrollEnabled = true,
            onSourceFilterSelected = {},
            onTagFilterSelected = {},
            onToggleAutoScroll = {},
            onClearLogs = {},
            onCopyLogs = {},
            onOpenInspector = {},
            modifier = Modifier.padding(MaterialTheme.spacing.screenMargin)
        )
    }
}

@Preview(name = "Empty compact large font", showBackground = true, widthDp = 360, heightDp = 420, fontScale = 1.5f)
@Composable
private fun EmptyConsoleLogCardPreview() {
    MuxTheme(dynamicColor = false) {
        ConsoleLogCard(
            logs = emptyList(),
            sourceFilter = LogSourceFilter.ALL,
            tagFilter = LogTagFilter.ALL,
            isAutoScrollEnabled = true,
            onSourceFilterSelected = {},
            onTagFilterSelected = {},
            onToggleAutoScroll = {},
            onClearLogs = {},
            onCopyLogs = {},
            onOpenInspector = {},
            modifier = Modifier.padding(MaterialTheme.spacing.screenMargin)
        )
    }
}