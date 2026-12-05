package com.example.mux.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.mux.R
import com.example.mux.ui.theme.MuxTheme
import com.example.mux.ui.theme.muxColors
import com.example.mux.ui.theme.spacing

/**
 * Status strip showing whether a collector/listener is running plus the endpoint
 * payloads are forwarded to.
 *
 * Shared by the Notifications and Device State screens so both surfaces report
 * their health the same way. Callers supply their own labels to keep the copy
 * localized at the call site, and may pass trailing [actions] (e.g. refresh or
 * clear buttons). Each action keeps its own semantic node; the status dot and
 * label merge into a single read-only status node.
 */
@Composable
fun ListenerStatusHeader(
    isActive: Boolean,
    activeLabel: String,
    inactiveLabel: String,
    targetLabel: String,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val spacing = MaterialTheme.spacing
    val statusColor = if (isActive) MaterialTheme.muxColors.success else MaterialTheme.muxColors.warning

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerLow, MaterialTheme.shapes.small)
            .padding(spacing.itemGap),
        horizontalArrangement = Arrangement.spacedBy(spacing.iconGap),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(spacing.microGap)
        ) {
            // Decorative dot + visible label: one merged status node.
            Row(
                modifier = Modifier.clearAndSetSemantics {},
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.microGap)
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .background(statusColor, shape = CircleShape)
                )
                Text(
                    text = if (isActive) activeLabel else inactiveLabel,
                    style = MaterialTheme.typography.titleSmall,
                    color = statusColor
                )
            }
            Text(
                text = targetLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            content = actions
        )
    }
}

@Preview(name = "Compact large font", showBackground = true, widthDp = 360, fontScale = 1.5f)
@Preview(name = "Normal", showBackground = true, widthDp = 420)
@Composable
private fun ListenerStatusHeaderPreview() {
    MuxTheme(dynamicColor = false) {
        Column(
            modifier = Modifier.padding(MaterialTheme.spacing.screenMargin),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sectionGap)
        ) {
            ListenerStatusHeader(
                isActive = true,
                activeLabel = stringResource(R.string.listener_active),
                inactiveLabel = stringResource(R.string.listener_disconnected),
                targetLabel = stringResource(
                    R.string.forwarding_target,
                    "http://192.168.1.100:8080/api/pushes"
                ),
                actions = {
                    IconButton(onClick = {}) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.acc_fetch_active)
                        )
                    }
                }
            )
            ListenerStatusHeader(
                isActive = false,
                activeLabel = stringResource(R.string.device_state_listener_active),
                inactiveLabel = stringResource(R.string.device_state_listener_inactive),
                targetLabel = stringResource(R.string.device_state_forwarding_disabled)
            )
        }
    }
}