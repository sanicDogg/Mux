package com.example.mux.ui.notifications.fast

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffold
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffoldRole
import androidx.compose.material3.adaptive.navigation.rememberListDetailPaneScaffoldNavigator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.mux.R
import com.example.mux.data.model.ForwardingStatus
import com.example.mux.data.model.NotificationPayload
import com.example.mux.data.repository.NotificationLogEntry
import com.example.mux.ui.components.AppIcon
import com.example.mux.ui.components.FilterChipGroup
import com.example.mux.ui.components.ListenerStatusHeader
import com.example.mux.ui.components.PermissionBanner
import com.example.mux.ui.components.RawJsonPayload
import com.example.mux.ui.components.rememberAppInfo
import com.example.mux.ui.theme.MuxTheme
import com.example.mux.ui.theme.muxColors
import com.example.mux.ui.theme.spacing
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val TYPE_SUCCESS = "success"
private const val TYPE_FAILED = "failed"
private const val TYPE_PENDING = "pending"

private val timeFormat = ThreadLocal.withInitial { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

private fun entryContentType(entry: NotificationLogEntry): String = when {
    entry.status.isPending -> TYPE_PENDING
    entry.status.isSuccess -> TYPE_SUCCESS
    else -> TYPE_FAILED
}

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun FastNotificationScreen(
    viewModel: FastNotificationViewModel,
    isNotificationListenerGranted: Boolean,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState? = null
) {
    val logList by viewModel.logList.collectAsStateWithLifecycle()
    val header by viewModel.header.collectAsStateWithLifecycle()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val navigator = rememberListDetailPaneScaffoldNavigator<String>()

    LaunchedEffect(state.statusMessage) {
        state.statusMessage?.let { msg ->
            snackbarHostState?.showSnackbar(msg)
            viewModel.onAction(FastNotificationAction.ClearStatusMessage)
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        if (!isNotificationListenerGranted) {
            PermissionBanner(isGranted = false, modifier = Modifier.padding(MaterialTheme.spacing.screenMargin))
        }
        ListDetailPaneScaffold(
            directive = navigator.scaffoldDirective,
            value = navigator.scaffoldValue,
            listPane = {
                FastNotificationListPane(
                    logList = logList,
                    header = header,
                    searchQuery = state.searchQuery,
                    statusFilter = state.statusFilter,
                    selectedId = state.selectedEntry?.payload?.id,
                    onAction = { action ->
                        if (action is FastNotificationAction.SelectEntry && action.id != null) {
                            scope.launch { navigator.navigateTo(ListDetailPaneScaffoldRole.Detail, action.id) }
                        }
                        viewModel.onAction(action)
                    }
                )
            },
            detailPane = {
                FastNotificationInspectorPane(
                    entry = state.selectedEntry,
                    selectedJson = state.selectedJson,
                    isResending = state.isResending,
                    onAction = { viewModel.onAction(it) },
                    onBackClick = {
                        scope.launch {
                            if (navigator.canNavigateBack()) navigator.navigateBack()
                            else viewModel.onAction(FastNotificationAction.SelectEntry(null))
                        }
                    }
                )
            }
        )
    }
}

@Composable
private fun FastNotificationListPane(
    logList: List<NotificationLogEntry>,
    header: FastListenerHeader,
    searchQuery: String,
    statusFilter: NotificationStatusFilter,
    selectedId: String?,
    onAction: (FastNotificationAction) -> Unit,
    modifier: Modifier = Modifier
) {
    val spacing = MaterialTheme.spacing
    val allLabel = stringResource(R.string.filter_all)
    val successLabel = stringResource(R.string.filter_success)
    val failedLabel = stringResource(R.string.filter_failed)
    Column(
        modifier = modifier.fillMaxSize().padding(spacing.screenMargin),
        verticalArrangement = Arrangement.spacedBy(spacing.compactPadding)
    ) {
        FastStatusHeader(header = header, onAction = onAction)
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { onAction(FastNotificationAction.Search(it)) },
            modifier = Modifier.fillMaxWidth(),
            placeholder = {
                Text(
                    text = stringResource(R.string.search_placeholder),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.compactPadding),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.status_label),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Box(modifier = Modifier.weight(1f)) {
                FilterChipGroup(
                    options = NotificationStatusFilter.entries,
                    selectedOption = statusFilter,
                    onOptionSelected = { onAction(FastNotificationAction.FilterStatus(it)) },
                    labelProvider = {
                        when (it) {
                            NotificationStatusFilter.ALL -> allLabel
                            NotificationStatusFilter.SUCCESS -> successLabel
                            NotificationStatusFilter.FAILED -> failedLabel
                        }
                    }
                )
            }
        }
        if (logList.isEmpty()) {
            EmptyNotifications(
                hasFilters = searchQuery.isNotBlank() || statusFilter != NotificationStatusFilter.ALL,
                onFetchActive = { onAction(FastNotificationAction.FetchActiveNotifications) },
                modifier = Modifier.fillMaxWidth().weight(1f)
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                verticalArrangement = Arrangement.spacedBy(spacing.compactPadding)
            ) {
                items(logList, key = { it.payload.id }, contentType = { entryContentType(it) }) { entry ->
                    FastNotificationRow(
                        entry = entry,
                        isSelected = entry.payload.id == selectedId,
                        onClick = { onAction(FastNotificationAction.SelectEntry(entry.payload.id)) }
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyNotifications(
    hasFilters: Boolean,
    onFetchActive: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.padding(MaterialTheme.spacing.contentPadding), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.compactPadding)
        ) {
            Text(
                text = stringResource(if (hasFilters) R.string.no_notifications_match else R.string.no_notifications),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(if (hasFilters) R.string.no_notifications_match_hint else R.string.no_notifications_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!hasFilters) {
                Spacer(Modifier.width(MaterialTheme.spacing.microGap))
                TextButton(onClick = onFetchActive) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(MaterialTheme.spacing.iconGap))
                    Text(stringResource(R.string.notifications_empty_action))
                }
            }
        }
    }
}

@Composable
private fun FastStatusHeader(header: FastListenerHeader, onAction: (FastNotificationAction) -> Unit) {
    val isActive = header.isServiceConnected && header.isForwardingEnabled
    ListenerStatusHeader(
        isActive = isActive,
        activeLabel = stringResource(R.string.listener_active),
        inactiveLabel = stringResource(if (!header.isServiceConnected) R.string.listener_disconnected else R.string.notification_forwarding_disabled),
        targetLabel = if (header.serverEndpointUrl.isBlank()) stringResource(R.string.endpoint_not_configured)
            else stringResource(R.string.forwarding_target, header.serverEndpointUrl)
    ) {
        IconButton(onClick = { onAction(FastNotificationAction.FetchActiveNotifications) }) {
            Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.acc_fetch_active))
        }
    }
}

@Composable
private fun FastNotificationRow(
    entry: NotificationLogEntry,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val payload = entry.payload
    val spacing = MaterialTheme.spacing
    val colors = MaterialTheme.muxColors
    val formattedTime = timeFormat.get()!!.format(Date(payload.postTime))

    val appInfo = rememberAppInfo(payload.packageName)
    val appLabel = appInfo?.label
        ?: payload.appName?.takeIf { it.isNotBlank() && it != payload.packageName }
        ?: payload.packageName

    val statusLabel = stringResource(statusText(entry.status))
    val rowLabel = stringResource(R.string.acc_notification_row_format, appLabel, payload.title.orEmpty(), formattedTime, statusLabel)
    val selectedState = stringResource(if (isSelected) R.string.state_selected else R.string.state_not_selected)

    val shape = MaterialTheme.shapes.small
    val background = if (isSelected) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.surfaceContainerLow

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .clip(shape)
            .background(background, shape)
            .then(
                if (isSelected) Modifier.border(1.dp, MaterialTheme.colorScheme.primary, shape) else Modifier
            )
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = rowLabel
                selected = isSelected
                stateDescription = selectedState
            }
            .padding(spacing.itemGap),
        horizontalArrangement = Arrangement.spacedBy(spacing.itemGap),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppIcon(
            icon = appInfo?.icon,
            fallbackLabel = appLabel,
            size = 40.dp
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.microGap)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.compactPadding)) {
                Text(
                    text = appLabel,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = formattedTime,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            if (!payload.title.isNullOrBlank()) {
                Text(
                    payload.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!payload.text.isNullOrBlank()) {
                Text(
                    payload.text,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (entry.status.isPending || !entry.status.isSuccess) {
                Spacer(Modifier.width(spacing.microGap))
                StatusBadge(status = entry.status)
            }
        }
        // Happy path stays quiet: a single tinted check instead of a badge on every row.
        if (entry.status.isSuccess && !entry.status.isPending) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = colors.success,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

/**
 * Compact, high-contrast badge that surfaces *why* a forward failed without a tap.
 * The reason is truncated to one line here; the inspector still holds the full log.
 */
@Composable
private fun StatusBadge(status: ForwardingStatus, modifier: Modifier = Modifier) {
    val muxColors = MaterialTheme.muxColors
    val container = if (status.isPending) muxColors.warningContainer else MaterialTheme.colorScheme.errorContainer
    val content = if (status.isPending) muxColors.onWarningContainer else MaterialTheme.colorScheme.onErrorContainer
    val icon = if (status.isPending) Icons.Rounded.Schedule else Icons.Rounded.Error

    val reason = status.errorMessage?.trim()?.takeIf { it.isNotEmpty() }
    val label = when {
        status.isPending -> stringResource(R.string.badge_sending)
        status.statusCode != null -> stringResource(R.string.badge_failed_with_code, status.statusCode)
        else -> stringResource(R.string.badge_failed)
    }
    val badgeText = if (!status.isPending && reason != null) "$label · $reason" else label

    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.extraSmall,
        color = container,
        contentColor = content
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.microGap),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(13.dp))
            Text(
                text = badgeText,
                style = MaterialTheme.typography.labelSmall,
                color = content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun statusText(status: ForwardingStatus): Int = when {
    status.isPending -> R.string.forwarding_status_pending
    status.isSuccess -> R.string.forwarding_status_success
    else -> R.string.forwarding_status_failed
}

private fun statusVisual(status: ForwardingStatus, success: Color, error: Color, warning: Color): Pair<ImageVector, Color> = when {
    status.isPending -> Icons.Rounded.Schedule to warning
    status.isSuccess -> Icons.Rounded.CheckCircle to success
    else -> Icons.Rounded.Error to error
}

@Composable
private fun FastNotificationInspectorPane(
    entry: NotificationLogEntry?,
    selectedJson: String?,
    isResending: Boolean,
    onAction: (FastNotificationAction) -> Unit,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val spacing = MaterialTheme.spacing
    Column(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        if (entry == null) {
            Box(Modifier.fillMaxSize().padding(spacing.contentPadding), contentAlignment = Alignment.Center) {
                Text(
                    stringResource(R.string.select_notification_prompt),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            val payload = entry.payload
            // No IME padding here: MainScreen owns the sole application/consumption.
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(spacing.screenMargin),
                verticalArrangement = Arrangement.spacedBy(spacing.sectionGap)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.acc_back))
                    }
                    Spacer(Modifier.width(spacing.iconGap))
                    Text(stringResource(R.string.inspector_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                }
                InspectorSection {
                    // The package name lives here — the list now leads with the app name.
                    Text(payload.appName ?: payload.packageName, style = MaterialTheme.typography.titleLarge)
                    InspectorText(stringResource(R.string.package_format, payload.packageName), monospace = true)
                    InspectorText(stringResource(R.string.id_format, payload.id), monospace = true)
                    InspectorText(stringResource(R.string.posted_at_format, payload.timestampIso))
                    payload.channelId?.let { InspectorText(stringResource(R.string.channel_id_format, it)) }
                }
                InspectorSection {
                    val none = stringResource(R.string.none_placeholder)
                    Text(stringResource(R.string.message_details), style = MaterialTheme.typography.titleSmall)
                    InspectorText(stringResource(R.string.title_format, payload.title ?: none))
                    InspectorText(stringResource(R.string.text_format, payload.text ?: none))
                    if (!payload.subText.isNullOrBlank()) InspectorText(stringResource(R.string.subtext_format, payload.subText))
                    if (!payload.bigText.isNullOrBlank()) InspectorText(stringResource(R.string.bigtext_format, payload.bigText))
                }
                ForwardingStatusCard(entry.status)
                val resendLabel = stringResource(if (isResending) R.string.device_state_sending else R.string.resend_payload)
                Button(
                    onClick = { onAction(FastNotificationAction.ResendNotification(payload.id)) },
                    enabled = !isResending,
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = resendLabel }
                ) {
                    if (isResending) {
                        CircularProgressIndicator(Modifier.size(18.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                    } else Icon(Icons.Rounded.Refresh, contentDescription = null)
                    Spacer(Modifier.width(spacing.iconGap))
                    Text(resendLabel)
                }
                RawJsonPayload(json = selectedJson ?: payload.toString())
            }
        }
    }
}

@Composable
private fun InspectorSection(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow, MaterialTheme.shapes.medium).padding(MaterialTheme.spacing.contentPadding),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.compactPadding)
    ) { content() }
}

@Composable
private fun InspectorText(text: String, monospace: Boolean = false) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun ForwardingStatusCard(status: ForwardingStatus) {
    val muxColors = MaterialTheme.muxColors
    val container = when {
        status.isPending -> muxColors.warningContainer
        status.isSuccess -> muxColors.successContainer
        else -> MaterialTheme.colorScheme.errorContainer
    }
    val content = when {
        status.isPending -> muxColors.onWarningContainer
        status.isSuccess -> muxColors.onSuccessContainer
        else -> MaterialTheme.colorScheme.onErrorContainer
    }
    val (icon, tint) = statusVisual(status, muxColors.success, MaterialTheme.colorScheme.error, muxColors.warning)
    Column(
        modifier = Modifier.fillMaxWidth().background(container, MaterialTheme.shapes.medium).padding(MaterialTheme.spacing.contentPadding),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.compactPadding)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.iconGap), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = tint)
            Text(stringResource(statusText(status)), style = MaterialTheme.typography.titleSmall, color = content)
        }
        status.statusCode?.let {
            Text(stringResource(R.string.forwarding_status_code_format, it), style = MaterialTheme.typography.bodySmall, color = content)
        }
        if (!status.errorMessage.isNullOrBlank()) {
            Text(stringResource(R.string.error_format, status.errorMessage), style = MaterialTheme.typography.bodyMedium, color = content)
        }
    }
}

