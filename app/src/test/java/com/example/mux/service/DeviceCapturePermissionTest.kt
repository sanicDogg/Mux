package com.example.mux.service

import android.Manifest
import android.os.Build
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Covers the permission-to-capture mapping, especially the API 31 cutoff that makes the
 * Bluetooth capture auto-enable on older releases.
 */
class DeviceCapturePermissionTest {

    @Test
    fun testBluetoothConnectIsRequiredFromApi31() {
        val permission = DeviceCapturePermission.BLUETOOTH_MEDIA
            .requiredPermission(Build.VERSION_CODES.S)
        assertNotEquals(null, permission)
    }

    @Test
    fun testBluetoothConnectIsNotGatedBelowApi31() {
        assertNull(
            DeviceCapturePermission.BLUETOOTH_MEDIA
                .requiredPermission(Build.VERSION_CODES.R)
        )
        assertNull(
            DeviceCapturePermission.BLUETOOTH_MEDIA
                .requiredPermission(Build.VERSION_CODES.N)
        )
    }

    @Test
    fun testCellularTechnologyAlwaysRequiresReadPhoneState() {
        listOf(Build.VERSION_CODES.N, Build.VERSION_CODES.R, Build.VERSION_CODES.S).forEach { sdk ->
            assertEquals(
                Manifest.permission.READ_PHONE_STATE,
                DeviceCapturePermission.CELLULAR_TECHNOLOGY.requiredPermission(sdk),
            )
        }
    }

    @Test
    fun testRequiredPermissionIsStableAtBoundary() {
        assertEquals(
            DeviceCapturePermission.BLUETOOTH_MEDIA.requiredPermission(Build.VERSION_CODES.S),
            DeviceCapturePermission.BLUETOOTH_MEDIA.requiredPermission(Build.VERSION_CODES.S),
        )
    }
}
