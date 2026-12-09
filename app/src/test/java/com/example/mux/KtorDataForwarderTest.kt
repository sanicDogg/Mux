package com.example.mux

import com.example.mux.data.forwarder.ForwardingException
import com.example.mux.data.forwarder.KtorDataForwarder
import com.example.mux.data.forwarder.toForwardingStatus
import com.example.mux.ui.FakeSettingsRepository
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException

@OptIn(ExperimentalCoroutinesApi::class)
class KtorDataForwarderTest {

    @Test
    fun testInvalidUrlReturnsFailure() = runTest {
        val forwarder = KtorDataForwarder()
        val result = forwarder.forwardDataToEndpoint("{}", "invalid-url")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("Invalid target URL") == true)
        forwarder.close()
    }

    @Test
    fun testSuccessfulForwardingWithMockEngine() = runTest {
        val mockEngine = MockEngine { _ ->
            respond(
                content = """{"status":"ok"}""",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json")
            )
        }

        val mockClient = HttpClient(mockEngine) {
            install(ContentNegotiation) {
                json(Json { ignoreUnknownKeys = true })
            }
        }

        val forwarder = KtorDataForwarder(customClient = mockClient)
        val result = forwarder.forwardDataToEndpoint("""{"test":"payload"}""", "http://localhost:8080/api")

        assertTrue(result.isSuccess)
    }

    @Test
    fun testHttpErrorReturnFailure() = runTest {
        val mockEngine = MockEngine { _ ->
            respond(
                content = """{"error":"Internal Server Error"}""",
                status = HttpStatusCode.InternalServerError,
                headers = headersOf(HttpHeaders.ContentType, "application/json")
            )
        }

        val mockClient = HttpClient(mockEngine) {
            install(ContentNegotiation) {
                json(Json { ignoreUnknownKeys = true })
            }
        }

        val forwarder = KtorDataForwarder(customClient = mockClient)
        val result = forwarder.forwardDataToEndpoint("""{"test":"payload"}""", "http://localhost:8080/api")

        assertFalse(result.isSuccess)
        val failure = result.exceptionOrNull()
        assertTrue(failure is ForwardingException.HttpFailure)
        assertEquals(500, (failure as ForwardingException.HttpFailure).statusCode)
    }

    @Test
    fun testBadGatewayExposesStatusCodeAndReason() = runTest {
        val forwarder = forwarderRespondingWith(HttpStatusCode.BadGateway)

        val status = forwarder.forwardDataToEndpoint("{}", "http://localhost:8080/api").toForwardingStatus()

        assertFalse(status.isSuccess)
        assertEquals(502, status.statusCode)
        assertEquals("Bad Gateway", status.errorMessage)
    }

    @Test
    fun testAuthFailureExposesStatusCode() = runTest {
        val forwarder = forwarderRespondingWith(HttpStatusCode.Unauthorized)

        val status = forwarder.forwardDataToEndpoint("{}", "http://localhost:8080/api").toForwardingStatus()

        assertEquals(401, status.statusCode)
        assertEquals("Unauthorized", status.errorMessage)
    }

    @Test
    fun testSuccessMapsToSuccessfulStatus() = runTest {
        val mockEngine = MockEngine { _ -> respond("{}", HttpStatusCode.OK) }
        val forwarder = KtorDataForwarder(customClient = HttpClient(mockEngine))

        val status = forwarder.forwardDataToEndpoint("{}", "http://localhost:8080/api").toForwardingStatus()

        assertTrue(status.isSuccess)
        assertNull(status.statusCode)
        assertNull(status.errorMessage)
    }

    @Test
    fun testConnectionRefusedHasNoStatusCodeAndNoTargetUrl() = runTest {
        val mockEngine = MockEngine { _ -> throw ConnectException("Connection refused") }
        val forwarder = KtorDataForwarder(customClient = HttpClient(mockEngine))

        val status = forwarder.forwardDataToEndpoint("{}", "http://localhost:8080/api")
            .toForwardingStatus()

        assertFalse(status.isSuccess)
        assertNull(status.statusCode)
        // Short label only: no target URL, and no redundant "label: label" repeat.
        assertEquals("Connection refused", status.errorMessage)
        assertFalse(status.errorMessage!!.contains("http://"))
    }

    @Test
    fun testNetworkIoErrorIsReportedWithoutUrl() = runTest {
        val mockEngine = MockEngine { _ -> throw IOException("unexpected end of stream") }
        val forwarder = KtorDataForwarder(customClient = HttpClient(mockEngine))

        val status = forwarder.forwardDataToEndpoint("{}", "http://localhost:8080/api")
            .toForwardingStatus()

        assertNull(status.statusCode)
        assertTrue(status.errorMessage!!.startsWith("Network I/O error"))
        assertFalse(status.errorMessage!!.contains("http://"))
    }

    @Test
    fun testTimeoutIsReported() = runTest {
        val mockEngine = MockEngine { _ -> throw SocketTimeoutException("timeout") }
        val forwarder = KtorDataForwarder(customClient = HttpClient(mockEngine))

        val status = forwarder.forwardDataToEndpoint("{}", "http://localhost:8080/api")
            .toForwardingStatus()

        assertNull(status.statusCode)
        assertTrue(status.errorMessage!!.startsWith("Timeout"))
        assertFalse(status.errorMessage!!.contains("http://"))
    }

    @Test
    fun testConnectionSucceedsOnHeadProbe() = runTest {
        val engine = MockEngine { request ->
            assertEquals(HttpMethod.Head, request.method)
            respond("", HttpStatusCode.NoContent)
        }
        val forwarder = KtorDataForwarder(customClient = HttpClient(engine))

        assertTrue(forwarder.testConnection("http://localhost:8080/api").isSuccess)
    }

    @Test
    fun testConnectionTreatsAnHttpErrorAsReachable() = runTest {
        // A webhook that rejects HEAD is still up; "reachable" is a transport-level verdict.
        // The status code is reported, not turned into a failure.
        val forwarder = forwarderRespondingWith(HttpStatusCode.MethodNotAllowed)

        val probe = forwarder.testConnection("http://localhost:8080/api").getOrNull()

        assertEquals(405, probe?.statusCode)
        assertFalse(probe!!.isSuccess)
    }

    @Test
    fun testConnectionReportsStatusCodeAndLatency() = runTest {
        val forwarder = forwarderRespondingWith(HttpStatusCode.OK)

        val probe = forwarder.testConnection("http://localhost:8080/api").getOrNull()

        assertEquals(200, probe?.statusCode)
        assertEquals("OK", probe?.reasonPhrase)
        assertTrue(probe!!.isSuccess)
        // Wall-clock measurement: only its presence and sanity are asserted, never its value.
        assertTrue(probe.latencyMs >= 0)
    }

    @Test
    fun testConnectionRejectsANonHttpUrl() = runTest {
        val forwarder = KtorDataForwarder()

        val failure = forwarder.testConnection("192.168.1.100:8080").exceptionOrNull()

        assertTrue(failure is ForwardingException.InvalidEndpoint)
        forwarder.close()
    }

    @Test
    fun testConnectionReportsTransportFailuresTyped() = runTest {
        val refusedEngine = MockEngine { _ -> throw ConnectException("Connection refused") }
        val refused = KtorDataForwarder(customClient = HttpClient(refusedEngine))

        val failure = refused.testConnection("http://localhost:8080/api").exceptionOrNull()

        assertTrue(failure is ForwardingException.ConnectionRefused)
        assertEquals("Connection refused", failure?.message)
    }

    @Test
    fun testConnectionSendsTheApiKeyHeader() = runTest {
        val repository = FakeSettingsRepository()
        val engine = MockEngine { request ->
            assertEquals("token123", request.headers["X-Api-Key"])
            respond("", HttpStatusCode.NoContent)
        }
        val forwarder = KtorDataForwarder(
            settingsRepository = repository,
            customClient = HttpClient(engine)
        )

        assertTrue(forwarder.testConnection("http://localhost:8080/api").isSuccess)
    }

    private fun forwarderRespondingWith(status: HttpStatusCode): KtorDataForwarder {
        val mockEngine = MockEngine { _ -> respond("", status) }
        return KtorDataForwarder(customClient = HttpClient(mockEngine))
    }
}
