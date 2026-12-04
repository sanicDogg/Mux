package com.example.mux.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.tooling.preview.Preview
import com.example.mux.R
import com.example.mux.ui.theme.MuxTheme
import com.example.mux.ui.theme.muxColors
import com.example.mux.ui.theme.spacing

/**
 * Dark, monospace readout of a raw JSON payload.
 *
 * Extracted so the Device State and Notification screens render wire payloads
 * identically instead of duplicating the styling. The console surface is
 * intentionally always dark via the semantic terminal tokens.
 */
@Composable
fun RawJsonPayload(
    json: String,
    modifier: Modifier = Modifier
) {
    val spacing = MaterialTheme.spacing
    val muxColors = MaterialTheme.muxColors

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(muxColors.terminalBackground, MaterialTheme.shapes.small)
            .padding(spacing.itemGap)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.compactPadding)) {
            Text(
                text = stringResource(R.string.raw_json_payload),
                style = MaterialTheme.typography.labelSmall,
                color = muxColors.terminalSystem
            )
            Text(
                text = json.ifBlank { stringResource(R.string.none_placeholder) },
                style = MaterialTheme.typography.bodySmall,
                color = muxColors.terminalRclone,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}

@Preview(name = "Compact large font", showBackground = true, widthDp = 360, fontScale = 1.5f)
@Preview(name = "Normal", showBackground = true, widthDp = 420)
@Composable
private fun RawJsonPayloadPreview() {
    MuxTheme(dynamicColor = false) {
        Column(
            modifier = Modifier.padding(MaterialTheme.spacing.screenMargin),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sectionGap)
        ) {
            RawJsonPayload(
                json = """{"type":"DEVICE_STATE","batteryLevel":87,"isWifiConnected":true,"wifiName":"HomeNet-5G","timestampIso":"2026-02-11T09:41:00Z"}"""
            )
            RawJsonPayload(json = "")
        }
    }
}