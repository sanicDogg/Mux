package com.example.mux.service

import android.content.Context
import android.provider.Settings

/**
 * Single source of truth for whether the user has granted this app Notification access.
 *
 * The grant lives in a system Settings screen, so nothing invalidates it for us: callers are
 * expected to re-read it whenever the app is resumed. Keeping the platform lookup in one place
 * prevents the UI from drifting out of sync with two independently cached copies of the flag.
 */
object NotificationAccess {

    private const val ENABLED_LISTENERS = "enabled_notification_listeners"

    /**
     * Returns whether this app currently appears in the list of enabled notification listeners.
     */
    fun isGranted(context: Context): Boolean {
        val enabledListeners = Settings.Secure.getString(
            context.contentResolver,
            ENABLED_LISTENERS
        )
        return isPackageEnabled(enabledListeners, context.packageName)
    }

    /**
     * Parses the raw `enabled_notification_listeners` value, a colon separated list of
     * `package/class` component names, and reports whether [packageName] is present.
     *
     * Components are compared by exact package name rather than by substring, so a package such
     * as `com.example.mux` is not considered granted merely because `com.example.mux.debug` or
     * `com.example.mux.two` is enabled.
     */
    fun isPackageEnabled(enabledListeners: String?, packageName: String): Boolean {
        if (enabledListeners.isNullOrBlank() || packageName.isEmpty()) return false
        return enabledListeners
            .split(':')
            .any { component -> component.trim().substringBefore('/') == packageName }
    }
}
