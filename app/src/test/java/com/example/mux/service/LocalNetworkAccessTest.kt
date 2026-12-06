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

}
