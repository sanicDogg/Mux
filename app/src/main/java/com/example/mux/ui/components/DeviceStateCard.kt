package com.example.mux.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.mux.R
import com.example.mux.data.model.DeviceStatePayload
import com.example.mux.ui.theme.MuxTheme
import com.example.mux.ui.theme.spacing

/**
 * A compact readout of the latest [DeviceStatePayload] plus a manual
 * "Send now" trigger. Used on the Device State screen.
 */
@Composable
fun DeviceStateCard(
    deviceState: DeviceStatePayload?,
    isSending: Boolean,
    onSendNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    val spacing = MaterialTheme.spacing
    val sendActionLabel = stringResource(R.string.acc_send_device_state_now)
    val sendingLabel = stringResource(R.string.device_state_sending)

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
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
                Text(
                    text = stringResource(R.string.device_state_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                // Single action node: localized action name replaces the visible
                // label for accessibility; the spinner/icon stay decorative.
                Button(
                    onClick = onSendNow,
                    enabled = !isSending,
                    modifier = Modifier.semantics { contentDescription = sendActionLabel }
                ) {
                    if (isSending) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(imageVector = Icons.Rounded.Refresh, contentDescription = null)
                    }
                    Spacer(modifier = Modifier.width(spacing.microGap))
                    Text(
                        text = if (isSending) sendingLabel
                        else stringResource(R.string.device_state_send_now)
                    )
                }
            }

            if (deviceState == null) {
                Text(
                    text = stringResource(R.string.device_state_unknown),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                return@Column
            }

            val yes = stringResource(R.string.device_state_on)
            val no = stringResource(R.string.device_state_off)

            Column(verticalArrangement = Arrangement.spacedBy(spacing.microGap)) {
                InfoLine(stringResource(R.string.device_state_battery, deviceState.batteryLevel))
                InfoLine(stringResource(R.string.device_state_signal, deviceState.signalStrength))
                InfoLine(stringResource(R.string.device_state_airplane, if (deviceState.isAirplaneModeOn) yes else no))
                InfoLine(stringResource(R.string.device_state_wifi, if (deviceState.isWifiConnected) deviceState.wifiName ?: yes else no))
                val cellularLabel = deviceState.cellularOperators
                    .takeIf { it.isNotEmpty() }
                    ?.joinToString(", ")
                    ?: deviceState.cellularOperator
                InfoLine(stringResource(R.string.device_state_cellular, if (deviceState.isCellularConnected) cellularLabel ?: yes else no))
                val bluetoothLabel = when {
                    deviceState.bluetoothName.isNotBlank() -> deviceState.bluetoothName
                    deviceState.isBluetoothOn -> yes
                    else -> no
                }
                InfoLine(stringResource(R.string.device_state_bluetooth, bluetoothLabel))
                InfoLine(stringResource(R.string.device_state_vpn, if (deviceState.isVpnActive) yes else no))
                InfoLine(stringResource(R.string.device_state_headphones, if (deviceState.isHeadphonesConnected) yes else no))
                InfoLine(stringResource(R.string.device_state_media, if (deviceState.isMediaPlaying) yes else no))
                InfoLine(stringResource(R.string.device_state_volume, deviceState.volumePercent))
            }
        }
    }
}

@Composable
private fun InfoLine(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Preview(name = "Compact large font", showBackground = true, widthDp = 360, fontScale = 1.5f)
@Preview(name = "Normal", showBackground = true, widthDp = 420)
@Composable
private fun DeviceStateCardPreview() {
    MuxTheme(dynamicColor = false) {
        Column(
            modifier = Modifier.padding(MaterialTheme.spacing.screenMargin),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sectionGap)
        ) {
            DeviceStateCard(
                deviceState = DeviceStatePayload(
                    batteryLevel = 87,
                    isWifiConnected = true,
                    wifiName = "HomeNet-5G",
                    isCellularConnected = true,
                    signalStrength = DeviceStatePayload.SIGNAL_HIGH,
                    cellularOperator = "Carrier",
                    isBluetoothOn = true,
                    bluetoothName = "Pixel Buds Pro",
                    volumePercent = 60,
                    timestamp = 0L,
                    timestampIso = "2026-02-11T09:41:00Z"
                ),
                isSending = false,
                onSendNow = {}
            )
            DeviceStateCard(deviceState = null, isSending = true, onSendNow = {})
        }
    }
}