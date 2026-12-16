package com.example.mux.ui.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.mux.R
import com.example.mux.process.rclone.RcloneConfig
import com.example.mux.process.rclone.ServerProtocol
import com.example.mux.ui.theme.MuxTheme
import com.example.mux.ui.theme.spacing

/**
 * Protocol selection plus the credential controls for the file server.
 *
 * Kept separate from the start/stop card so the protocol can be changed while the server is
 * stopped without touching process lifecycle state. Takes only [RcloneConfig], so it cannot
 * accidentally render or mutate the rsync daemon's settings.
 */
@Composable
fun ServerSetupCard(
    config: RcloneConfig,
    isServerRunning: Boolean,
    onProtocolSelected: (ServerProtocol) -> Unit,
    onGenerateCredentials: () -> Unit,
    onClearCredentials: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing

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
            SectionHeader(
                title = stringResource(R.string.rclone_protocol_title),
                subtitle = stringResource(R.string.rclone_protocol_subtitle),
            )

            Column(modifier = Modifier.selectableGroup()) {
                ServerProtocol.entries
                    .filterNot { it.isRsyncDaemon }
                    .forEach { protocol ->
                        ProtocolOption(
                            protocol = protocol,
                            selected = config.protocol == protocol,
                            enabled = !isServerRunning,
                            onClick = { onProtocolSelected(protocol) },
                        )
                    }
            }

            if (config.protocol.supportsAuthentication) {
                CredentialsRow(
                    config = config,
                    onGenerateCredentials = onGenerateCredentials,
                    onClearCredentials = onClearCredentials,
                )
            } else {
                Text(
                    text = stringResource(R.string.credentials_unsupported),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ProtocolOption(
    protocol: ServerProtocol,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val spacing = MaterialTheme.spacing
    val description = when (protocol) {
        ServerProtocol.WEBDAV -> stringResource(R.string.protocol_webdav_desc)
        ServerProtocol.HTTP -> stringResource(R.string.protocol_http_desc)
        ServerProtocol.SFTP -> stringResource(R.string.protocol_sftp_desc)
        ServerProtocol.NFS -> stringResource(R.string.protocol_nfs_desc)
        ServerProtocol.RSYNC -> stringResource(R.string.protocol_rsync_desc)
    }

    // The whole row is the touch target, so it stays comfortable at any font scale.
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .padding(vertical = spacing.microGap),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.iconGap),
    ) {
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
            RadioButton(selected = selected, onClick = null, enabled = enabled)
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = protocolTagline(protocol),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * `NFS · tcp 2049` for tunnelled protocols, `NFS · 2049` for ones that cannot be tunnelled.
 *
 * Only advertising the port is the honest label for NFS: there is no Tuna transport behind it.
 */
@Composable
private fun protocolTagline(protocol: ServerProtocol): String {
    val transport = protocol.tunnelProtocol?.value
    return if (transport == null) {
        "${protocol.label} · ${protocol.defaultPort}"
    } else {
        "${protocol.label} · $transport ${protocol.defaultPort}"
    }
}

@Composable
private fun CredentialsRow(
    config: RcloneConfig,
    onGenerateCredentials: () -> Unit,
    onClearCredentials: () -> Unit,
) {
    val spacing = MaterialTheme.spacing

    Column(verticalArrangement = Arrangement.spacedBy(spacing.microGap)) {
        if (config.isPasswordless) {
            Text(
                text = stringResource(R.string.credentials_none),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text(
                text = stringResource(
                    R.string.credentials_user_format,
                    config.userName.orEmpty(),
                ),
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(spacing.microGap)) {
            TextButton(onClick = onGenerateCredentials) {
                Text(stringResource(R.string.credentials_generate))
            }
            if (!config.isPasswordless) {
                TextButton(onClick = onClearCredentials) {
                    Text(stringResource(R.string.credentials_clear))
                }
            }
        }
    }
}

@Preview(name = "NFS — no authentication", showBackground = true, widthDp = 420)
@Preview(name = "NFS — no auth, writable", showBackground = true, widthDp = 420)
@Composable
private fun ServerSetupCardNfsPreview() {
    MuxTheme(dynamicColor = false) {
        ServerSetupCard(
            config = RcloneConfig(
                rootPath = "/storage/emulated/0",
                protocol = ServerProtocol.NFS,
            ),
            isServerRunning = false,
            onProtocolSelected = {},
            onGenerateCredentials = {},
            onClearCredentials = {},
            modifier = Modifier.padding(MaterialTheme.spacing.screenMargin),
        )
    }
}

@Preview(name = "WebDAV — credentials, read-only", showBackground = true, widthDp = 420)
@Composable
private fun ServerSetupCardWebdavPreview() {
    MuxTheme(dynamicColor = false) {
        ServerSetupCard(
            config = RcloneConfig(
                rootPath = "/storage/emulated/0",
                protocol = ServerProtocol.WEBDAV,
                userName = "mux",
                password = "secret",
            ),
            isServerRunning = true,
            onProtocolSelected = {},
            onGenerateCredentials = {},
            onClearCredentials = {},
            modifier = Modifier.padding(MaterialTheme.spacing.screenMargin),
        )
    }
}
