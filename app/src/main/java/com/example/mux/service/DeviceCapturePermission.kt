package com.example.mux.service

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/**
 * Runtime permissions behind the optional device-state captures exposed in Settings.
 *
 * The mapping is defined once because three call sites must agree on it:
 * * the Settings switch that asks for the grant,
 * * [com.example.mux.data.collector.DeviceStateProvider], which degrades gracefully when the
 *   grant is missing, and
 * * the `ON_RESUME` reconciliation that turns a toggle back off after the user revokes the
 *   permission in system settings.
 */
enum class DeviceCapturePermission {

    /**
     * Reading a connected Bluetooth device's name needs `BLUETOOTH_CONNECT` from Android 12.
     * Older releases have no such runtime permission, which is why the capture auto-enables there.
     */
    BLUETOOTH_MEDIA,

    /** Cellular radio access technology is gated by `READ_PHONE_STATE` on every supported API. */
    CELLULAR_TECHNOLOGY;

    /**
     * The permission that must be held before the capture may run, or `null` when this OS
     * version has no gate at all.
     *
     * Takes `sdkInt` explicitly so the API 31 cutoff can be unit tested on the JVM instead of
     * only on a device.
     */
    @SuppressLint("InlinedApi")
    fun requiredPermission(sdkInt: Int = Build.VERSION.SDK_INT): String? = when (this) {
        BLUETOOTH_MEDIA ->
            if (sdkInt >= Build.VERSION_CODES.S) Manifest.permission.BLUETOOTH_CONNECT else null

        CELLULAR_TECHNOLOGY -> Manifest.permission.READ_PHONE_STATE
    }

    /**
     * `true` when the capture may run right now.
     *
     * Re-read on every call rather than cached: the user can revoke the permission from system
     * settings while the app is alive, and a switch that stays "on" while the payload silently
     * drops the value is much harder to diagnose than one that flips itself back off.
     */
    fun isGranted(context: Context): Boolean {
        val permission = requiredPermission() ?: return true
        return ContextCompat.checkSelfPermission(
            context,
            permission,
        ) == PackageManager.PERMISSION_GRANTED
    }
}
