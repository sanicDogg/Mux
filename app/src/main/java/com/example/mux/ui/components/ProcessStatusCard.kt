package com.example.mux.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.mux.R
import com.example.mux.process.model.ProcessAction
import com.example.mux.process.model.ProcessStatus
import com.example.mux.process.model.ProcessTag
import com.example.mux.ui.theme.MuxTheme
import com.example.mux.ui.theme.muxColors
import com.example.mux.ui.theme.spacing

private enum class ProcessPhase {
    RUNNING,
    STARTING,
    STOPPING,
    ERROR,
    STOPPED,
}

@Composable
fun ProcessStatusCard(
    title: String,
    status: ProcessStatus,
    onStartClick: () -> Unit,
    onStopClick: () -> Unit,
    subtitle: String? = null,
    pendingAction: ProcessAction? = null,
    isStartEnabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    val muxColors = MaterialTheme.muxColors
    val phase = when {
        pendingAction == ProcessAction.STOP -> ProcessPhase.STOPPING
        status.isRunning -> ProcessPhase.RUNNING
        pendingAction == ProcessAction.START -> ProcessPhase.STARTING
        status.isFailed -> ProcessPhase.ERROR
        else -> ProcessPhase.STOPPED
    }

    val badgeColor = when (phase) {
        ProcessPhase.RUNNING -> muxColors.success
        ProcessPhase.STARTING, ProcessPhase.STOPPING -> MaterialTheme.colorScheme.primary
        ProcessPhase.ERROR -> MaterialTheme.colorScheme.error
        ProcessPhase.STOPPED -> muxColors.stopped
    }

    val statusText = when (phase) {
        ProcessPhase.RUNNING -> stringResource(R.string.process_status_running)
        ProcessPhase.STARTING -> stringResource(R.string.process_status_starting)
        ProcessPhase.STOPPING -> stringResource(R.string.process_status_stopping)
        ProcessPhase.ERROR -> stringResource(
            R.string.process_status_error,
            status.exitCode ?: ProcessStatus.EXIT_UNKNOWN,
        )
        ProcessPhase.STOPPED -> stringResource(R.string.process_status_stopped)
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.contentPadding),
            verticalArrangement = Arrangement.spacedBy(spacing.itemGap)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.iconGap),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.microGap)
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .background(badgeColor, shape = CircleShape)
                            .clearAndSetSemantics {}
                    )
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelMedium,
                        color = badgeColor
                    )
                }
            }

            Text(
                text = status.pid?.let { stringResource(R.string.process_pid_format, it) }
                    ?: stringResource(R.string.process_pid_unknown),
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                ProcessActionButton(
                    phase = phase,
                    isStartEnabled = isStartEnabled,
                    onStartClick = onStartClick,
                    onStopClick = onStopClick,
                )
            }
        }
    }
}

@Composable
private fun ProcessActionButton(
    phase: ProcessPhase,
    isStartEnabled: Boolean,
    onStartClick: () -> Unit,
    onStopClick: () -> Unit,
) {
    val spacing = MaterialTheme.spacing
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) PRESSED_SCALE else 1f,
        animationSpec = spring(stiffness = PRESS_SPRING_STIFFNESS),
        label = "processActionPress",
    )

    val isBusy = phase == ProcessPhase.STARTING || phase == ProcessPhase.STOPPING
    val isEnabled = when (phase) {
        ProcessPhase.RUNNING -> true
        ProcessPhase.STOPPED, ProcessPhase.ERROR -> isStartEnabled
        ProcessPhase.STARTING, ProcessPhase.STOPPING -> false
    }

    val colors = when {
        isBusy -> ButtonDefaults.buttonColors(
            disabledContainerColor = MaterialTheme.colorScheme.secondaryContainer,
            disabledContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        )
        phase == ProcessPhase.RUNNING -> ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.error,
            contentColor = MaterialTheme.colorScheme.onError,
        )
        else -> ButtonDefaults.buttonColors()
    }

    Button(
        onClick = { if (phase == ProcessPhase.RUNNING) onStopClick() else onStartClick() },
        enabled = isEnabled,
        modifier = Modifier.scale(scale),
        interactionSource = interactionSource,
        colors = colors,
    ) {
        when (phase) {
            ProcessPhase.STARTING -> BusyContent(stringResource(R.string.action_starting_process))
            ProcessPhase.STOPPING -> BusyContent(stringResource(R.string.action_stopping_process))

            ProcessPhase.RUNNING -> {
                Icon(imageVector = Icons.Rounded.Stop, contentDescription = null)
                Spacer(modifier = Modifier.width(spacing.iconGap))
                Text(stringResource(R.string.action_stop_process))
            }

            ProcessPhase.ERROR, ProcessPhase.STOPPED -> {
                Icon(imageVector = Icons.Rounded.PlayArrow, contentDescription = null)
                Spacer(modifier = Modifier.width(spacing.iconGap))
                Text(stringResource(R.string.action_start_process))
            }
        }
    }
}

/** Spinner plus label for a request that has been accepted but not yet settled. */
@Composable
private fun BusyContent(label: String) {
    val contentColor: Color = LocalContentColor.current

    CircularProgressIndicator(
        modifier = Modifier.size(BUTTON_PROGRESS_SIZE),
        strokeWidth = BUTTON_PROGRESS_STROKE,
        color = contentColor,
    )
    Spacer(modifier = Modifier.width(MaterialTheme.spacing.iconGap))
    Text(label)
}

private val BUTTON_PROGRESS_SIZE = 18.dp
private val BUTTON_PROGRESS_STROKE = 2.dp
private const val PRESSED_SCALE = 0.96f
private const val PRESS_SPRING_STIFFNESS = 1_000f

@Preview(name = "Compact large font", showBackground = true, widthDp = 360, fontScale = 1.5f)
@Preview(name = "Normal", showBackground = true, widthDp = 420)
@Composable
private fun ProcessStatusCardPreview() {
    MuxTheme(dynamicColor = false) {
        Column(
            modifier = Modifier.padding(MaterialTheme.spacing.screenMargin),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sectionGap)
        ) {
            ProcessStatusCard(
                title = stringResource(R.string.dashboard_file_server_title),
                status = ProcessStatus(tag = ProcessTag.RCLONE, isRunning = true, pid = 12345),
                subtitle = stringResource(R.string.dashboard_file_server_subtitle_running, "webdav", 8080),
                onStartClick = {},
                onStopClick = {}
            )
            ProcessStatusCard(
                title = stringResource(R.string.dashboard_file_server_title),
                status = ProcessStatus(tag = ProcessTag.RCLONE, isRunning = false),
                subtitle = stringResource(R.string.dashboard_file_server_subtitle_stopped),
                onStartClick = {},
                onStopClick = {},
                pendingAction = ProcessAction.START,
            )
            ProcessStatusCard(
                title = stringResource(R.string.dashboard_tuna_title),
                status = ProcessStatus(tag = ProcessTag.TUNA, isRunning = false, exitCode = 1),
                subtitle = stringResource(R.string.dashboard_tuna_subtitle_running, "http", 8080),
                onStartClick = {},
                onStopClick = {}
            )
        }
    }
}
