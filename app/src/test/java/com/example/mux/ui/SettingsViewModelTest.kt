package com.example.mux.ui

import com.example.mux.data.forwarder.ConnectionProbe
import com.example.mux.service.DeviceCapturePermission
import com.example.mux.ui.settings.EndpointTestState
import com.example.mux.ui.settings.SettingsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var settingsRepository: FakeSettingsRepository
    private lateinit var dataForwarder: FakeDataForwarder
    private lateinit var viewModel: SettingsViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        settingsRepository = FakeSettingsRepository()
        dataForwarder = FakeDataForwarder()
        viewModel = SettingsViewModel(
            settingsRepository = settingsRepository,
            dataForwarder = dataForwarder
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun testInitialState() = runTest(testDispatcher) {
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }
        val state = viewModel.uiState.value
        assertEquals("http://127.0.0.1:8080/api/notifications", state.serverUrl)
        assertEquals("token123", state.apiKey)
        assertTrue(state.isNotificationForwardingEnabled)
        assertTrue(state.isBlacklistMode)
        assertFalse(state.isSmsForwardingEnabled)
        assertFalse(state.isCallLogForwardingEnabled)
        collectJob.cancel()
    }

    @Test
    fun testSetServerUrlAndApiKey() = runTest(testDispatcher) {
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }

        viewModel.setServerUrl("http://10.0.0.1:9090/webhook")
        viewModel.setApiKey("new_api_key_secret")

        val state = viewModel.uiState.value
        assertEquals("http://10.0.0.1:9090/webhook", state.serverUrl)
        assertEquals("new_api_key_secret", state.apiKey)
        assertEquals("http://10.0.0.1:9090/webhook", settingsRepository.getServerUrl())
        assertEquals("new_api_key_secret", settingsRepository.getApiKey())
        collectJob.cancel()
    }

    @Test
    fun testToggleNotificationForwarding() = runTest(testDispatcher) {
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }

        viewModel.setNotificationForwardingEnabled(false)

        val state = viewModel.uiState.value
        assertFalse(state.isNotificationForwardingEnabled)
        assertFalse(settingsRepository.isNotificationForwardingEnabled())
        collectJob.cancel()
    }

    @Test
    fun testPackageRulesManagement() = runTest(testDispatcher) {
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }

        viewModel.addPackageRule("com.test.app")
        assertTrue(viewModel.uiState.value.packageRules.contains("com.test.app"))

        viewModel.setPackageRuleMode(false) // Whitelist mode
        assertFalse(viewModel.uiState.value.isBlacklistMode)

        viewModel.removePackageRule("com.test.app")
        assertFalse(viewModel.uiState.value.packageRules.contains("com.test.app"))
        collectJob.cancel()
    }

    @Test
    fun testSmsAndCallLogPlaceholders() = runTest(testDispatcher) {
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }

        viewModel.toggleSmsForwarding(true)
        viewModel.toggleCallLogForwarding(true)

        val state = viewModel.uiState.value
        assertTrue(state.isSmsForwardingEnabled)
        assertTrue(state.isCallLogForwardingEnabled)
        collectJob.cancel()
    }

    @Test
    fun testPermissionGatedCapturesDefaultOff() = runTest(testDispatcher) {
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }

        val state = viewModel.uiState.value
        assertFalse(state.isBluetoothMediaCaptureEnabled)
        assertFalse(state.isCellularTechnologyCaptureEnabled)
        collectJob.cancel()
    }

    @Test
    fun testEnablingCapturePersists() = runTest(testDispatcher) {
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }

        viewModel.setBluetoothMediaCaptureEnabled(true)
        viewModel.setCellularTechnologyCaptureEnabled(true)

        assertTrue(viewModel.uiState.value.isBluetoothMediaCaptureEnabled)
        assertTrue(viewModel.uiState.value.isCellularTechnologyCaptureEnabled)
        assertTrue(settingsRepository.isBluetoothMediaCaptureEnabled())
        assertTrue(settingsRepository.isCellularTechnologyCaptureEnabled())
        collectJob.cancel()
    }

    @Test
    fun testDisablingCaptureNeedsNoPermission() = runTest(testDispatcher) {
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }
        viewModel.setBluetoothMediaCaptureEnabled(true)
        viewModel.setCellularTechnologyCaptureEnabled(true)

        viewModel.setBluetoothMediaCaptureEnabled(false)
        viewModel.setCellularTechnologyCaptureEnabled(false)

        val state = viewModel.uiState.value
        assertFalse(state.isBluetoothMediaCaptureEnabled)
        assertFalse(state.isCellularTechnologyCaptureEnabled)
        collectJob.cancel()
    }

    @Test
    fun testSyncResetsTogglesWhenPermissionsWereRevoked() = runTest(testDispatcher) {
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }
        viewModel.setBluetoothMediaCaptureEnabled(true)
        viewModel.setCellularTechnologyCaptureEnabled(true)

        // Both grants revoked from system settings while the app was backgrounded.
        viewModel.syncPermissionGatedToggles { false }

        val state = viewModel.uiState.value
        assertFalse(state.isBluetoothMediaCaptureEnabled)
        assertFalse(state.isCellularTechnologyCaptureEnabled)
        assertFalse(settingsRepository.isBluetoothMediaCaptureEnabled())
        assertFalse(settingsRepository.isCellularTechnologyCaptureEnabled())
        collectJob.cancel()
    }

    @Test
    fun testSyncKeepsTogglesWhenPermissionsAreGranted() = runTest(testDispatcher) {
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }
        viewModel.setBluetoothMediaCaptureEnabled(true)
        viewModel.setCellularTechnologyCaptureEnabled(true)

        viewModel.syncPermissionGatedToggles { true }

        val state = viewModel.uiState.value
        assertTrue(state.isBluetoothMediaCaptureEnabled)
        assertTrue(state.isCellularTechnologyCaptureEnabled)
        collectJob.cancel()
    }

    @Test
    fun testSyncResetsOnlyTheCapabilityThatLostItsGrant() = runTest(testDispatcher) {
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }
        viewModel.setBluetoothMediaCaptureEnabled(true)
        viewModel.setCellularTechnologyCaptureEnabled(true)

        viewModel.syncPermissionGatedToggles { capability ->
            capability == DeviceCapturePermission.CELLULAR_TECHNOLOGY
        }

        val state = viewModel.uiState.value
        assertFalse(state.isBluetoothMediaCaptureEnabled)
        assertTrue(state.isCellularTechnologyCaptureEnabled)
        collectJob.cancel()
    }

    @Test
    fun testDeniedRequestNeverEnablesTheToggle() = runTest(testDispatcher) {
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }

        viewModel.reportPermissionDenied(DeviceCapturePermission.BLUETOOTH_MEDIA)

        assertFalse(viewModel.uiState.value.isBluetoothMediaCaptureEnabled)
        assertFalse(settingsRepository.isBluetoothMediaCaptureEnabled())
        collectJob.cancel()
    }

    @Test
    fun testConnectionProbesTheDraftDeviceStateUrl() = runTest(testDispatcher) {
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }
        dataForwarder.connectionTestSucceeds = true

        // A URL the user typed but has not saved yet: the probe must still use it.
        viewModel.testDeviceStateEndpoint("  http://10.0.0.2:9090/api/device-state  ")

        assertEquals(
            listOf("http://10.0.0.2:9090/api/device-state"),
            dataForwarder.testedEndpoints
        )
        assertEquals(
            EndpointTestState.Reachable(
                endpointUrl = "http://10.0.0.2:9090/api/device-state",
                probe = ConnectionProbe(statusCode = 200, reasonPhrase = "OK", latencyMs = 42)
            ),
            viewModel.uiState.value.deviceStateEndpointTest
        )
        collectJob.cancel()
    }

    @Test
    fun testConnectionFailureKeepsTheErrorAndTheProbedUrl() = runTest(testDispatcher) {
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }
        dataForwarder.connectionTestSucceeds = false

        viewModel.testNotificationEndpoint("http://10.0.0.3:8080/api/pushes")

        assertEquals(
            EndpointTestState.Unreachable(
                endpointUrl = "http://10.0.0.3:8080/api/pushes",
                message = "Connection refused"
            ),
            viewModel.uiState.value.notificationEndpointTest
        )
        collectJob.cancel()
    }

    @Test
    fun testTheTwoEndpointProbesAreIndependent() = runTest(testDispatcher) {
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }

        viewModel.testNotificationEndpoint("http://10.0.0.4:8080/api/pushes")

        // Probing notifications must not paint a verdict next to the device-state field.
        assertEquals(EndpointTestState.Idle, viewModel.uiState.value.deviceStateEndpointTest)
        assertEquals(
            "http://10.0.0.4:8080/api/pushes",
            (viewModel.uiState.value.notificationEndpointTest as EndpointTestState.Reachable)
                .endpointUrl
        )
        collectJob.cancel()
    }

    @Test
    fun testASupersededProbeDoesNotOverwriteANewerOne() = runTest(testDispatcher) {
        // A gated forwarder lets the older probe complete *after* the newer one, which is
        // exactly the ordering that used to leave the current URL with a stale verdict.
        val gatedForwarder = GatedDataForwarder()
        val gatedViewModel = SettingsViewModel(
            settingsRepository = settingsRepository,
            dataForwarder = gatedForwarder
        )
        val collectJob = backgroundScope.launch { gatedViewModel.uiState.collect() }

        gatedViewModel.testDeviceStateEndpoint("http://10.0.0.5:8080/api/device-state")
        gatedViewModel.testDeviceStateEndpoint("http://10.0.0.6:8080/api/device-state")

        gatedForwarder.releaseNext() // finishes the newest probe first
        advanceUntilIdle()
        gatedForwarder.releaseNext() // then the superseded one, which must stay silent
        advanceUntilIdle()

        assertEquals(
            "http://10.0.0.6:8080/api/device-state",
            (gatedViewModel.uiState.value.deviceStateEndpointTest as EndpointTestState.Reachable)
                .endpointUrl
        )
        collectJob.cancel()
    }

    @Test
    fun testUnsavedChangesTrackTheDraftsAgainstWhatIsPersisted() = runTest(testDispatcher) {
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }

        // Before the screen reports anything there is nothing to save.
        assertFalse(viewModel.uiState.value.hasUnsavedChanges)

        // Reporting the persisted values back is not a change.
        viewModel.onDraftsChanged(
            serverUrl = settingsRepository.getServerUrl(),
            apiKey = settingsRepository.getApiKey(),
            deviceStateUrl = settingsRepository.getDeviceStateUrl()
        )
        assertFalse(viewModel.uiState.value.hasUnsavedChanges)

        viewModel.onDraftsChanged(
            serverUrl = "http://10.0.0.7:8080/api/pushes",
            apiKey = settingsRepository.getApiKey(),
            deviceStateUrl = settingsRepository.getDeviceStateUrl()
        )
        assertTrue(viewModel.uiState.value.hasUnsavedChanges)
        collectJob.cancel()
    }

    @Test
    fun testGlobalSavePersistsEveryEndpointDraft() = runTest(testDispatcher) {
        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }

        viewModel.onDraftsChanged(
            serverUrl = "http://10.0.0.8:8080/api/pushes",
            apiKey = "new_token",
            deviceStateUrl = "http://10.0.0.8:8080/api/device-state"
        )
        viewModel.saveEndpointDrafts()

        assertEquals("http://10.0.0.8:8080/api/pushes", settingsRepository.getServerUrl())
        assertEquals("new_token", settingsRepository.getApiKey())
        assertEquals(
            "http://10.0.0.8:8080/api/device-state",
            settingsRepository.getDeviceStateUrl()
        )
        // The single save action replaces the three per-field Save buttons, so it must clear
        // the dirty flag in one go.
        assertFalse(viewModel.uiState.value.hasUnsavedChanges)
        collectJob.cancel()
    }
}
