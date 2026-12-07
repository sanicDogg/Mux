package com.example.mux.ui

import com.example.mux.ui.components.shouldShowNotificationAccessBanner
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for [shouldShowNotificationAccessBanner]: the red "Notification Listener Access Required"
 * banner must only appear when interception is enabled *and* listener access is missing.
 * Both the Settings and Notifications screens share this rule, so a regression here
 * would resurface the banner on both.
 */
class NotificationAccessBannerVisibilityTest {

    @Test
    fun grantedPermissionNeverShowsBanner() {
        assertFalse(
            shouldShowNotificationAccessBanner(
                isNotificationListenerGranted = true,
                isNotificationForwardingEnabled = true
            )
        )
        assertFalse(
            shouldShowNotificationAccessBanner(
                isNotificationListenerGranted = true,
                isNotificationForwardingEnabled = false
            )
        )
    }

    @Test
    fun missingPermissionWithInterceptionEnabledShowsBanner() {
        assertTrue(
            shouldShowNotificationAccessBanner(
                isNotificationListenerGranted = false,
                isNotificationForwardingEnabled = true
            )
        )
    }

    @Test
    fun missingPermissionWithInterceptionDisabledHidesBanner() {
        assertFalse(
            shouldShowNotificationAccessBanner(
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
            shouldShowNotificationAccessBanner(
                isNotificationListenerGranted = false,
                isNotificationForwardingEnabled = isForwardingEnabled
            )
        )

        isForwardingEnabled = false
        assertFalse(
            shouldShowNotificationAccessBanner(
                isNotificationListenerGranted = false,
                isNotificationForwardingEnabled = isForwardingEnabled
            )
        )
    }
}
