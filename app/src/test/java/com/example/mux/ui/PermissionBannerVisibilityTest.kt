package com.example.mux.ui

import com.example.mux.ui.components.shouldShowPermissionBanner
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for [shouldShowPermissionBanner]: the red "Notification Listener Access Required"
 * banner must only appear when interception is enabled *and* listener access is missing.
 * Both the Settings and Notifications screens share this rule, so a regression here
 * would resurface the banner on both.
 */
class PermissionBannerVisibilityTest {

    @Test
    fun grantedPermissionNeverShowsBanner() {
        assertFalse(
            shouldShowPermissionBanner(
                isNotificationListenerGranted = true,
                isNotificationForwardingEnabled = true
            )
        )
        assertFalse(
            shouldShowPermissionBanner(
                isNotificationListenerGranted = true,
                isNotificationForwardingEnabled = false
            )
        )
    }

    @Test
    fun missingPermissionWithInterceptionEnabledShowsBanner() {
        assertTrue(
            shouldShowPermissionBanner(
                isNotificationListenerGranted = false,
                isNotificationForwardingEnabled = true
            )
        )
    }

    @Test
    fun missingPermissionWithInterceptionDisabledHidesBanner() {
        assertFalse(
            shouldShowPermissionBanner(
                isNotificationListenerGranted = false,
                isNotificationForwardingEnabled = false
            )
        )
    }

    @Test
    fun togglingInterceptionOffHidesBannerImmediately() {
        // Simulates the user flipping "Notification Interception" off while access is missing.
        var isForwardingEnabled = true
        assertTrue(
            shouldShowPermissionBanner(
                isNotificationListenerGranted = false,
                isNotificationForwardingEnabled = isForwardingEnabled
            )
        )

        isForwardingEnabled = false
        assertFalse(
            shouldShowPermissionBanner(
                isNotificationListenerGranted = false,
                isNotificationForwardingEnabled = isForwardingEnabled
            )
        )
    }
}
