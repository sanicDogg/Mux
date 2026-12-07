package com.example.mux.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The all-files-access gate decides whether the server exposes real shared storage or the
 * app-private fallback, so the SDK cutoff has to be exact: too early and the banner nags every
 * user on a release that has no such toggle; too late and the user is left serving an empty tree
 * with nothing explaining why.
 *
 * [SharedStorageAccess.isGranted] itself reads `Environment.isExternalStorageManager()` and needs a
 * device, so only the pure cutoff is covered here.
 */
class SharedStorageAccessTest {

    @Test
    fun `all-files access is not required below Android 11`() {
        listOf(24, 26, 28, 29).forEach { sdk ->
            assertFalse(
                "SDK $sdk predates MANAGE_EXTERNAL_STORAGE",
                SharedStorageAccess.requiresPermission(sdk),
            )
        }
    }

    @Test
    fun `all-files access is required from Android 11`() {
        listOf(30, 33, 34, 35, 37).forEach { sdk ->
            assertTrue(
                "SDK $sdk must offer the All files access toggle",
                SharedStorageAccess.requiresPermission(sdk),
            )
        }
    }
}
