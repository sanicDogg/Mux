package com.example.mux.ui.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.mux.R
import com.example.mux.process.rclone.RcloneConfig
import com.example.mux.process.rclone.ServerProtocol
import com.example.mux.ui.theme.MuxTheme
import com.example.mux.ui.theme.spacing

/**
 * Settings for the standalone rsync daemon.
 *
 * Its own card because it is its own process: the module name and credential pair have no effect
 * on the rclone file server, and sharing one form would imply otherwise. The port is shown but
 * not editable — `rsync --daemon` takes it from `rsyncd.conf`, and it is pinned to
 * [ServerProtocol.RSYNC]'s own port rather than the port configured for the rclone server.
 */
@Composable
fun RsyncSetupCard(
    config: RcloneConfig,
    isDaemonRunning: Boolean,
    onModuleNameChanged: (String) -> Unit,
    onGenerateCredentials: () -> Unit,
    onClearCredentials: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    val focusManager = LocalFocusManager.current

    // Local draft so each keystroke does not hit disk; committed when the field loses focus or
    // the user presses Done, matching the endpoint fields in Settings.
    var moduleInput by remember(config.rsync.moduleName) {
        mutableStateOf(config.rsync.moduleName)
    }

    fun commitModule(name: String) {
        val trimmed = name.trim()
        if (trimmed.isNotEmpty() && trimmed != config.rsync.moduleName) {
            onModuleNameChanged(trimmed)
        }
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
            SectionHeader(
                title = stringResource(R.string.rsync_setup_title),
                subtitle = stringResource(
                    R.string.rsync_setup_subtitle,
                    ServerProtocol.RSYNC.daemonPort,
                ),
            )

            OutlinedTextField(
                value = moduleInput,
                onValueChange = { input ->
                    // Mirror the model's normalisation so the field cannot show a name the
                    // daemon would silently rewrite.
                    moduleInput = input.filter { it.isLetterOrDigit() || it == '_' || it == '-' }
                },
                label = { Text(stringResource(R.string.rsync_module_label)) },
                supportingText = {
                    Text(
                        stringResource(
                            R.string.rsync_module_supporting,
                            ServerProtocol.RSYNC.daemonPort,
                        )
                    )
                },
                singleLine = true,
                enabled = !isDaemonRunning,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(
                    onDone = {
                        commitModule(moduleInput)
                        focusManager.clearFocus()
                    }
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            if (moduleInput.isNotEmpty() && moduleInput != config.rsync.moduleName) {
                // Applies the change without waiting for the field to lose focus.
                TextButton(onClick = { commitModule(moduleInput); focusManager.clearFocus() }) {
                    Text(stringResource(R.string.rsync_module_apply))
                }
            }

            RsyncCredentialsBlock(
                config = config,
                onGenerateCredentials = onGenerateCredentials,
                onClearCredentials = onClearCredentials,
            )
        }
    }
}

@Composable
private fun RsyncCredentialsBlock(
    config: RcloneConfig,
    onGenerateCredentials: () -> Unit,
    onClearCredentials: () -> Unit,
) {
    val spacing = MaterialTheme.spacing

    Column(verticalArrangement = Arrangement.spacedBy(spacing.microGap)) {
        if (config.rsync.isAnonymous) {
            Text(
                text = stringResource(R.string.rsync_credentials_none),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text(
                text = stringResource(
                    R.string.credentials_user_format,
                    config.rsync.userName.orEmpty(),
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
            if (!config.rsync.isAnonymous) {
                TextButton(onClick = onClearCredentials) {
                    Text(stringResource(R.string.rsync_make_anonymous))
                }
            }
        }
    }
}

@Preview(name = "rsync — anonymous", showBackground = true, widthDp = 420)
@Composable
private fun RsyncSetupCardAnonymousPreview() {
    MuxTheme(dynamicColor = false) {
        RsyncSetupCard(
            config = RcloneConfig(
                rootPath = "/storage/emulated/0",
                protocol = ServerProtocol.SFTP,
            ),
            isDaemonRunning = false,
            onModuleNameChanged = {},
            onGenerateCredentials = {},
            onClearCredentials = {},
            modifier = Modifier.padding(MaterialTheme.spacing.screenMargin),
        )
    }
}

@Preview(name = "rsync — authenticated, running", showBackground = true, widthDp = 420)
@Composable
private fun RsyncSetupCardAuthenticatedPreview() {
    MuxTheme(dynamicColor = false) {
        RsyncSetupCard(
            config = RcloneConfig(
                rootPath = "/storage/emulated/0",
                rsync = com.example.mux.process.rclone.RsyncSettings(
                    moduleName = "photos",
                    userName = "mux",
                    password = "secret",
                ),
            ),
            isDaemonRunning = true,
            onModuleNameChanged = {},
            onGenerateCredentials = {},
            onClearCredentials = {},
            modifier = Modifier.padding(MaterialTheme.spacing.screenMargin),
        )
    }
}
