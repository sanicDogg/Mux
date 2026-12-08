package com.example.mux.ui.settings

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.mux.R
import com.example.mux.service.DeviceCapturePermission
import com.example.mux.ui.components.NotificationAccessBanner
import com.example.mux.ui.theme.MuxTheme
import com.example.mux.ui.theme.spacing

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    isNotificationListenerGranted: Boolean,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState? = null,
    bottomInset: Dp = 0.dp,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(state.statusMessage) {
        state.statusMessage?.let { msg ->
            snackbarHostState?.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    LifecycleResumeEffect(Unit) {
        viewModel.syncPermissionGatedToggles { capability -> capability.isGranted(context) }
        onPauseOrDispose { }
    }

    val onToggleBluetoothMedia = rememberPermissionGatedToggle(
        capability = DeviceCapturePermission.BLUETOOTH_MEDIA,
        onCommit = viewModel::setBluetoothMediaCaptureEnabled,
    ) {
        viewModel.reportPermissionDenied(DeviceCapturePermission.BLUETOOTH_MEDIA)
    }
    val onToggleCellularTechnology = rememberPermissionGatedToggle(
        capability = DeviceCapturePermission.CELLULAR_TECHNOLOGY,
        onCommit = viewModel::setCellularTechnologyCaptureEnabled,
    ) {
        viewModel.reportPermissionDenied(DeviceCapturePermission.CELLULAR_TECHNOLOGY)
    }

    SettingsContent(
        state = state,
        isNotificationListenerGranted = isNotificationListenerGranted,
        onGrantPermissionClick = {
            context.startActivity(
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        },
        onSaveServerUrl = { viewModel.setServerUrl(it) },
        onSaveApiKey = { viewModel.setApiKey(it) },
        onToggleNotificationForwarding = { viewModel.setNotificationForwardingEnabled(it) },
        onSaveDeviceStateUrl = { viewModel.setDeviceStateUrl(it) },
        onToggleDeviceStateForwarding = { viewModel.setDeviceStateForwardingEnabled(it) },
        onToggleClipboardCapture = { viewModel.setClipboardCaptureEnabled(it) },
        onToggleBluetoothMediaCapture = onToggleBluetoothMedia,
        onToggleCellularTechnologyCapture = onToggleCellularTechnology,
        onSetPackageRuleMode = { viewModel.setPackageRuleMode(it) },
        onAddPackageRule = { viewModel.addPackageRule(it) },
        onRemovePackageRule = { viewModel.removePackageRule(it) },
        onToggleSmsForwarding = { viewModel.toggleSmsForwarding(it) },
        onToggleCallLogForwarding = { viewModel.toggleCallLogForwarding(it) },
        modifier = modifier,
        bottomInset = bottomInset
    )
}

@Composable
private fun rememberPermissionGatedToggle(
    capability: DeviceCapturePermission,
    onCommit: (Boolean) -> Unit,
    onDenied: () -> Unit,
): (Boolean) -> Unit {
    val context = LocalContext.current

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) onCommit(true) else onDenied()
    }

    return { requested ->
        when {
            !requested -> onCommit(false)
            capability.isGranted(context) -> onCommit(true)
            else -> capability.requiredPermission()?.let { launcher.launch(it) }
        }
    }
}

