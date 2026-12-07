package com.example.mux.ui.dashboard

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.tooling.preview.Preview
import com.example.mux.R
import com.example.mux.ui.components.WarningBanner
import com.example.mux.ui.components.WarningBannerAction
import com.example.mux.ui.theme.MuxTheme
import com.example.mux.ui.theme.spacing

/**
 * Warns that the server is stuck on the app-private root because "All files access" is missing.
 *
 * Deliberately a warning rather than an error: the server still runs and is still reachable, it
 * just cannot see `DCIM`, `Download` and friends. Without this the user sees a correctly started
 * WebDAV share with no files in it and nothing to explain why.
 *
 * @param servedRoot the directory actually being served, shown so the user can tell at a glance
 *   that it is *not* `/storage/emulated/0`.
 */
@Composable
fun StorageAccessBanner(
    servedRoot: String?,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    WarningBanner(
        title = stringResource(R.string.storage_access_banner_title),
        body = stringResource(R.string.storage_access_banner_body),
        modifier = modifier,
        icon = Icons.Rounded.FolderOff,
        content = {
            if (!servedRoot.isNullOrBlank()) {
                Spacer(modifier = Modifier.padding(top = MaterialTheme.spacing.microGap))
                Text(
                    text = stringResource(R.string.storage_access_banner_serving, servedRoot),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                )
            }
        },
        action = {
            WarningBannerAction(
                text = stringResource(R.string.storage_access_banner_action),
                icon = Icons.Rounded.Settings,
                onClick = onOpenSettings,
            )
        },
    )
}

@Preview(name = "Compact large font", showBackground = true, widthDp = 360, fontScale = 1.5f)
@Preview(name = "Normal", showBackground = true, widthDp = 420)
@Composable
private fun StorageAccessBannerPreview() {
    MuxTheme(dynamicColor = false) {
        StorageAccessBanner(
            servedRoot = "files/rclone-root",
            onOpenSettings = {},
            modifier = Modifier.padding(MaterialTheme.spacing.screenMargin),
        )
    }
}
