package com.example.mux.data.forwarder

import com.example.mux.data.repository.SettingsRepository
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.head
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.IOException

/**
 * Implementation of [DataForwarder] using Ktor HTTP Client.
 * Handles non-blocking execution, HTTP content negotiation with kotlinx.serialization JSON,
 * connection timeouts, and returning clean [Result] success/failure states.
 */
class KtorDataForwarder(
    private val settingsRepository: SettingsRepository? = null,
    private val customClient: HttpClient? = null
) : DataForwarder {

    val client: HttpClient by lazy {
        customClient ?: HttpClient(CIO) {
            install(ContentNegotiation) {
                json(Json {
                    ignoreUnknownKeys = true
                    prettyPrint = true
                    encodeDefaults = true
                    isLenient = true
                })
            }
            install(HttpTimeout) {
                requestTimeoutMillis = 15_000
                connectTimeoutMillis = 10_000
                socketTimeoutMillis = 15_000
            }
        }
    }

    override suspend fun forwardNotification(payload: String): Result<Unit> {
        val targetUrl = settingsRepository?.getServerUrl() ?: DEFAULT_FALLBACK_URL
        return forwardDataToEndpoint(payload, targetUrl)
    }

    override suspend fun forwardDeviceState(payload: String): Result<Unit> {
        val targetUrl = settingsRepository?.getDeviceStateUrl() ?: DEFAULT_DEVICE_STATE_URL
        return forwardDataToEndpoint(payload, targetUrl)
    }

    override suspend fun forwardDataToEndpoint(payload: String, endpointUrl: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val url = normalizedEndpoint(endpointUrl)
                ?: return@withContext Result.failure(
                    ForwardingException.InvalidEndpoint(endpointUrl)
                )

            mapNetworkFailures {
                val response: HttpResponse = client.post(url) {
                    contentType(ContentType.Application.Json)
                    setBody(payload)
                    applyApiKeyHeader()
                }
                // Typed so the UI can show `HTTP 502 · Bad Gateway` without parsing text.
                response.toResult()
            }
        }

    override suspend fun testConnection(endpointUrl: String): Result<ConnectionProbe> =
        withContext(Dispatchers.IO) {
            val url = normalizedEndpoint(endpointUrl)
                ?: return@withContext Result.failure(
                    ForwardingException.InvalidEndpoint(endpointUrl)
                )

            mapNetworkFailures {
                val startedAt = System.nanoTime()
                val response = client.head(url) { applyApiKeyHeader() }
                val elapsedMs = (System.nanoTime() - startedAt) / 1_000_000

                Result.success(
                    ConnectionProbe(
                        statusCode = response.status.value,
                        reasonPhrase = response.status.description,
                        latencyMs = elapsedMs
                    )
                )
            }
        }

    /** The API key is a server-wide credential, so probes authenticate like forwards do. */
    private suspend fun HttpRequestBuilder.applyApiKeyHeader() {
        val apiKey = settingsRepository?.getApiKey()
        if (!apiKey.isNullOrBlank()) {
            header("X-Api-Key", apiKey)
        }
    }

    private fun HttpResponse.toResult(): Result<Unit> =
        if (status.isSuccess()) {
            Result.success(Unit)
        } else {
            Result.failure(
                ForwardingException.HttpFailure(
                    statusCode = status.value,
                    reasonPhrase = status.description
                )
            )
        }

    /**
     * Maps transport-level failures onto the typed [ForwardingException] hierarchy.
     * Cancellation is rethrown so a cancelled coroutine is never reported as a network error.
     */
    private suspend fun <T> mapNetworkFailures(
        block: suspend () -> Result<T>
    ): Result<T> = try {
        block()
    } catch (e: io.ktor.client.plugins.HttpRequestTimeoutException) {
        Result.failure(ForwardingException.Timeout(e))
    } catch (e: java.net.SocketTimeoutException) {
        Result.failure(ForwardingException.Timeout(e))
    } catch (e: java.net.ConnectException) {
        Result.failure(ForwardingException.ConnectionRefused(e))
    } catch (e: IOException) {
        Result.failure(ForwardingException.Network(e))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Result.failure(ForwardingException.Unexpected(e))
    }

    /** Returns the trimmed URL when it is a usable http(s) endpoint, otherwise null. */
    private fun normalizedEndpoint(endpointUrl: String): String? {
        val url = endpointUrl.trim()
        val isHttp = url.startsWith("http://") || url.startsWith("https://")
        return url.takeIf { it.isNotBlank() && isHttp }
    }

    fun close() {
        if (customClient == null) {
            client.close()
        }
    }

    companion object {
        const val DEFAULT_FALLBACK_URL = "http://192.168.1.100:8080/api/pushes"
        const val DEFAULT_DEVICE_STATE_URL = "http://192.168.1.100:8080/api/device-state"
    }
}
