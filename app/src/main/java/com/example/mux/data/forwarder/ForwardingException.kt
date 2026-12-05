package com.example.mux.data.forwarder

import com.example.mux.data.model.ForwardingStatus

/**
 * Typed forwarding failures.
 *
 * [Result] alone cannot express *why* a forward failed, so callers used to parse an
 * English message string to recover the HTTP status code. These subclasses carry the
 * machine-readable detail instead, which lets the UI render a precise error badge
 * without string scraping.
 *
 * Messages are deliberately short and free of the target URL: the URL is already shown
 * in the listener status card, and it made one-line list badges truncate. The original
 * cause is preserved for logging and for the inspector.
 */
sealed class ForwardingException(
    message: String,
    cause: Throwable? = null
) : Exception(message, cause) {

    /** The server answered with a non-2xx status. [reasonPhrase] is e.g. "Bad Gateway". */
    class HttpFailure(
        val statusCode: Int,
        val reasonPhrase: String
    ) : ForwardingException(
        if (reasonPhrase.isBlank()) "HTTP $statusCode" else "HTTP $statusCode · $reasonPhrase"
    )

    /** Connect/request/socket timeout — no HTTP response was received. */
    class Timeout(cause: Throwable? = null) :
        ForwardingException(withDetail("Timeout", cause), cause)

    /** The host actively rejected the connection (nothing listening on the port). */
    class ConnectionRefused(cause: Throwable? = null) :
        ForwardingException(withDetail("Connection refused", cause), cause)

    /** DNS failure, TLS error, unreachable network or any other I/O problem. */
    class Network(cause: Throwable? = null) :
        ForwardingException(withDetail("Network I/O error", cause), cause)

    /** The configured endpoint is not a usable http(s) URL. */
    class InvalidEndpoint(endpointUrl: String) : ForwardingException(
        "Invalid target URL: '$endpointUrl'. Must start with http:// or https://"
    )

    /** Anything unexpected — never let a broken forward crash the capture pipeline. */
    class Unexpected(cause: Throwable? = null) :
        ForwardingException(withDetail("Unexpected error", cause), cause)

    private companion object {
        /**
         * Keeps the short label first so a one-line badge never truncates it, and drops
         * the cause detail when it merely restates the label (java.net.ConnectException
         * reports the message "Connection refused", which otherwise renders as the
         * redundant "Connection refused: Connection refused").
         */
        fun withDetail(label: String, cause: Throwable?): String {
            val detail = cause?.message?.trim()?.trimEnd('.').orEmpty()
            return when {
                detail.isEmpty() -> label
                detail.equals(label, ignoreCase = true) -> label
                else -> "$label: $detail"
            }
        }
    }
}

/**
 * Maps a forwarding [Result] onto the log's [ForwardingStatus], preserving the HTTP
 * status code so the UI can render `HTTP 502 · Bad Gateway` without parsing text.
 *
 * For an [ForwardingException.HttpFailure] the error message is reduced to the bare
 * reason phrase (the code lives in [ForwardingStatus.statusCode]); when the server
 * sent no reason phrase the message stays null so the badge can render just `HTTP 502`.
 */
fun Result<Unit>.toForwardingStatus(): ForwardingStatus {
    if (isSuccess) return ForwardingStatus(isSuccess = true)

    val error = exceptionOrNull()
    val httpFailure = error as? ForwardingException.HttpFailure
    return ForwardingStatus(
        isSuccess = false,
        statusCode = httpFailure?.statusCode,
        errorMessage = if (httpFailure != null) {
            httpFailure.reasonPhrase.takeIf { it.isNotBlank() }
        } else {
            error?.message ?: "Unknown error"
        }
    )
}
