package com.example.mux.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationAccessTest {

    private val packageName = "com.example.mux"

    @Test
    fun `null or blank listener list is not granted`() {
        assertFalse(NotificationAccess.isPackageEnabled(null, packageName))
        assertFalse(NotificationAccess.isPackageEnabled("", packageName))
        assertFalse(NotificationAccess.isPackageEnabled("   ", packageName))
    }

    @Test
    fun `matching component in single entry is granted`() {
        assertTrue(
            NotificationAccess.isPackageEnabled(
                "com.example.mux/com.example.mux.service.AppNotificationListenerService",
                packageName
            )
        )
    }

    @Test
    fun `matching component in colon separated list is granted`() {
        val enabled = "com.other.app/.Listener:com.example.mux/.MuxListener:com.third.app/.Svc"
        assertTrue(NotificationAccess.isPackageEnabled(enabled, packageName))
    }

    @Test
    fun `package that merely contains the name as a substring is not granted`() {
        // Guards the previous `flat.contains(packageName)` bug: a sibling package such as
        // com.example.mux.debug must not be mistaken for this app.
        val enabled = "com.example.mux.debug/.DebugListener"
        assertFalse(NotificationAccess.isPackageEnabled(enabled, packageName))
    }

    @Test
    fun `prefix-sharing package listed before the real one does not grant`() {
        val enabled = "com.example.mux.two/.Listener:com.example.mux/.Listener"
        assertTrue(NotificationAccess.isPackageEnabled(enabled, packageName))

        val onlyPrefix = "com.example.mux.two/.Listener"
        assertFalse(NotificationAccess.isPackageEnabled(onlyPrefix, packageName))
    }

    @Test
    fun `unrelated packages are not granted`() {
        assertFalse(
            NotificationAccess.isPackageEnabled("com.other.app/.Listener:com.third.app/.Svc", packageName)
        )
    }

    @Test
    fun `empty package name is never granted`() {
        assertFalse(NotificationAccess.isPackageEnabled("com.example.mux/.Listener", ""))
    }

    @Test
    fun `entry without a slash still matches by package`() {
        assertTrue(NotificationAccess.isPackageEnabled(packageName, packageName))
    }
}