@Composable
fun SettingsContent(
    state: SettingsUiState,
    isNotificationListenerGranted: Boolean,
    onGrantPermissionClick: () -> Unit,
    onSaveServerUrl: (String) -> Unit,
    onSaveApiKey: (String) -> Unit,
    onToggleNotificationForwarding: (Boolean) -> Unit,
    onSaveDeviceStateUrl: (String) -> Unit,
    onToggleDeviceStateForwarding: (Boolean) -> Unit,
    onToggleClipboardCapture: (Boolean) -> Unit,
    onToggleBluetoothMediaCapture: (Boolean) -> Unit,
    onToggleCellularTechnologyCapture: (Boolean) -> Unit,
    onSetPackageRuleMode: (Boolean) -> Unit,
    onAddPackageRule: (String) -> Unit,
    onRemovePackageRule: (String) -> Unit,
    onToggleSmsForwarding: (Boolean) -> Unit,
    onToggleCallLogForwarding: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    showPackageFiltering: Boolean = false,
    bottomInset: Dp = 0.dp,
) {
    // Drafts reset only when their committed value changes. Unrelated settings and
    // status emissions must not erase text the user is still editing.
    var serverUrlInput by remember(state.serverUrl) { mutableStateOf(state.serverUrl) }
    var apiKeyInput by remember(state.apiKey) { mutableStateOf(state.apiKey) }
    var deviceStateUrlInput by remember(state.deviceStateUrl) { mutableStateOf(state.deviceStateUrl) }
    var newPackageInput by remember { mutableStateOf("") }
    val spacing = MaterialTheme.spacing

    // MainScreen's Scaffold applies/consumes innerPadding and imePadding exactly once.
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(spacing.screenMargin)
            .padding(bottom = bottomInset),
        verticalArrangement = Arrangement.spacedBy(spacing.sectionGap)
    ) {
        NotificationAccessBanner(
            isNotificationListenerGranted = isNotificationListenerGranted,
            isNotificationForwardingEnabled = state.isNotificationForwardingEnabled,
            onGrantClick = onGrantPermissionClick
        )

        SettingsSection(
            title = stringResource(R.string.settings_notification_section),
            icon = Icons.Rounded.Notifications,
            headerToggleChecked = state.isNotificationForwardingEnabled,
            onHeaderToggleChange = onToggleNotificationForwarding
        ) {
            OutlinedTextField(
                value = serverUrlInput,
                onValueChange = { serverUrlInput = it },
                label = { Text(stringResource(R.string.settings_server_url_label)) },
                placeholder = { Text(stringResource(R.string.settings_server_url_placeholder)) },
                singleLine = true,
                leadingIcon = { Icon(Icons.Rounded.Link, contentDescription = null) },
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = apiKeyInput,
                onValueChange = { apiKeyInput = it },
                label = { Text(stringResource(R.string.settings_api_key_label)) },
                placeholder = { Text(stringResource(R.string.settings_api_key_placeholder)) },
                singleLine = true,
                leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null) },
                modifier = Modifier.fillMaxWidth()
            )
            SaveAction(text = stringResource(R.string.settings_save_server_config)) {
                onSaveServerUrl(serverUrlInput)
                onSaveApiKey(apiKeyInput)
            }

            if (showPackageFiltering) {
                PackageFilteringSection(
                    isBlacklistMode = state.isBlacklistMode,
                    packageRules = state.packageRules,
                    newPackageInput = newPackageInput,
                    onNewPackageInputChange = { newPackageInput = it },
                    onSetPackageRuleMode = onSetPackageRuleMode,
                    onAddPackageRule = { pkg ->
                        onAddPackageRule(pkg)
                        newPackageInput = ""
                    },
                    onRemovePackageRule = onRemovePackageRule
                )
            }
        }

        SettingsSection(
            title = stringResource(R.string.device_state_channel_title),
            icon = Icons.Rounded.Settings,
            headerToggleChecked = state.isDeviceStateForwardingEnabled,
            onHeaderToggleChange = onToggleDeviceStateForwarding
        ) {
            OutlinedTextField(
                value = deviceStateUrlInput,
                onValueChange = { deviceStateUrlInput = it },
                label = { Text(stringResource(R.string.device_state_endpoint_label)) },
                placeholder = { Text(stringResource(R.string.device_state_endpoint_placeholder)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            SaveAction(text = stringResource(R.string.device_state_save_endpoint)) {
                onSaveDeviceStateUrl(deviceStateUrlInput)
            }
            SettingToggleRow(
                title = stringResource(R.string.device_state_clipboard_toggle),
                description = stringResource(R.string.device_state_clipboard_description),
                checked = state.isClipboardCaptureEnabled,
                onCheckedChange = onToggleClipboardCapture
            )
            SettingToggleRow(
                title = stringResource(R.string.device_state_bluetooth_media_toggle),
                description = stringResource(R.string.device_state_bluetooth_media_description),
                checked = state.isBluetoothMediaCaptureEnabled,
                onCheckedChange = onToggleBluetoothMediaCapture
            )
            SettingToggleRow(
                title = stringResource(R.string.device_state_cellular_technology_toggle),
                description = stringResource(R.string.device_state_cellular_technology_description),
                checked = state.isCellularTechnologyCaptureEnabled,
                onCheckedChange = onToggleCellularTechnologyCapture
            )
        }

        SettingsSection(
            title = stringResource(R.string.settings_modular_forwarders),
            icon = Icons.Rounded.Security
        ) {
            SettingToggleRow(
                title = stringResource(R.string.settings_sms_forwarder),
                description = stringResource(R.string.settings_sms_forwarder_description),
                checked = state.isSmsForwardingEnabled,
                onCheckedChange = onToggleSmsForwarding,
                badge = stringResource(R.string.badge_coming_soon)
            )
            SettingToggleRow(
                title = stringResource(R.string.settings_call_log_forwarder),
                description = stringResource(R.string.settings_call_log_forwarder_description),
                checked = state.isCallLogForwardingEnabled,
                onCheckedChange = onToggleCallLogForwarding,
                badge = stringResource(R.string.badge_coming_soon)
            )
        }
    }
}

@Composable
private fun SaveAction(text: String, onClick: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Button(onClick = onClick, modifier = Modifier.heightIn(min = 48.dp)) {
            Icon(Icons.Rounded.Save, contentDescription = null)
            Spacer(modifier = Modifier.width(MaterialTheme.spacing.iconGap))
            Text(text)
        }
    }
}

