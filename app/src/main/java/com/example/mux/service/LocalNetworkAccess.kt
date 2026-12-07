package com.example.mux.service

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.content.edit

/**
 * Single source of truth for whether this app may accept connections from the local network.
 *
 * Local Network Protections gate every local network socket operation — including *accepting*
 * an inbound TCP connection — behind [PERMISSION]. An app that lacks the grant does not get a
 * `RST`; the inbound SYN is silently dropped, so an SFTP client hangs on
 * `Connecting to <ip> port 2022.` forever instead of failing fast.
 *
 * The permission only exists from Android 17 (API level 37), and only apps targeting that level
 * are enforced. Below the cutoff this object always reports "granted" so the gate never blocks a
 * device that cannot be gated in the first place.
 */
object LocalNetworkAccess {

    /**
     * `Manifest.permission.ACCESS_LOCAL_NETWORK`, spelled out because the framework constant
     * only exists in the API 37 stubs and cannot be referenced from a `minSdk 24` code path.
     */
    const val PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"

    /** The API level that introduced [PERMISSION]. */
    internal const val API_ACCESS_LOCAL_NETWORK = 37

    /** Private store remembering whether the runtime dialog was ever launched. */
    private const val PREFERENCES_NAME = "local_network_access"

    private const val KEY_HAS_REQUESTED = "has_requested"

    /** `true` when the inbound-local-network gate exists at all on this OS version. */
    fun isPermissionRequired(): Boolean = requiresPermission(Build.VERSION.SDK_INT)

    /** Pure form of [isPermissionRequired], so the cutoff can be unit tested without a device. */
    fun requiresPermission(sdkInt: Int): Boolean = sdkInt >= API_ACCESS_LOCAL_NETWORK

    /**
     * Returns `true` when local network access is usable: either the platform has no such gate,
     * or [PERMISSION] is currently granted.
     *
     * Re-read on every call — the user can revoke the permission from Settings at any time, and
     * an inbound server that is silently unreachable is much harder to diagnose than a refused
     * start.
     */
    fun isGranted(context: Context): Boolean {
        if (!isPermissionRequired()) return true
        return ContextCompat.checkSelfPermission(
            context,
            PERMISSION,
        ) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * Chooses between re-opening the runtime dialog and sending the user to the app's system
     * settings page.
     *
     * `shouldShowRequestPermissionRationale` returns `false` in two very different situations:
     * *before* the first request, and after the user permanently denied the permission ("Don't
     * ask again", or a second denial on most OEM builds). [hasRequested] is what separates them —
     * without it a permanent denial would look like a first ask, the dialog would never appear,
     * and the banner's button would look broken.
     *
     * Pure so both branches can be covered by a JVM test instead of a device.
     */
    internal fun shouldOpenAppSettings(hasRequested: Boolean, shouldShowRationale: Boolean): Boolean =
        hasRequested && !shouldShowRationale

    /**
     * Whether this app has ever launched the [PERMISSION] dialog.
     *
     * Persisted rather than held in memory so a permanent denial survives process death: the
     * banner must keep routing the user to Settings on the next cold start instead of firing a
     * dialog the system silently suppresses.
     */
    fun hasRequestedPermission(context: Context): Boolean = runCatching {
        preferences(context).getBoolean(KEY_HAS_REQUESTED, false)
    }.getOrDefault(false)

    /**
     * Records that the dialog is about to be shown. Called *before* the launch so a denial that
     * never reaches the result callback still flips the banner onto the Settings path.
     */
    fun markPermissionRequested(context: Context) {
        runCatching {
            preferences(context).edit { putBoolean(KEY_HAS_REQUESTED, true) }
        }
    }

    /**
     * Opens the system page where the user can enable "Nearby devices" for this app.
     *
     * The app-scoped details page is used rather than the permission-group page because the
     * latter is not implemented consistently across OEM builds; the details page always exists.
     *
     * @return `true` when a settings screen was launched.
     */
    fun openAppPermissionSettings(context: Context): Boolean {
        if (!isPermissionRequired()) return false

        return runCatching {
            context.startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", context.packageName, null),
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.isSuccess
    }

    private fun preferences(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
}
