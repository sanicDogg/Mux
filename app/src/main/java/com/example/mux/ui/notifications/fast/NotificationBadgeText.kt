package com.example.mux.ui.notifications.fast

import com.example.mux.data.model.ForwardingStatus

/**
 * Builds the one-line badge text for a failed forward, keeping the informative part
 * first so a narrow row truncates the trailing detail rather than the diagnosis.
 *
 * Two shapes, chosen by whether the server actually answered:
 *  - HTTP failure → `HTTP 502 · Bad Gateway`. The code leads, so even a clipped badge
 *    still reports the status. Degenerates to `HTTP 502` when the server sent no reason
 *    phrase (or one that just repeats the code).
 *  - Transport failure → `Connection refused`, `Timeout`, `Network I/O error`. The
 *    `errorMessage` already carries a short label from
 *    [com.example.mux.data.forwarder.ForwardingException]; any legacy `Failed · `
 *    prefix is stripped so the badge never restates what the icon already says. The
 *    target URL is gone too — it is permanently visible in the listener status card.
 *
 * Pure and side-effect free so it can be unit tested without a Compose host.
 */
internal fun failedBadgeText(status: ForwardingStatus, fallback: String): String {
    val code = status.statusCode
    val reason = status.errorMessage?.trim()?.takeIf { it.isNotEmpty() }

    if (code != null) {
        return if (reason == null || reason.equals("HTTP $code", ignoreCase = true)) {
            "HTTP $code"
        } else {
            // Strip a reason that already leads with the code, e.g. "HTTP 502: Bad Gateway".
            val cleaned = reason.removePrefix("HTTP $code").trim().removePrefix(":").trim()
            if (cleaned.isEmpty()) "HTTP $code" else "HTTP $code · $cleaned"
        }
    }

    return reason
        ?.removePrefix("Failed · ")
        ?.removePrefix("Failed: ")
        ?: fallback
}
