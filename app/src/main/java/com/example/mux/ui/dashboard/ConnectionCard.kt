package com.example.mux.ui.dashboard

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.mux.R
import com.example.mux.process.rclone.ClientConnectionDetails
import com.example.mux.process.rclone.CommandLabel
import com.example.mux.ui.theme.MuxTheme
import com.example.mux.ui.theme.spacing

/**
 * Shows a ready-to-paste URL and `rclone` command for every usable route to the server.
 *
 * The URL is what the user pastes into Finder (`⌘K`), Explorer or a browser; the command is the
 * scripted-backup path. Both are one tap from the clipboard — typing a 20-character generated
 * password on a desktop is exactly the friction this card removes.
 */
@Composable
fun ConnectionCard(
    connections: List<ClientConnectionDetails>,
    modifier: Modifier = Modifier,
    title: String? = null,
) {
    val spacing = MaterialTheme.spacing
    val context = LocalContext.current
    val copiedMessage = stringResource(R.string.connection_copied)
    val clipboardLabel = stringResource(R.string.connection_clipboard_label)

    fun copy(value: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(clipboardLabel, value))
        Toast.makeText(context, copiedMessage, Toast.LENGTH_SHORT).show()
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
            Text(
                text = title ?: stringResource(R.string.connection_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )

            if (connections.isEmpty()) {
                Text(
                    text = stringResource(R.string.connection_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                return@Column
            }

            connections.forEach { connection ->
                ConnectionBlock(
                    connection = connection,
                    onCopyUrl = { copy(connection.url) },
                    onCopyCommand = { copy(connection.command) },
                )
            }
        }
    }
}

@Composable
private fun ConnectionBlock(
    connection: ClientConnectionDetails,
    onCopyUrl: () -> Unit,
    onCopyCommand: () -> Unit,
) {
    val spacing = MaterialTheme.spacing

    Column(verticalArrangement = Arrangement.spacedBy(spacing.microGap)) {
        Text(
            text = connection.summary,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary
        )

        // The URL carries the credentials, so it is selectable text rather than a read-only field.
        CopyableRow(
            label = stringResource(R.string.connection_url_label),
            value = connection.url,
            onCopy = onCopyUrl,
        )
        CopyableRow(
            label = stringResource(
                when (connection.commandLabel) {
                    CommandLabel.MOUNT -> R.string.connection_mount_label
                    CommandLabel.RSYNC -> R.string.connection_rsync_label
                    CommandLabel.RCLONE -> R.string.connection_rclone_label
                }
            ),
            value = connection.command,
            onCopy = onCopyCommand,
        )
    }
}

@Composable
private fun CopyableRow(
    label: String,
    value: String,
    onCopy: () -> Unit,
) {
    val spacing = MaterialTheme.spacing

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(spacing.microGap),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
            TextButton(onClick = onCopy) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = stringResource(R.string.connection_copy),
                    modifier = Modifier.padding(start = spacing.microGap)
                )
            }
        }
    }
}

@Preview(name = "rsync push", showBackground = true, widthDp = 420)
@Composable
private fun ConnectionCardRsyncPreview() {
    MuxTheme(dynamicColor = false) {
        val rsyncConfig = com.example.mux.process.rclone.RcloneConfig(
            rootPath = "/storage/emulated/0",
            protocol = com.example.mux.process.rclone.ServerProtocol.RSYNC,
            userName = "mux",
            password = "correct-horse-battery",
        )
        ConnectionCard(
            connections = listOfNotNull(
                com.example.mux.process.rclone.ClientConnectionHelper
                    .forLocal(rsyncConfig, "192.168.1.42"),
            ),
            modifier = Modifier.padding(MaterialTheme.spacing.screenMargin)
        )
    }
}

@Preview(name = "NFS mount", showBackground = true, widthDp = 420)
@Composable
private fun ConnectionCardNfsPreview() {
    MuxTheme(dynamicColor = false) {
        val nfsConfig = com.example.mux.process.rclone.RcloneConfig(
            rootPath = "/storage/emulated/0",
            protocol = com.example.mux.process.rclone.ServerProtocol.NFS,
        )
        ConnectionCard(
            connections = listOfNotNull(
                com.example.mux.process.rclone.ClientConnectionHelper
                    .forLocal(nfsConfig, "192.168.1.42"),
            ),
            modifier = Modifier.padding(MaterialTheme.spacing.screenMargin)
        )
    }
}

@Preview(name = "HTTP (read-only)", showBackground = true, widthDp = 420)
@Composable
private fun ConnectionCardHttpPreview() {
    MuxTheme(dynamicColor = false) {
        val httpConfig = com.example.mux.process.rclone.RcloneConfig(
            rootPath = "/storage/emulated/0",
            protocol = com.example.mux.process.rclone.ServerProtocol.HTTP,
        )
        ConnectionCard(
            connections = listOfNotNull(
                com.example.mux.process.rclone.ClientConnectionHelper
                    .forLocal(httpConfig, "192.168.31.157"),
            ),
            modifier = Modifier.padding(MaterialTheme.spacing.screenMargin)
        )
    }
}

@Preview(name = "Local + Tuna", showBackground = true, widthDp = 420)
@Composable
private fun ConnectionCardPreview() {
    MuxTheme(dynamicColor = false) {
        val config = com.example.mux.process.rclone.RcloneConfig(
            rootPath = "/storage/emulated/0",
            protocol = com.example.mux.process.rclone.ServerProtocol.WEBDAV,
            userName = "mux",
            password = "correct-horse-battery",
        )
        ConnectionCard(
            connections = listOfNotNull(
                com.example.mux.process.rclone.ClientConnectionHelper
                    .forLocal(config, "192.168.1.42"),
                com.example.mux.process.rclone.ClientConnectionHelper
                    .forTuna(
                        config,
                        com.example.mux.process.tuna.TunaPublicUrl(
                            url = "https://quiet-otter.tuna.am",
                            scheme = "https",
                            host = "quiet-otter.tuna.am",
                        )
                    ),
            ),
            modifier = Modifier.padding(MaterialTheme.spacing.screenMargin)
        )
    }
}
