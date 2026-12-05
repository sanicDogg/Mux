package com.example.mux.ui.devicestate

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.mux.R
import com.example.mux.data.model.DeviceStatePayload
import com.example.mux.ui.components.ListenerStatusHeader
import com.example.mux.ui.components.RawJsonPayload
import com.example.mux.ui.theme.MuxTheme
import com.example.mux.ui.theme.spacing

@Composable
fun DeviceStateScreen(
    viewModel: DeviceStateViewModel,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState? = null,
    bottomInset: Dp = 0.dp,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val nonePlaceholder = stringResource(R.string.none_placeholder)
    val message = when (val status = state.sendStatus) {
        DeviceStateSendStatus.Idle -> null
        DeviceStateSendStatus.Success -> stringResource(R.string.device_state_sent)
        is DeviceStateSendStatus.Failure -> stringResource(R.string.device_state_send_failed, status.message ?: nonePlaceholder)
    }

    LaunchedEffect(message) {
        if (message != null) {
            snackbarHostState?.showSnackbar(message)
            viewModel.clearStatus()
        }
    }

    DeviceStateContent(
        state = state,
        onResend = { viewModel.resend() },
        modifier = modifier,
        bottomInset = bottomInset,
    )
}

@Composable
fun DeviceStateContent(
    state: DeviceStateUiState,
    onResend: () -> Unit,
    modifier: Modifier = Modifier,
    bottomInset: Dp = 0.dp
) {
    val spacing = MaterialTheme.spacing
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(spacing.screenMargin)
            .padding(bottom = bottomInset),
        verticalArrangement = Arrangement.spacedBy(spacing.sectionGap)
    ) {
        ListenerStatusHeader(
            isActive = state.header.isForwardingEnabled,
            activeLabel = stringResource(R.string.device_state_listener_active),
            inactiveLabel = stringResource(R.string.device_state_listener_inactive),
            targetLabel = if (state.header.deviceStateEndpointUrl.isBlank()) {
                stringResource(R.string.endpoint_not_configured)
            } else {
                stringResource(R.string.forwarding_target, state.header.deviceStateEndpointUrl)
            }
        )

        val resendLabel = stringResource(if (state.isSending) R.string.device_state_sending else R.string.device_state_resend)
        Button(
            onClick = onResend,
            enabled = !state.isSending && state.deviceState != null,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = resendLabel }
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (state.isSending) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(Icons.Rounded.Refresh, contentDescription = null)
                }
                Spacer(modifier = Modifier.width(spacing.iconGap))
                Text(
                    text = stringResource(if (state.isSending) R.string.device_state_sending else R.string.device_state_resend),
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }

        val payload = state.deviceState
        if (payload == null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLow, MaterialTheme.shapes.medium)
                    .padding(spacing.contentPadding),
                verticalArrangement = Arrangement.spacedBy(spacing.compactPadding)
            ) {
                Text(
                    text = stringResource(R.string.device_state_unavailable_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.device_state_unavailable_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            RawJsonPayload(json = state.deviceStateJson ?: payload.toString())
        }
    }
}

@Preview(name = "Unavailable compact large font", showBackground = true, widthDp = 360, heightDp = 700, fontScale = 1.5f)
@Preview(name = "Populated expanded", showBackground = true, widthDp = 900, heightDp = 700)
@Composable
private fun DeviceStateScreenPreview() {
    MuxTheme(dynamicColor = false) {
        DeviceStateContent(
            state = DeviceStateUiState(
                deviceState = DeviceStatePayload(
                    batteryLevel = 87,
                    isWifiConnected = true,
                    wifiName = "HomeNet-5G",
                    timestamp = 1_756_288_800_000L,
                    timestampIso = "2026-08-27T10:00:00Z"
                ),
                deviceStateJson = """{"batteryLevel":87,"isWifiConnected":true,"wifiName":"HomeNet-5G"}""",
                header = DeviceStateHeader(true, "http://192.168.1.100:8080/api/device-state")
            ),
            onResend = {}
        )
    }
}

@Preview(name = "Unavailable expanded", showBackground = true, widthDp = 900, heightDp = 600)
@Composable
private fun DeviceStateUnavailablePreview() {
    MuxTheme(dynamicColor = false) {
        DeviceStateContent(state = DeviceStateUiState(), onResend = {})
    }
}