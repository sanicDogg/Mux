package com.example.mux.ui.components

import androidx.compose.foundation.background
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.mux.R
import com.example.mux.process.model.ProcessStatus
import com.example.mux.process.model.ProcessTag
import com.example.mux.ui.theme.MuxTheme
import com.example.mux.ui.theme.muxColors
import com.example.mux.ui.theme.spacing

@Composable
fun ProcessStatusCard(
    title: String,
    status: ProcessStatus,
    subtitle: String? = null,
    onStartClick: () -> Unit,
    onStopClick: () -> Unit,
    isStartEnabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    val muxColors = MaterialTheme.muxColors
    val isRunning = status.isRunning
    val exitCode = status.exitCode
    val isError = !isRunning && exitCode != null && exitCode != 0 && exitCode != -1

    val badgeColor = when {
        isRunning -> muxColors.success
        isError -> MaterialTheme.colorScheme.error
        else -> muxColors.stopped
    }

    val statusText = when {
        isRunning -> stringResource(R.string.process_status_running)
        isError -> stringResource(R.string.process_status_error, exitCode)
        else -> stringResource(R.string.process_status_stopped)
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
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

                // Decorative dot + visible label: expose one merged status node.
                Row(
                    modifier = Modifier.clearAndSetSemantics {},
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.microGap)
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .background(badgeColor, shape = CircleShape)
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
                if (isRunning) {
                    Button(
                        onClick = onStopClick,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        )
                    ) {
                        Icon(imageVector = Icons.Rounded.Stop, contentDescription = null)
                        Spacer(modifier = Modifier.width(spacing.iconGap))
                        Text(stringResource(R.string.action_stop_process))
                    }
                } else {
                    Button(onClick = onStartClick, enabled = isStartEnabled) {
                        Icon(imageVector = Icons.Rounded.PlayArrow, contentDescription = null)
                        Spacer(modifier = Modifier.width(spacing.iconGap))
                        Text(stringResource(R.string.action_start_process))
                    }
                }
            }
        }
    }
}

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
                title = stringResource(R.string.dashboard_tuna_title),
                status = ProcessStatus(tag = ProcessTag.TUNA, isRunning = false, exitCode = 1),
                subtitle = stringResource(R.string.dashboard_tuna_subtitle_running, "http", 8080),
                onStartClick = {},
                onStopClick = {}
            )
        }
    }
}