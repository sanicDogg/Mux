package com.example.mux.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The local network gate decides whether the SFTP server may start, so the SDK cutoff has to be
 * exact: enforcing it too early would block every user on an older release, and enforcing it too
 * late would let the server bind on Android 17 while the platform silently drops inbound SYNs.
 */
class LocalNetworkAccessTest {

    @Test
    fun `local network gate is not required below Android 17`() {
        listOf(24, 29, 33, 34, 35, 36).forEach { sdk ->
            assertFalse(
                "SDK $sdk predates the ACCESS_LOCAL_NETWORK permission",
                LocalNetworkAccess.requiresPermission(sdk),
            )
        }
    }

    @Test
    fun `local network gate is required from Android 17`() {
        listOf(37, 38, 40).forEach { sdk ->
            assertTrue(
                "SDK $sdk must enforce ACCESS_LOCAL_NETWORK",
                LocalNetworkAccess.requiresPermission(sdk),
            )
        }
    }

    @Test
    fun `first ask launches the runtime dialog instead of settings`() {
        // Never requested and no rationale: this is the ordinary first launch, not a denial.
        assertFalse(
            LocalNetworkAccess.shouldOpenAppSettings(
                hasRequested = false,
                shouldShowRationale = false,
            )
        )
    }

    @Test
    fun `soft denial keeps launching the runtime dialog`() {
        // Still requesting and the system is willing to explain itself: ask again.
        assertFalse(
            LocalNetworkAccess.shouldOpenAppSettings(
                hasRequested = true,
                shouldShowRationale = true,
            )
        )
    }

    @Test
    fun `permanent denial routes to app settings`() {
        // Requested before, and the platform no longer offers a rationale: "Don't ask again".
        // Launching the dialog here would be a silent no-op, which reads as a broken button.
        assertTrue(
            LocalNetworkAccess.shouldOpenAppSettings(
                hasRequested = true,
                shouldShowRationale = false,
            )
        )
    }
}
