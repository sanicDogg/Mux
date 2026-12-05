package com.example.mux

import com.example.mux.data.forwarder.ForwardingException
import com.example.mux.data.forwarder.KtorDataForwarder
import com.example.mux.data.forwarder.toForwardingStatus
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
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

    private fun forwarderRespondingWith(status: HttpStatusCode): KtorDataForwarder {
        val mockEngine = MockEngine { _ -> respond("{}", status) }
        return KtorDataForwarder(customClient = HttpClient(mockEngine))
    }
}
