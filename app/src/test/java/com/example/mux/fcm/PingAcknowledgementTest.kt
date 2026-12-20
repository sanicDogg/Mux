package com.example.mux.fcm

import com.example.mux.data.forwarder.ConnectionProbe
import com.example.mux.data.forwarder.DataForwarder
import com.example.mux.data.forwarder.ForwardingException
import com.example.mux.ui.FakeDataForwarder
import com.example.mux.ui.FakeSettingsRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * A `ping` must prove it reached the device, which means the POST has to land on the configured
 * endpoint and its outcome must map onto a retry decision the worker can act on.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PingAcknowledgementTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    private lateinit var dataForwarder: FakeDataForwarder
    private lateinit var settingsRepository: FakeSettingsRepository

    @Before
    fun setUp() {
        dataForwarder = FakeDataForwarder()
        settingsRepository = FakeSettingsRepository()
    }

    private fun acknowledgement(forwarder: DataForwarder = dataForwarder) = PingAcknowledgement(
        dataForwarder = forwarder,
        settingsRepository = settingsRepository,
        deviceInfo = { DeviceInfo(model = "Google Pixel 8", sdkInt = 35) },
        clock = { 1_756_288_800_000L },
    )

    // --- endpoint derivation -------------------------------------------------------------

    @Test
    fun testEndpointReplacesThePushesSuffix() {
        // Mirrors tokenSyncEndpoint, so one setting serves both derived paths.
        assertEquals(
            "http://host:8080/api/command/ack",
            commandAckEndpoint("http://host:8080/api/pushes"),
        )
    }

    @Test
    fun testEndpointAppendsToABareApiBase() {
        assertEquals(
            "http://host:8080/api/command/ack",
            commandAckEndpoint("http://host:8080/api"),
        )
    }

    @Test
    fun testEndpointAnchorsOnTheApiRootForTheNotificationChannelDefault() {
        // The notification channel's default URL is /api/notifications, so appending blindly
        // would have produced /api/notifications/command/ack.
        assertEquals(
            "http://host:8080/api/command/ack",
            commandAckEndpoint("http://host:8080/api/notifications"),
        )
    }

    @Test
    fun testEndpointDoesNotMistakeAnApiHostForTheApiSegment() {
        // "api.example.com" is a host, not the /api path segment, so nothing is anchored on and
        // the documented fallback keeps the whole configured base.
        assertEquals(
            "http://api.example.com:8080/pushes/command/ack",
            commandAckEndpoint("http://api.example.com:8080/pushes"),
        )
    }

    @Test
    fun testEndpointToleratesTrailingSlashesAndWhitespace() {
        assertEquals(
            "http://host:8080/api/command/ack",
            commandAckEndpoint("  http://host:8080/api/pushes/  "),
        )
    }

    @Test
    fun testBlankUrlStaysBlankSoTheForwarderReportsIt() {
        // KtorDataForwarder rejects a non-http endpoint, which maps to Rejected, not a retry.
        assertEquals("", commandAckEndpoint("   "))
    }

    // --- payload -------------------------------------------------------------------------

    @Test
    fun testPayloadCarriesTheCommandAndDeviceFields() = runTest(testDispatcher) {
        acknowledgement().send()

        val body = Json.parseToJsonElement(dataForwarder.lastPayloadSent!!).jsonObject
        assertEquals("PING_ACK", body["type"]?.jsonPrimitive?.content)
        assertEquals("ping", body["command"]?.jsonPrimitive?.content)
        assertEquals("Google Pixel 8", body["deviceModel"]?.jsonPrimitive?.content)
        assertEquals(35, body["sdkInt"]?.jsonPrimitive?.content?.toInt())
        assertEquals(1_756_288_800_000L, body["acknowledgedAt"]?.jsonPrimitive?.content?.toLong())
    }

    @Test
    fun testPayloadSendsToTheDerivedEndpointNotTheRawSetting() = runTest(testDispatcher) {
        acknowledgement().send()

        assertEquals(
            "http://127.0.0.1:8080/api/command/ack",
            dataForwarder.lastEndpointUrl,
        )
    }

    // --- outcome mapping -----------------------------------------------------------------

    @Test
    fun testSuccessIsFinal() = runTest(testDispatcher) {
        dataForwarder.shouldSucceed = true

        val outcome = acknowledgement().send()

        assertTrue("a 2xx needs no retry", outcome is ServerCommandResult.Done)
    }

    @Test
    fun testTransportFailureIsRetried() = runTest(testDispatcher) {
        // FakeDataForwarder fails with a plain Exception, which is not a permanent failure.
        dataForwarder.shouldSucceed = false

        val outcome = acknowledgement().send()

        assertTrue(
            "no HTTP answer yet, so another attempt may work",
            outcome is ServerCommandResult.TransientFailure,
        )
    }

    @Test
    fun testClientErrorIsRejectedRatherThanRetried() = runTest(testDispatcher) {
        val outcome = acknowledgement(forwarder = FailingForwarder(
            ForwardingException.HttpFailure(statusCode = 404, reasonPhrase = "Not Found"),
        )).send()

        assertTrue(
            "a 404 will never succeed, so it must not burn the retry budget",
            outcome is ServerCommandResult.Rejected,
        )
    }

    @Test
    fun testTimeoutIsRetried() = runTest(testDispatcher) {
        val outcome = acknowledgement(forwarder = FailingForwarder(
            ForwardingException.Timeout(),
        )).send()

        assertTrue("a timeout may clear on the next attempt",
            outcome is ServerCommandResult.TransientFailure)
    }

    /** Minimal [DataForwarder] whose only forwarding call fails with [error]. */
    private class FailingForwarder(private val error: Throwable) : DataForwarder {
        override suspend fun forwardNotification(payload: String): Result<Unit> =
            Result.failure(error)

        override suspend fun forwardDataToEndpoint(
            payload: String,
            endpointUrl: String,
        ): Result<Unit> = Result.failure(error)

        override suspend fun forwardDeviceState(payload: String): Result<Unit> =
            Result.failure(error)

        override suspend fun testConnection(endpointUrl: String): Result<ConnectionProbe> =
            Result.failure(error)
    }
}
