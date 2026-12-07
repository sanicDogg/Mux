package com.example.mux.service

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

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
}
