package com.example.mux.data.forwarder

/**
 * Interface for components responsible for forwarding serialized JSON payload strings
 * to remote network endpoints or servers.
 */
interface DataForwarder {
    /**
     * Forwards a raw JSON payload to the configured notification endpoint.
     *
     * @param payload The raw JSON string payload to send.
     * @return [Result.success] if HTTP response status is 2xx, or [Result.failure] with error detail.
     */
    suspend fun forwardNotification(payload: String): Result<Unit>

    /**
     * Forwards a raw JSON payload to a specific target endpoint URL.
     *
     * @param payload The raw JSON string payload to send.
     * @param endpointUrl The specific HTTP/HTTPS URL destination.
     * @return [Result.success] if HTTP response status is 2xx, or [Result.failure] with error detail.
     */
    suspend fun forwardDataToEndpoint(payload: String, endpointUrl: String): Result<Unit>

    /**
     * Forwards a raw JSON payload to the configured device-state channel endpoint.
     *
     * @param payload The raw JSON string payload to send.
     * @return [Result.success] if HTTP response status is 2xx, or [Result.failure] with error detail.
     */
    suspend fun forwardDeviceState(payload: String): Result<Unit>

    /**
     * Probes [endpointUrl] without sending a payload, so the user can verify a URL before
     * trusting it with captured data.
     *
     * Any HTTP response — including 4xx/5xx — proves the endpoint is reachable; only
     * transport-level failures (invalid URL, DNS, TLS, refused connection, timeout) fail. The
     * status code and latency still ride along in [ConnectionProbe] so the UI can show them.
     * This keeps a webhook that rejects probe requests from looking misconfigured.
     *
     * @param endpointUrl The HTTP/HTTPS URL to probe.
     * @return [Result.success] with the measured [ConnectionProbe] once the server answered, or
     *   [Result.failure] with transport error detail.
     */
    suspend fun testConnection(endpointUrl: String): Result<ConnectionProbe>
}
