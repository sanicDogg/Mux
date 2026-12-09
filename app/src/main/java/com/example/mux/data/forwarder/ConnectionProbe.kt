package com.example.mux.data.forwarder

/**
 * Outcome of a payload-free reachability probe against an endpoint.
 *
 * A probe is a *transport* check with the HTTP result attached: reaching the server at all is a
 * successful probe, even when it answers 404 or 502. [statusCode] and [latencyMs] are carried so
 * the UI can say `Reachable • 200 OK (45 ms)` instead of a bare yes/no.
 *
 * @param statusCode the HTTP status the endpoint answered with.
 * @param reasonPhrase the server's reason phrase, e.g. `OK` or `Bad Gateway`.
 * @param latencyMs wall-clock round trip of the probe request, in milliseconds.
 */
data class ConnectionProbe(
    val statusCode: Int,
    val reasonPhrase: String,
    val latencyMs: Long,
) {
    /** True only for 2xx: the server not only answered, it accepted the call. */
    val isSuccess: Boolean get() = statusCode in HTTP_SUCCESS_RANGE

    private companion object {
        val HTTP_SUCCESS_RANGE = 200..299
    }
}