private fun previewEntry(id: String = "sample_123", status: ForwardingStatus = ForwardingStatus(isSuccess = true)) = NotificationLogEntry(
    payload = NotificationPayload(
        id = id, packageName = "com.whatsapp", appName = "WhatsApp", title = "John Doe",
        text = "Hey, are you coming to the meeting? This longer message tests wrapping in the inspector and ellipsis in the list.",
        postTime = 1_756_288_800_000L, timestampIso = "2026-08-27T10:00:00Z", channelId = "messages"
    ), status = status
)

@Preview(name = "Inspector compact large font", showBackground = true, widthDp = 360, heightDp = 900, fontScale = 1.5f)
@Preview(name = "Inspector expanded", showBackground = true, widthDp = 900, heightDp = 700)
@Composable
private fun FastNotificationInspectorPanePreview() {
    MuxTheme(dynamicColor = false) {
        FastNotificationInspectorPane(previewEntry(), null, false, {}, {})
    }
}

@Preview(name = "List compact large font", showBackground = true, widthDp = 360, heightDp = 800, fontScale = 1.5f)
@Preview(name = "List expanded", showBackground = true, widthDp = 900, heightDp = 700)
@Composable
private fun FastNotificationListPanePreview() {
    MuxTheme(dynamicColor = false) {
        FastNotificationListPane(
            logList = listOf(
                previewEntry(),
                previewEntry("sample_456", ForwardingStatus.pending()),
                previewEntry("sample_789", ForwardingStatus(isSuccess = false, statusCode = 502, errorMessage = "Bad Gateway")),
                previewEntry("sample_999", ForwardingStatus(isSuccess = false, errorMessage = "Connection refused"))
            ),
            header = FastListenerHeader(true, true, "http://192.168.1.100:8080/api/pushes"),
            searchQuery = "", statusFilter = NotificationStatusFilter.ALL, selectedId = "sample_123", onAction = {}
        )
    }
}

@Preview(name = "Empty compact large font", showBackground = true, widthDp = 360, heightDp = 700, fontScale = 1.5f)
@Composable
private fun FastNotificationEmptyPreview() {
    MuxTheme(dynamicColor = false) {
        FastNotificationListPane(emptyList(), FastListenerHeader(), "meeting", NotificationStatusFilter.SUCCESS, null, {})
    }
}

@Preview(name = "List dark", showBackground = true, widthDp = 400, heightDp = 800, backgroundColor = 0xFF101415)
@Composable
private fun FastNotificationListDarkPreview() {
    MuxTheme(darkTheme = true, dynamicColor = false) {
        FastNotificationListPane(
            logList = listOf(
                previewEntry(),
                previewEntry("sample_456", ForwardingStatus.pending()),
                previewEntry("sample_789", ForwardingStatus(isSuccess = false, statusCode = 502, errorMessage = "Bad Gateway")),
                previewEntry("sample_999", ForwardingStatus(isSuccess = false, errorMessage = "Connection refused"))
            ),
            header = FastListenerHeader(true, true, "http://192.168.1.100:8080/api/pushes"),
            searchQuery = "", statusFilter = NotificationStatusFilter.ALL, selectedId = "sample_123", onAction = {}
        )
    }
}
