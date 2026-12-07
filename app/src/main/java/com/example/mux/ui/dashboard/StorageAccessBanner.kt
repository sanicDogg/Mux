package com.example.mux.ui.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.Settings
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.mux.R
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
    val spacing = MaterialTheme.spacing

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.contentPadding),
            horizontalArrangement = Arrangement.spacedBy(spacing.itemGap),
            verticalAlignment = Alignment.Top,
        ) {
            // Decorative: the adjacent title already names the problem.
            Icon(
                imageVector = Icons.Rounded.FolderOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
            )

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.storage_access_banner_title),
                    style = MaterialTheme.typography.titleSmall,
                )
                Spacer(modifier = Modifier.padding(top = spacing.microGap))
                Text(
                    text = stringResource(R.string.storage_access_banner_body),
                    style = MaterialTheme.typography.bodySmall,
                )

                if (!servedRoot.isNullOrBlank()) {
                    Spacer(modifier = Modifier.padding(top = spacing.microGap))
                    Text(
                        text = stringResource(R.string.storage_access_banner_serving, servedRoot),
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                    )
                }

                Spacer(modifier = Modifier.padding(top = spacing.itemGap))
                Button(
                    onClick = onOpenSettings,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Icon(imageVector = Icons.Rounded.Settings, contentDescription = null)
                    Spacer(modifier = Modifier.width(spacing.iconGap))
                    Text(text = stringResource(R.string.storage_access_banner_action))
                }
            }
        }
    }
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
