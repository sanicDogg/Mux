package com.example.mux.ui.settings

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.mux.R
import com.example.mux.data.forwarder.ConnectionProbe
import com.example.mux.fcm.tokenSyncEndpoint
import com.example.mux.service.DeviceCapturePermission
import com.example.mux.ui.components.NotificationAccessBanner
import com.example.mux.ui.theme.MuxTheme
import com.example.mux.ui.theme.muxColors
import com.example.mux.ui.theme.spacing

private val CardHorizontalMargin = 12.dp

private val ActionIconSize = 18.dp

private val CompactTrailingIconSize = 32.dp

private val TrailingIconGap = 2.dp

private val TrailingIconEndInset = 8.dp

private val MaterialMinimumInteractiveSize = 48.dp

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
        onTestNotificationEndpoint = viewModel::testNotificationEndpoint,
        onToggleNotificationForwarding = { viewModel.setNotificationForwardingEnabled(it) },
        onTestDeviceStateEndpoint = viewModel::testDeviceStateEndpoint,
        onToggleDeviceStateForwarding = { viewModel.setDeviceStateForwardingEnabled(it) },
        onToggleClipboardCapture = { viewModel.setClipboardCaptureEnabled(it) },
        onToggleBluetoothMediaCapture = onToggleBluetoothMedia,
        onToggleCellularTechnologyCapture = onToggleCellularTechnology,
        onSetPackageRuleMode = { viewModel.setPackageRuleMode(it) },
        onAddPackageRule = { viewModel.addPackageRule(it) },
        onRemovePackageRule = { viewModel.removePackageRule(it) },
        onToggleSmsForwarding = { viewModel.toggleSmsForwarding(it) },
        onToggleCallLogForwarding = { viewModel.toggleCallLogForwarding(it) },
        onSendFcmToken = { viewModel.sendFcmTokenNow() },
        modifier = modifier,
        onDraftsChanged = viewModel::onDraftsChanged,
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
    onTestNotificationEndpoint: (String) -> Unit,
    onToggleNotificationForwarding: (Boolean) -> Unit,
    onTestDeviceStateEndpoint: (String) -> Unit,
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
    onDraftsChanged: (serverUrl: String, apiKey: String, deviceStateUrl: String) -> Unit = { _, _, _ -> },
    onSendFcmToken: () -> Unit = {},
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

    // Report the drafts upward so the shell's single Save action knows whether it has work to do.
    LaunchedEffect(serverUrlInput, apiKeyInput, deviceStateUrlInput) {
        onDraftsChanged(serverUrlInput, apiKeyInput, deviceStateUrlInput)
    }

    // MainScreen's Scaffold applies/consumes innerPadding and imePadding exactly once.
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = CardHorizontalMargin, vertical = spacing.screenMargin)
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
            EndpointTextField(
                value = serverUrlInput,
                onValueChange = { serverUrlInput = it },
                label = stringResource(R.string.settings_server_url_label),
                placeholder = stringResource(R.string.settings_server_url_placeholder),
                clearContentDescription = stringResource(R.string.acc_clear_server_url),
                probe = EndpointProbeSlot(
                    testState = state.notificationEndpointTest,
                    accessibilityLabel = stringResource(R.string.acc_test_notification_endpoint),
                    onTest = { onTestNotificationEndpoint(serverUrlInput) }
                )
            )
            EndpointTestResult(
                testState = state.notificationEndpointTest,
                currentUrl = serverUrlInput
            )
            FcmTokenEndpointHint(
                tokenEndpoint = tokenSyncEndpoint(serverUrlInput),
                apiKey = apiKeyInput,
                isSending = state.isFcmTokenSending,
                onSendNow = onSendFcmToken
            )
            EndpointTextField(
                value = apiKeyInput,
                onValueChange = { apiKeyInput = it },
                label = stringResource(R.string.settings_api_key_label),
                placeholder = stringResource(R.string.settings_api_key_placeholder),
                clearContentDescription = stringResource(R.string.acc_clear_api_key),
                keyboardType = KeyboardType.Text,
                leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null) }
            )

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
            EndpointTextField(
                value = deviceStateUrlInput,
                onValueChange = { deviceStateUrlInput = it },
                label = stringResource(R.string.device_state_endpoint_label),
                placeholder = stringResource(R.string.device_state_endpoint_placeholder),
                clearContentDescription = stringResource(R.string.acc_clear_device_state_url),
                probe = EndpointProbeSlot(
                    testState = state.deviceStateEndpointTest,
                    accessibilityLabel = stringResource(R.string.acc_test_device_state_endpoint),
                    onTest = { onTestDeviceStateEndpoint(deviceStateUrlInput) }
                )
            )
            EndpointTestResult(
                testState = state.deviceStateEndpointTest,
                currentUrl = deviceStateUrlInput
            )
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
private fun EndpointTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    clearContentDescription: String,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Uri,
    leadingIcon: (@Composable () -> Unit)? = null,
    probe: EndpointProbeSlot? = null,
) {
    val focusManager = LocalFocusManager.current
    var fieldValue by remember {
        mutableStateOf(TextFieldValue(value, selection = TextRange(value.length)))
    }

    var isFocused by remember { mutableStateOf(false) }

    LaunchedEffect(value) {
        if (value != fieldValue.text) {
            fieldValue = TextFieldValue(value, selection = TextRange(value.length))
        }
    }

    val isEmpty = fieldValue.text.isEmpty()

    val showClear = isFocused && !isEmpty

    val trailingContent: (@Composable () -> Unit)? = if (!showClear && probe == null) {
        null
    } else {
        {
            Row(
                modifier = Modifier
                    .widthIn(min = MaterialMinimumInteractiveSize)
                    .wrapContentWidth(Alignment.End)
                    .padding(end = TrailingIconEndInset),
                horizontalArrangement = Arrangement.spacedBy(TrailingIconGap),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (showClear) {
                    CompactTrailingIconButton(onClick = {
                        fieldValue = TextFieldValue("")
                        onValueChange("")
                    }) {
                        Icon(
                            imageVector = Icons.Filled.Clear,
                            contentDescription = clearContentDescription,
                            modifier = Modifier.size(ActionIconSize)
                        )
                    }
                }
                if (probe != null) {
                    EndpointProbeButton(probe = probe, enabled = !isEmpty)
                }
            }
        }
    }

    OutlinedTextField(
        value = fieldValue,
        onValueChange = { updated ->
            fieldValue = updated
            onValueChange(updated.text)
        },
        label = {
            Text(text = label, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        placeholder = {
            Text(text = placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        singleLine = true,
        leadingIcon = leadingIcon,
        trailingIcon = trailingContent,
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboardType,
            imeAction = ImeAction.Done
        ),
        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { focusState ->
                isFocused = focusState.isFocused
                if (focusState.isFocused) {
                    fieldValue = fieldValue.copy(
                        selection = TextRange(fieldValue.text.length)
                    )
                }
            }
    )
}

/** Everything the inline probe button in [EndpointTextField] needs to render itself. */
private data class EndpointProbeSlot(
    val testState: EndpointTestState,
    val accessibilityLabel: String,
    val onTest: () -> Unit,
)

@Composable
private fun CompactTrailingIconButton(
    onClick: () -> Unit,
    enabled: Boolean = true,
    tint: Color = LocalContentColor.current,
    accessibilityLabel: String? = null,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
        IconButton(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier
                .size(CompactTrailingIconSize)
                .then(
                    if (accessibilityLabel != null) {
                        Modifier.semantics { contentDescription = accessibilityLabel }
                    } else {
                        Modifier
                    }
                )
        ) {
            CompositionLocalProvider(LocalContentColor provides tint) {
                content()
            }
        }
    }
}

@Composable
private fun EndpointProbeButton(probe: EndpointProbeSlot, enabled: Boolean) {
    val isTesting = probe.testState is EndpointTestState.Testing
    val tint = when (probe.testState) {
        is EndpointTestState.Reachable -> MaterialTheme.muxColors.success
        is EndpointTestState.Unreachable -> MaterialTheme.colorScheme.error
        else -> LocalContentColor.current
    }

    CompactTrailingIconButton(
        onClick = probe.onTest,
        enabled = enabled && !isTesting,
        tint = tint,
        accessibilityLabel = probe.accessibilityLabel
    ) {
        if (isTesting) {
            CircularProgressIndicator(
                modifier = Modifier.size(ActionIconSize),
                strokeWidth = 2.dp,
                color = tint
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.NetworkCheck,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(ActionIconSize)
            )
        }
    }
}

/**
 * Read-only caption showing the token endpoint derived from the current endpoint draft,
 * plus a compact "send now" action that bypasses the sync fingerprint.
 *
 * Uses the same [tokenSyncEndpoint] the worker uses, so what the user reads here is
 * literally the URL the sync will POST to — no second, drifting copy of the rule.
 */
@Composable
private fun FcmTokenEndpointHint(
    tokenEndpoint: String,
    apiKey: String,
    isSending: Boolean,
    onSendNow: () -> Unit,
) {
    val spacing = MaterialTheme.spacing
    val isResolved = tokenEndpoint.isNotBlank()
    val hasApiKey = apiKey.isNotBlank()

    val message = when {
        !isResolved -> stringResource(R.string.settings_fcm_token_endpoint_unresolved)

        hasApiKey -> stringResource(R.string.settings_fcm_token_endpoint_format, tokenEndpoint)

        else -> stringResource(
            R.string.settings_fcm_token_endpoint_no_key_format,
            tokenEndpoint
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = spacing.microGap, top = spacing.microGap),
        verticalArrangement = Arrangement.spacedBy(spacing.microGap)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            TextButton(
                onClick = onSendNow,
                enabled = isResolved && !isSending,
                contentPadding = PaddingValues(horizontal = spacing.itemGap, vertical = 0.dp)
            ) {
                if (isSending) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(ActionIconSize),
                        strokeWidth = 2.dp
                    )
                } else {
                    Text(
                        text = stringResource(R.string.settings_fcm_token_send_now),
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }
        if (isResolved && !hasApiKey) {
            // The API key is part of the sync fingerprint, so a missing one is actionable.
            Text(
                text = stringResource(R.string.settings_fcm_token_endpoint_missing_key),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}

@Composable
private fun EndpointTestResult(
    testState: EndpointTestState,
    currentUrl: String,
) {
    val spacing = MaterialTheme.spacing
    val trimmedUrl = currentUrl.trim()

    val result = when {
        testState is EndpointTestState.Reachable && testState.endpointUrl == trimmedUrl -> testState
        testState is EndpointTestState.Unreachable && testState.endpointUrl == trimmedUrl -> testState
        else -> return
    }

    val isReachable = result is EndpointTestState.Reachable
    val accent = if (isReachable) MaterialTheme.muxColors.success else MaterialTheme.colorScheme.error

    val message = when (result) {
        is EndpointTestState.Reachable -> {
            val probe = result.probe
            if (probe.reasonPhrase.isBlank()) {
                stringResource(
                    R.string.settings_probe_success_no_reason_format,
                    stringResource(R.string.settings_endpoint_reachable),
                    probe.statusCode,
                    probe.latencyMs.toInt()
                )
            } else {
                stringResource(
                    R.string.settings_probe_success_format,
                    stringResource(R.string.settings_endpoint_reachable),
                    probe.statusCode,
                    probe.reasonPhrase,
                    probe.latencyMs.toInt()
                )
            }
        }

        is EndpointTestState.Unreachable -> stringResource(
            R.string.settings_endpoint_failed,
            result.message ?: stringResource(R.string.settings_endpoint_error_unknown)
        )

        else -> return
    }

    val accessibilityLabel = when (result) {
        is EndpointTestState.Reachable -> stringResource(
            R.string.acc_endpoint_status_success,
            result.probe.statusCode,
            result.probe.reasonPhrase,
            result.probe.latencyMs.toInt()
        )

        is EndpointTestState.Unreachable -> stringResource(
            R.string.acc_endpoint_status_error,
            result.message ?: stringResource(R.string.settings_endpoint_error_unknown)
        )
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { contentDescription = accessibilityLabel },
        horizontalArrangement = Arrangement.spacedBy(spacing.microGap),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (isReachable) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(ActionIconSize)
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = accent,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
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
        Text(
            text = stringResource(R.string.settings_package_filter_mode),
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            SegmentedButton(
                selected = isBlacklistMode,
                onClick = { onSetPackageRuleMode(true) },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
            ) {
                Text(
                    text = stringResource(R.string.settings_package_blacklist),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
            SegmentedButton(
                selected = !isBlacklistMode,
                onClick = { onSetPackageRuleMode(false) },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
            ) {
                Text(
                    text = stringResource(R.string.settings_package_whitelist),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = newPackageInput,
                onValueChange = onNewPackageInputChange,
                label = {
                    Text(
                        text = stringResource(R.string.settings_package_name_label),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                placeholder = { Text(stringResource(R.string.settings_package_name_placeholder)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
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
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.itemGap, vertical = spacing.contentPadding),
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
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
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
    isNotificationForwardingEnabled: Boolean = true,
    notificationEndpointTest: EndpointTestState = EndpointTestState.Idle,
    deviceStateEndpointTest: EndpointTestState = EndpointTestState.Idle
) = SettingsUiState(
    serverUrl = "http://192.168.1.100:8080/api/pushes",
    apiKey = "token_12345",
    isNotificationForwardingEnabled = isNotificationForwardingEnabled,
    deviceStateUrl = "http://192.168.1.100:8080/api/device-state",
    isDeviceStateForwardingEnabled = true,
    packageRules = listOf("com.whatsapp", "com.telegram"),
    notificationEndpointTest = notificationEndpointTest,
    deviceStateEndpointTest = deviceStateEndpointTest
)

@Composable
private fun SettingsPreviewContent(
    showPackageFiltering: Boolean = false,
    isNotificationListenerGranted: Boolean = true,
    isNotificationForwardingEnabled: Boolean = true,
    notificationEndpointTest: EndpointTestState = EndpointTestState.Idle,
    deviceStateEndpointTest: EndpointTestState = EndpointTestState.Idle
) {
    SettingsContent(
        state = previewSettingsState(
            isNotificationForwardingEnabled = isNotificationForwardingEnabled,
            notificationEndpointTest = notificationEndpointTest,
            deviceStateEndpointTest = deviceStateEndpointTest
        ),
        isNotificationListenerGranted = isNotificationListenerGranted,
        onGrantPermissionClick = {},
        onTestNotificationEndpoint = {},
        onToggleNotificationForwarding = {},
        onTestDeviceStateEndpoint = {},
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

@Preview(name = "Endpoint test results", showBackground = true, widthDp = 360, heightDp = 1000)
@Composable
private fun SettingsEndpointTestPreview() {
    MuxTheme(dynamicColor = false) {
        SettingsPreviewContent(
            deviceStateEndpointTest = EndpointTestState.Reachable(
                endpointUrl = "http://192.168.1.100:8080/api/device-state",
                probe = ConnectionProbe(
                    statusCode = 200,
                    reasonPhrase = "OK",
                    latencyMs = 45
                )
            ),
            notificationEndpointTest = EndpointTestState.Unreachable(
                endpointUrl = "http://192.168.1.100:8080/api/pushes",
                message = "Connection refused"
            )
        )
    }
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
