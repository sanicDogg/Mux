package com.example.mux.ui

import com.example.mux.data.model.ForwardingStatus
import com.example.mux.ui.notifications.fast.failedBadgeText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * Tests for [failedBadgeText]: the badge must lead with the informative part so a
 * clipped one-line badge never hides the diagnosis.
 */
class NotificationBadgeTextTest {

    private val fallback = "Failed"

    private fun failed(statusCode: Int? = null, errorMessage: String? = null) =
        ForwardingStatus(isSuccess = false, statusCode = statusCode, errorMessage = errorMessage)

    @Test
    fun httpCodeWithReasonLeadsWithCode() {
        assertEquals("HTTP 502 · Bad Gateway", failedBadgeText(failed(502, "Bad Gateway"), fallback))
    }

    @Test
    fun httpCodeWithoutReasonShowsCodeOnly() {
        assertEquals("HTTP 404", failedBadgeText(failed(404), fallback))
    }

    @Test
    fun reasonRepeatingTheCodeIsNotDuplicated() {
        // Older entries stored "HTTP 502" as the message.
        assertEquals("HTTP 502", failedBadgeText(failed(502, "HTTP 502"), fallback))
        // And some stored "HTTP 502: Bad Gateway".
        assertEquals(
            "HTTP 502 · Bad Gateway",
            failedBadgeText(failed(502, "HTTP 502: Bad Gateway"), fallback)
        )
    }

    @Test
    fun transportErrorHasNoCodeAndKeepsShortLabel() {
        assertEquals("Connection refused", failedBadgeText(failed(errorMessage = "Connection refused"), fallback))
        assertEquals("Timeout", failedBadgeText(failed(errorMessage = "Timeout"), fallback))
    }

    @Test
    fun legacyFailedPrefixIsStripped() {
        assertEquals("Timeout", failedBadgeText(failed(errorMessage = "Failed · Timeout"), fallback))
        assertEquals("Timeout", failedBadgeText(failed(errorMessage = "Failed: Timeout"), fallback))
    }

    @Test
    fun blankOrMissingMessageFallsBack() {
        assertEquals(fallback, failedBadgeText(failed(errorMessage = null), fallback))
        assertEquals(fallback, failedBadgeText(failed(errorMessage = "   "), fallback))
    }

    @Test
    fun reasonIsTrimmed() {
        assertEquals("HTTP 500 · Server Error", failedBadgeText(failed(500, "  Server Error  "), fallback))
    }

    @Test
    fun badgeNeverContainsTargetUrl() {
        // Transport labels are built by ForwardingException without the URL; this guards
        // the invariant that a badge stays short enough to fit one line.
        listOf(
            "Timeout",
            "Connection refused",
            "Network I/O error: software caused connection abort"
        ).forEach { message ->
            val text = failedBadgeText(failed(errorMessage = message), fallback)
            assertEquals(message, text)
            assertFalse(text.contains("http://"))
            assertFalse(text.contains("https://"))
        }
    }
}
