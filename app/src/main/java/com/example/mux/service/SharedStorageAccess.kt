package com.example.mux.service

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import androidx.core.content.ContextCompat

/**
 * Single source of truth for whether the file server may read the whole of shared storage.
 *
 * Without this grant [com.example.mux.process.rclone.RcloneConfigManager.resolveRootPath] still
 * works, but falls back to the app-private root — and because the probe directory is unreadable,
 * that fallback is indistinguishable from an empty shared folder. This object is what lets the
 * dashboard surface the difference instead of silently serving the wrong tree.
 *
 * The gate is API 30+, where "All files access" replaced the storage runtime permissions. The
 * settings actions only exist from API 30 as well, so they are spelled out as string literals:
 * referencing the framework constants would require `minSdk 30`.
 */
object SharedStorageAccess {

    /**
     * `Manifest.permission.MANAGE_EXTERNAL_STORAGE`, spelled out because the framework constant
     * only exists in the API 30 stubs and cannot be referenced from a `minSdk 24` code path.
     */
    const val PERMISSION = "android.permission.MANAGE_EXTERNAL_STORAGE"

    /** The API level that introduced [PERMISSION]. */
    internal const val API_MANAGE_EXTERNAL_STORAGE = 30

    /** `Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION`, copied as a literal (API 30). */
    private const val ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION =
        "android.settings.MANAGE_APP_ALL_FILES_ACCESS_PERMISSION"

    /** `Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION`, copied as a literal (API 30). */
    private const val ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION =
        "android.settings.MANAGE_ALL_FILES_ACCESS_PERMISSION"

    /** `true` when the OS has an "All files access" toggle at all on this version. */
    fun isPermissionRequired(): Boolean = requiresPermission(Build.VERSION.SDK_INT)

    /** Pure form of [isPermissionRequired], so the cutoff can be unit tested without a device. */
    fun requiresPermission(sdkInt: Int): Boolean = sdkInt >= API_MANAGE_EXTERNAL_STORAGE

    /**
     * `true` when shared storage is fully readable/writable.
     *
     * Re-read on every call: the user can revoke the toggle from Settings while the app is alive,
     * and a server that quietly shrank to the app-private root is much harder to diagnose than a
     * banner that reappeared.
     */
    fun isGranted(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= API_MANAGE_EXTERNAL_STORAGE) {
            Environment.isExternalStorageManager()
        } else {
            // Below API 30 the legacy pair is the gate; it cannot be revoked per-permission, so
            // this only ever reports false when the install predates the manifest entry.
            hasLegacyStoragePermission(context)
        }

    private fun hasLegacyStoragePermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_EXTERNAL_STORAGE,
        ) == PackageManager.PERMISSION_GRANTED

    /**
     * Opens the system screen where the user can grant "All files access" for this app.
     *
     * The app-specific action needs an `ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION` intent
     * carrying this package's URI. Some OEM builds do not implement it, so the whole-settings
     * screen is the fallback rather than a crash.
     *
     * @return `true` when a settings screen was launched.
     */
    fun openPermissionSettings(context: Context): Boolean {
        if (!isPermissionRequired()) return false

        val packageUri = Uri.fromParts("package", context.packageName, null)
        val appSpecific = runCatching {
            context.startActivity(
                Intent(ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, packageUri)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.isSuccess
        if (appSpecific) return true

        return runCatching {
            context.startActivity(
                Intent(ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.isSuccess
    }
}
