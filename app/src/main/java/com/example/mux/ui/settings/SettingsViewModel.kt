package com.example.mux.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.mux.MuxApplication
import com.example.mux.data.forwarder.ConnectionProbe
import com.example.mux.data.forwarder.DataForwarder
import com.example.mux.data.repository.SettingsRepository
import com.example.mux.fcm.SyncOutcome
import com.example.mux.fcm.syncFcmToken
import com.example.mux.service.DeviceCapturePermission
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface EndpointTestState {
    data object Idle : EndpointTestState
    data object Testing : EndpointTestState

    /** The server answered. [probe] carries the status code and latency shown in the UI. */
    data class Reachable(
        val endpointUrl: String,
        val probe: ConnectionProbe,
    ) : EndpointTestState

    /** The server could not be reached at all: DNS, TLS, refused, timeout or an invalid URL. */
    data class Unreachable(
        val endpointUrl: String,
        val message: String?,
    ) : EndpointTestState
}

data class SettingsUiState(
    val serverUrl: String = "",
    val apiKey: String = "",
    val isNotificationForwardingEnabled: Boolean = true,
    val deviceStateUrl: String = "",
    val isDeviceStateForwardingEnabled: Boolean = true,
    val isClipboardCaptureEnabled: Boolean = false,
    val isBluetoothMediaCaptureEnabled: Boolean = false,
    val isCellularTechnologyCaptureEnabled: Boolean = false,
    val packageRules: List<String> = emptyList(),
    val isBlacklistMode: Boolean = true,
    val isSmsForwardingEnabled: Boolean = false,
    val isCallLogForwardingEnabled: Boolean = false,
    val notificationEndpointTest: EndpointTestState = EndpointTestState.Idle,
    val deviceStateEndpointTest: EndpointTestState = EndpointTestState.Idle,
    val isFcmTokenSending: Boolean = false,
    val hasUnsavedChanges: Boolean = false,
    val statusMessage: String? = null
)

private data class RepoSettings(
    val serverUrl: String,
    val apiKey: String,
    val isNotificationForwardingEnabled: Boolean,
    val deviceStateUrl: String,
    val isDeviceStateForwardingEnabled: Boolean,
    val isClipboardCaptureEnabled: Boolean,
    val isBluetoothMediaCaptureEnabled: Boolean,
    val isCellularTechnologyCaptureEnabled: Boolean
)

private data class LocalRuleSettings(
    val packageRules: List<String>,
    val isBlacklistMode: Boolean,
    val isSmsForwardingEnabled: Boolean,
    val isCallLogForwardingEnabled: Boolean,
    val statusMessage: String?
)

private data class EndpointTestSettings(
    val notificationEndpoint: EndpointTestState,
    val deviceStateEndpoint: EndpointTestState
)

private data class EndpointDrafts(
    val serverUrl: String,
    val apiKey: String,
    val deviceStateUrl: String
)

private data class TransientFlags(
    val statusMessage: String?,
    val isSendingFcmToken: Boolean
)