@Composable
private fun PackageFilteringSection(
    isBlacklistMode: Boolean,
    packageRules: List<String>,
    newPackageInput: String,
    onNewPackageInputChange: (String) -> Unit,
    onSetPackageRuleMode: (Boolean) -> Unit,
    onAddPackageRule: (String) -> Unit,
    onRemovePackageRule: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val spacing = MaterialTheme.spacing
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(spacing.itemGap)) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Text(stringResource(R.string.settings_package_filter_mode), style = MaterialTheme.typography.titleSmall)
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            SegmentedButton(
                selected = isBlacklistMode,
                onClick = { onSetPackageRuleMode(true) },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
            ) { Text(stringResource(R.string.settings_package_blacklist)) }
            SegmentedButton(
                selected = !isBlacklistMode,
                onClick = { onSetPackageRuleMode(false) },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
            ) { Text(stringResource(R.string.settings_package_whitelist)) }
        }
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = newPackageInput,
                onValueChange = onNewPackageInputChange,
                label = { Text(stringResource(R.string.settings_package_name_label)) },
                placeholder = { Text(stringResource(R.string.settings_package_name_placeholder)) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(spacing.compactPadding))
            IconButton(onClick = { onAddPackageRule(newPackageInput) }) {
                Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.acc_add_package))
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(spacing.microGap)) {
            packageRules.forEach { pkg ->
                val removeLabel = stringResource(R.string.acc_remove_package_format, pkg)
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = pkg,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { onRemovePackageRule(pkg) }) {
                        Icon(
                            Icons.Rounded.Delete,
                            contentDescription = removeLabel,
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSection(
    title: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    headerToggleChecked: Boolean? = null,
    onHeaderToggleChange: ((Boolean) -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val spacing = MaterialTheme.spacing
    val enabledState = stringResource(R.string.state_enabled)
    val disabledState = stringResource(R.string.state_disabled)
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(spacing.contentPadding),
            verticalArrangement = Arrangement.spacedBy(spacing.itemGap)
        ) {
            val isToggle = headerToggleChecked != null && onHeaderToggleChange != null
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .then(
                        if (isToggle) Modifier.toggleable(
                            value = headerToggleChecked,
                            role = Role.Switch,
                            onValueChange = onHeaderToggleChange
                        ).semantics {
                            contentDescription = title
                            stateDescription = if (headerToggleChecked) enabledState else disabledState
                        } else Modifier
                    ),
                horizontalArrangement = Arrangement.spacedBy(spacing.iconGap),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                if (headerToggleChecked != null) {
                    Switch(
                        checked = headerToggleChecked,
                        onCheckedChange = null,
                        modifier = Modifier.clearAndSetSemantics {}
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            content()
        }
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    badge: String? = null
) {
    val spacing = MaterialTheme.spacing
    val enabledState = stringResource(R.string.state_enabled)
    val disabledState = stringResource(R.string.state_disabled)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .semantics {
                contentDescription = title
                stateDescription = if (checked) enabledState else disabledState
            }
            .padding(vertical = spacing.compactPadding),
        horizontalArrangement = Arrangement.spacedBy(spacing.itemGap),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.microGap)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            if (badge != null) {
                Badge(containerColor = MaterialTheme.colorScheme.secondaryContainer) {
                    Text(badge, style = MaterialTheme.typography.labelSmall)
                }
            }
            if (description != null) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Switch(checked = checked, onCheckedChange = null, modifier = Modifier.clearAndSetSemantics {})
    }
}

private fun previewSettingsState(
    isNotificationForwardingEnabled: Boolean = true
) = SettingsUiState(
    serverUrl = "http://192.168.1.100:8080/api/pushes",
    apiKey = "token_12345",
    isNotificationForwardingEnabled = isNotificationForwardingEnabled,
    deviceStateUrl = "http://192.168.1.100:8080/api/device-state",
    isDeviceStateForwardingEnabled = true,
    packageRules = listOf("com.whatsapp", "com.telegram")
)

@Composable
private fun SettingsPreviewContent(
    showPackageFiltering: Boolean = false,
    isNotificationListenerGranted: Boolean = true,
    isNotificationForwardingEnabled: Boolean = true
) {
    SettingsContent(
        state = previewSettingsState(isNotificationForwardingEnabled),
        isNotificationListenerGranted = isNotificationListenerGranted,
        onGrantPermissionClick = {}, onSaveServerUrl = {}, onSaveApiKey = {},
        onToggleNotificationForwarding = {}, onSaveDeviceStateUrl = {},
        onToggleDeviceStateForwarding = {}, onToggleClipboardCapture = {},
        onToggleBluetoothMediaCapture = {}, onToggleCellularTechnologyCapture = {},
        onSetPackageRuleMode = {}, onAddPackageRule = {}, onRemovePackageRule = {},
        onToggleSmsForwarding = {}, onToggleCallLogForwarding = {},
        showPackageFiltering = showPackageFiltering
    )
}

@Preview(name = "Compact large font", showBackground = true, widthDp = 360, heightDp = 900, fontScale = 1.5f)
@Preview(name = "Expanded", showBackground = true, widthDp = 900, heightDp = 900)
@Composable
private fun SettingsScreenPreview() {
    MuxTheme(dynamicColor = false) { SettingsPreviewContent() }
}

@Preview(name = "Package rules compact large font", showBackground = true, widthDp = 360, heightDp = 1000, fontScale = 1.5f)
@Composable
private fun SettingsPackageRulesPreview() {
    MuxTheme(dynamicColor = false) { SettingsPreviewContent(showPackageFiltering = true) }
}

@Preview(name = "Permission missing", showBackground = true, widthDp = 360, heightDp = 900)
@Composable
private fun SettingsNotificationAccessBannerPreview() {
    MuxTheme(dynamicColor = false) {
        SettingsPreviewContent(isNotificationListenerGranted = false)
    }
}

@Preview(name = "Permission missing but interception off", showBackground = true, widthDp = 360, heightDp = 900)
@Composable
private fun SettingsNotificationAccessBannerHiddenPreview() {
    MuxTheme(dynamicColor = false) {
        SettingsPreviewContent(
            isNotificationListenerGranted = false,
            isNotificationForwardingEnabled = false
        )
    }
}