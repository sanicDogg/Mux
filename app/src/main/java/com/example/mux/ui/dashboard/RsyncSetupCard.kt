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
import com.example.mux.process.rclone.RsyncSettings
import com.example.mux.process.rclone.ServerProtocol
import com.example.mux.ui.theme.MuxTheme
import com.example.mux.ui.theme.spacing

/**
 * Settings for the standalone rsync daemon.
 *
 * Its own card because it is its own process, and it takes [RsyncSettings] rather than the whole
 * snapshot: the module name, folder and plain-text credential pair have no effect on the rclone
 * file server, and this card cannot reach them. The port is shown but not editable —
 * `rsync --daemon` takes it from `rsyncd.conf`, and it is pinned to [ServerProtocol.RSYNC]'s own
 * port rather than the port configured for the rclone server.
 *
 * @param config the daemon's settings.
 * @param fallbackRootPath the file server's root, shown when this module inherits it.
 */
@Composable
fun RsyncSetupCard(
    config: RsyncSettings,
    fallbackRootPath: String,
    isDaemonRunning: Boolean,
    onModuleNameChanged: (String) -> Unit,
    onFolderChanged: (String?) -> Unit,
    onGenerateCredentials: () -> Unit,
    onClearCredentials: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    val focusManager = LocalFocusManager.current

    var isPickingFolder by remember { mutableStateOf(false) }

    // Local draft so each keystroke does not hit disk; committed when the field loses focus or
    // the user presses Done, matching the endpoint fields in Settings.
    var moduleInput by remember(config.moduleName) {
        mutableStateOf(config.moduleName)
    }

    fun commitModule(name: String) {
        val trimmed = name.trim()
        if (trimmed.isNotEmpty() && trimmed != config.moduleName) {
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

            if (moduleInput.isNotEmpty() && moduleInput != config.moduleName) {
                // Applies the change without waiting for the field to lose focus.
                TextButton(onClick = { commitModule(moduleInput); focusManager.clearFocus() }) {
                    Text(stringResource(R.string.rsync_module_apply))
                }
            }

            RsyncFolderBlock(
                config = config,
                fallbackRootPath = fallbackRootPath,
                isDaemonRunning = isDaemonRunning,
                onChangeClick = { isPickingFolder = true },
                onResetClick = { onFolderChanged(null) },
            )

            RsyncCredentialsBlock(
                config = config,
                onGenerateCredentials = onGenerateCredentials,
                onClearCredentials = onClearCredentials,
            )
        }
    }

    if (isPickingFolder) {
        FolderPickerDialog(
            initialPath = config.rootPath(fallbackRootPath),
            onDismiss = { isPickingFolder = false },
            onSelect = { path ->
                isPickingFolder = false
                onFolderChanged(path)
            },
        )
    }
}

/**
 * Shows which folder this module exports and lets the user repoint it.
 *
 * The chosen folder is deliberately independent of the rclone file server's root, so this block
 * states which one is in effect rather than showing a bare path the user has to interpret.
 */
@Composable
private fun RsyncFolderBlock(
    config: RsyncSettings,
    fallbackRootPath: String,
    isDaemonRunning: Boolean,
    onChangeClick: () -> Unit,
    onResetClick: () -> Unit,
) {
    val spacing = MaterialTheme.spacing
    val isInherited = config.path.isNullOrBlank()

    Column(verticalArrangement = Arrangement.spacedBy(spacing.microGap)) {
        Text(
            text = stringResource(R.string.rsync_folder_label),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = config.rootPath(fallbackRootPath),
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (isInherited) {
            Text(
                text = stringResource(R.string.rsync_folder_inherited),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(spacing.microGap)) {
            TextButton(onClick = onChangeClick, enabled = !isDaemonRunning) {
                Text(stringResource(R.string.rsync_folder_change))
            }
            if (!isInherited) {
                TextButton(onClick = onResetClick, enabled = !isDaemonRunning) {
                    Text(stringResource(R.string.rsync_folder_reset))
                }
            }
        }
    }
}

@Composable
private fun RsyncCredentialsBlock(
    config: RsyncSettings,
    onGenerateCredentials: () -> Unit,
    onClearCredentials: () -> Unit,
) {
    val spacing = MaterialTheme.spacing

    Column(verticalArrangement = Arrangement.spacedBy(spacing.microGap)) {
        if (config.isAnonymous) {
            Text(
                text = stringResource(R.string.rsync_credentials_none),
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
            if (!config.isAnonymous) {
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
            config = RsyncSettings(),
            fallbackRootPath = "/storage/emulated/0",
            isDaemonRunning = false,
            onModuleNameChanged = {},
            onFolderChanged = {},
            onGenerateCredentials = {},
            onClearCredentials = {},
            modifier = Modifier.padding(MaterialTheme.spacing.screenMargin),
        )
    }
}

@Preview(name = "rsync — own folder selected", showBackground = true, widthDp = 420)
@Composable
private fun RsyncSetupCardOwnFolderPreview() {
    MuxTheme(dynamicColor = false) {
        RsyncSetupCard(
            config = RsyncSettings(
                moduleName = "photos",
                path = "/storage/emulated/0/DCIM/Camera",
            ),
            fallbackRootPath = "/storage/emulated/0",
            isDaemonRunning = false,
            onModuleNameChanged = {},
            onFolderChanged = {},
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
            config = RsyncSettings(
                moduleName = "photos",
                userName = "mux",
                password = "secret",
            ),
            fallbackRootPath = "/storage/emulated/0",
            isDaemonRunning = true,
            onModuleNameChanged = {},
            onFolderChanged = {},
            onGenerateCredentials = {},
            onClearCredentials = {},
            modifier = Modifier.padding(MaterialTheme.spacing.screenMargin),
        )
    }
}