class SettingsViewModel(
    private val settingsRepository: SettingsRepository,
    private val dataForwarder: DataForwarder,
    private val app: () -> MuxApplication = { MuxApplication.instance },
) : ViewModel() {

    private val _packageRules = MutableStateFlow<List<String>>(
        listOf("com.android.systemui", "com.google.android.gms")
    )
    private val _isBlacklistMode = MutableStateFlow(true)
    private val _isSmsForwardingEnabled = MutableStateFlow(false)
    private val _isCallLogForwardingEnabled = MutableStateFlow(false)
    private val _notificationEndpointTest = MutableStateFlow<EndpointTestState>(EndpointTestState.Idle)
    private val _deviceStateEndpointTest = MutableStateFlow<EndpointTestState>(EndpointTestState.Idle)
    private val _drafts = MutableStateFlow<EndpointDrafts?>(null)
    private val _statusMessage = MutableStateFlow<String?>(null)
    private val _isSendingFcmToken = MutableStateFlow(false)

    /** Incremented per probe so a superseded probe cannot publish a stale verdict. */
    private var notificationProbeId = 0
    private var deviceStateProbeId = 0

    private val repoSettingsFlow = combine(
        combine(
            settingsRepository.serverUrl,
            settingsRepository.apiKey,
            settingsRepository.isNotificationForwardingEnabled
        ) { url, key, enabled -> Triple(url, key, enabled) },
        settingsRepository.deviceStateUrl,
        settingsRepository.isDeviceStateForwardingEnabled
    ) { base, deviceStateUrl, deviceStateEnabled ->
        Triple(base, deviceStateUrl, deviceStateEnabled)
    }.combine(
        combine(
            settingsRepository.isClipboardCaptureEnabled,
            settingsRepository.isBluetoothMediaCaptureEnabled,
            settingsRepository.isCellularTechnologyCaptureEnabled
        ) { clipboard, bluetooth, cellular -> Triple(clipboard, bluetooth, cellular) }
    ) { deviceState, captures ->
        RepoSettings(
            serverUrl = deviceState.first.first,
            apiKey = deviceState.first.second,
            isNotificationForwardingEnabled = deviceState.first.third,
            deviceStateUrl = deviceState.second,
            isDeviceStateForwardingEnabled = deviceState.third,
            isClipboardCaptureEnabled = captures.first,
            isBluetoothMediaCaptureEnabled = captures.second,
            isCellularTechnologyCaptureEnabled = captures.third
        )
    }

    private val localSettingsFlow = combine(
        _packageRules,
        _isBlacklistMode,
        _isSmsForwardingEnabled,
        _isCallLogForwardingEnabled
    ) { rules, isBlacklist, sms, callLog ->
        LocalRuleSettings(
            packageRules = rules,
            isBlacklistMode = isBlacklist,
            isSmsForwardingEnabled = sms,
            isCallLogForwardingEnabled = callLog,
            statusMessage = _statusMessage.value
        )
    }

    private val endpointTestFlow = combine(
        _notificationEndpointTest,
        _deviceStateEndpointTest
    ) { notification, deviceState ->
        EndpointTestSettings(
            notificationEndpoint = notification,
            deviceStateEndpoint = deviceState
        )
    }

    private val transientFlow = combine(
        _statusMessage,
        _isSendingFcmToken
    ) { msg, isSendingToken ->
        TransientFlags(statusMessage = msg, isSendingFcmToken = isSendingToken)
    }

    val uiState: StateFlow<SettingsUiState> = combine(
        repoSettingsFlow,
        localSettingsFlow,
        endpointTestFlow,
        _drafts,
        transientFlow
    ) { repo, local, endpointTests, drafts, transient ->
        SettingsUiState(
            serverUrl = repo.serverUrl,
            apiKey = repo.apiKey,
            isNotificationForwardingEnabled = repo.isNotificationForwardingEnabled,
            deviceStateUrl = repo.deviceStateUrl,
            isDeviceStateForwardingEnabled = repo.isDeviceStateForwardingEnabled,
            isClipboardCaptureEnabled = repo.isClipboardCaptureEnabled,
            isBluetoothMediaCaptureEnabled = repo.isBluetoothMediaCaptureEnabled,
            isCellularTechnologyCaptureEnabled = repo.isCellularTechnologyCaptureEnabled,
            packageRules = local.packageRules,
            isBlacklistMode = local.isBlacklistMode,
            isSmsForwardingEnabled = local.isSmsForwardingEnabled,
            isCallLogForwardingEnabled = local.isCallLogForwardingEnabled,
            notificationEndpointTest = endpointTests.notificationEndpoint,
            deviceStateEndpointTest = endpointTests.deviceStateEndpoint,
            isFcmTokenSending = transient.isSendingFcmToken,
            hasUnsavedChanges = drafts != null && (
                drafts.serverUrl != repo.serverUrl ||
                    drafts.apiKey != repo.apiKey ||
                    drafts.deviceStateUrl != repo.deviceStateUrl
                ),
            statusMessage = transient.statusMessage
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = SettingsUiState()
    )

    fun setServerUrl(url: String) {
        viewModelScope.launch {
            settingsRepository.setServerUrl(url)
            _statusMessage.value = "Server URL updated."
        }
    }

    fun setApiKey(key: String) {
        viewModelScope.launch {
            settingsRepository.setApiKey(key)
            _statusMessage.value = "API Key / Header Token updated."
        }
    }

    fun onDraftsChanged(serverUrl: String, apiKey: String, deviceStateUrl: String) {
        _drafts.update { current ->
            if (current != null &&
                current.serverUrl == serverUrl &&
                current.apiKey == apiKey &&
                current.deviceStateUrl == deviceStateUrl
            ) {
                current
            } else {
                EndpointDrafts(serverUrl, apiKey, deviceStateUrl)
            }
        }
    }

    fun saveEndpointDrafts() {
        val drafts = _drafts.value ?: return
        viewModelScope.launch {
            settingsRepository.setServerUrl(drafts.serverUrl)
            settingsRepository.setApiKey(drafts.apiKey)
            settingsRepository.setDeviceStateUrl(drafts.deviceStateUrl)
            _statusMessage.value = "Endpoints saved."
        }
    }

    fun setNotificationForwardingEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setNotificationForwardingEnabled(enabled)
            _statusMessage.value = if (enabled) "Notification forwarding enabled." else "Notification forwarding disabled."
        }
    }

    fun setDeviceStateUrl(url: String) {
        viewModelScope.launch {
            settingsRepository.setDeviceStateUrl(url)
            _statusMessage.value = "Device-state endpoint updated."
        }
    }

    fun setDeviceStateForwardingEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setDeviceStateForwardingEnabled(enabled)
            _statusMessage.value = if (enabled) "Device-state forwarding enabled." else "Device-state forwarding disabled."
        }
    }

    fun setClipboardCaptureEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setClipboardCaptureEnabled(enabled)
            _statusMessage.value = if (enabled) "Clipboard capture enabled." else "Clipboard capture disabled."
        }
    }


    fun setBluetoothMediaCaptureEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setBluetoothMediaCaptureEnabled(enabled)
            _statusMessage.value =
                if (enabled) "Bluetooth media capture enabled." else "Bluetooth media capture disabled."
        }
    }

    fun setCellularTechnologyCaptureEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setCellularTechnologyCaptureEnabled(enabled)
            _statusMessage.value =
                if (enabled) "Cellular technology capture enabled." else "Cellular technology capture disabled."
        }
    }

    /**
     * Reconciles both permission-gated toggles with the live system state.
     *
     * Called on every `ON_RESUME`: a user who revokes `BLUETOOTH_CONNECT` or `READ_PHONE_STATE`
     * from system settings would otherwise come back to a switch that reads "on" while the
     * payload silently omits the value. Persisting the correction keeps DataStore and the UI in
     * agreement, so the next capture and the next cold start both start from the truth.
     *
     * @param isGranted resolves the current grant state per capability; injected so the
     *   reconciliation is unit-testable without an Android device.
     */
    fun syncPermissionGatedToggles(
        isGranted: (DeviceCapturePermission) -> Boolean,
    ) {
        viewModelScope.launch {
            val current = uiState.value
            if (current.isBluetoothMediaCaptureEnabled &&
                !isGranted(DeviceCapturePermission.BLUETOOTH_MEDIA)
            ) {
                settingsRepository.setBluetoothMediaCaptureEnabled(false)
                _statusMessage.value = "Bluetooth media capture turned off: permission revoked."
            }
            if (current.isCellularTechnologyCaptureEnabled &&
                !isGranted(DeviceCapturePermission.CELLULAR_TECHNOLOGY)
            ) {
                settingsRepository.setCellularTechnologyCaptureEnabled(false)
                _statusMessage.value = "Cellular technology capture turned off: permission revoked."
            }
        }
    }

    fun reportPermissionDenied(capability: DeviceCapturePermission) {
        _statusMessage.value = when (capability) {
            DeviceCapturePermission.BLUETOOTH_MEDIA ->
                "Bluetooth media capture needs the Nearby devices permission."

            DeviceCapturePermission.CELLULAR_TECHNOLOGY ->
                "Cellular technology capture needs the Phone permission."
        }
    }

    fun addPackageRule(packageName: String) {
        val trimmed = packageName.trim()
        if (trimmed.isBlank()) return
        _packageRules.update { current ->
            if (current.contains(trimmed)) current else current + trimmed
        }
        _statusMessage.value = "Package '$trimmed' added to rule list."
    }

    fun removePackageRule(packageName: String) {
        _packageRules.update { current ->
            current.filterNot { it == packageName }
        }
        _statusMessage.value = "Package '$packageName' removed from rule list."
    }

    fun setPackageRuleMode(isBlacklist: Boolean) {
        _isBlacklistMode.value = isBlacklist
        _statusMessage.value = if (isBlacklist) "Set to Blacklist mode." else "Set to Whitelist mode."
    }

    fun toggleSmsForwarding(enabled: Boolean) {
        _isSmsForwardingEnabled.value = enabled
        _statusMessage.value = if (enabled) "SMS Forwarding enabled (Modular Placeholder)." else "SMS Forwarding disabled."
    }

    fun toggleCallLogForwarding(enabled: Boolean) {
        _isCallLogForwardingEnabled.value = enabled
        _statusMessage.value = if (enabled) "Call Log Forwarding enabled (Modular Placeholder)." else "Call Log Forwarding disabled."
    }

    fun testNotificationEndpoint(url: String) {
        notificationProbeId++
        runEndpointTest(
            url = url,
            state = _notificationEndpointTest,
            isCurrentProbe = { notificationProbeId },
            probeId = notificationProbeId
        )
    }

    fun testDeviceStateEndpoint(url: String) {
        deviceStateProbeId++
        runEndpointTest(
            url = url,
            state = _deviceStateEndpointTest,
            isCurrentProbe = { deviceStateProbeId },
            probeId = deviceStateProbeId
        )
    }

    private fun runEndpointTest(
        url: String,
        state: MutableStateFlow<EndpointTestState>,
        isCurrentProbe: () -> Int,
        probeId: Int,
    ) {
        val trimmed = url.trim()
        state.value = EndpointTestState.Testing

        viewModelScope.launch {
            val result = dataForwarder.testConnection(trimmed)
            if (probeId != isCurrentProbe()) return@launch

            state.value = result.fold(
                onSuccess = { probe ->
                    EndpointTestState.Reachable(trimmed, probe)
                },
                onFailure = { error ->
                    EndpointTestState.Unreachable(trimmed, error.message)
                }
            )
        }
    }

    /**
     * Sends the current registration token immediately, bypassing the fingerprint
     * dedupe, so the user can verify a freshly saved endpoint or credential.
     */
    fun sendFcmTokenNow() {
        if (_isSendingFcmToken.value) return
        _isSendingFcmToken.value = true

        viewModelScope.launch {
            val message = try {
                when (val outcome = app().syncFcmToken(force = true)) {
                    SyncOutcome.Synced -> "FCM token sent."
                    SyncOutcome.AlreadySynced -> "FCM token already up to date."
                    SyncOutcome.NoToken -> "No FCM token yet; it will be sent once issued."
                    is SyncOutcome.Failed ->
                        "Token send failed: ${outcome.error.message ?: "unknown error"}"
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                "Token send failed: ${error.message ?: "unknown error"}"
            } finally {
                _isSendingFcmToken.value = false
            }
            _statusMessage.value = message
        }
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    class Factory(private val app: MuxApplication = MuxApplication.instance) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SettingsViewModel(
                settingsRepository = app.settingsRepository,
                dataForwarder = app.dataForwarder,
                app = { app }
            ) as T
        }
    }
}
