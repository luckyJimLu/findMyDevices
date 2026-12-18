package com.findmydevices.permissions

import android.Manifest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BlePermissionPolicyTest {
    @Test
    fun api31Plus_requiresScanAndConnectPermissions() {
        assertEquals(
            listOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT,
            ),
            BlePermissionPolicy.requiredRuntimePermissions(sdkInt = 31),
        )
        assertEquals(
            Manifest.permission.BLUETOOTH_SCAN,
            BlePermissionPolicy.scanPermission(sdkInt = 31),
        )
        assertEquals(
            Manifest.permission.BLUETOOTH_CONNECT,
            BlePermissionPolicy.connectPermissionOrNull(sdkInt = 31),
        )
    }

    @Test
    fun api30_requiresFineLocationAndNoConnectRuntimePermission() {
        assertEquals(
            listOf(Manifest.permission.ACCESS_FINE_LOCATION),
            BlePermissionPolicy.requiredRuntimePermissions(sdkInt = 30),
        )
        assertEquals(
            Manifest.permission.ACCESS_FINE_LOCATION,
            BlePermissionPolicy.scanPermission(sdkInt = 30),
        )
        assertNull(BlePermissionPolicy.connectPermissionOrNull(sdkInt = 30))
    }

    @Test
    fun evaluate_handlesApi31AndApi30GrantedSets() {
        assertEquals(
            BlePermissionState.Granted,
            BlePermissionPolicy.evaluate(
                grantedPermissions = setOf(
                    Manifest.permission.BLUETOOTH_SCAN,
                    Manifest.permission.BLUETOOTH_CONNECT,
                ),
                sdkInt = 31,
            ),
        )

        assertEquals(
            BlePermissionState.Missing(listOf(Manifest.permission.BLUETOOTH_CONNECT)),
            BlePermissionPolicy.evaluate(
                grantedPermissions = setOf(Manifest.permission.BLUETOOTH_SCAN),
                sdkInt = 31,
            ),
        )

        assertEquals(
            BlePermissionState.Granted,
            BlePermissionPolicy.evaluate(
                grantedPermissions = setOf(Manifest.permission.ACCESS_FINE_LOCATION),
                sdkInt = 30,
            ),
        )

        assertEquals(
            BlePermissionState.Missing(listOf(Manifest.permission.ACCESS_FINE_LOCATION)),
            BlePermissionPolicy.evaluate(
                grantedPermissions = emptySet(),
                sdkInt = 30,
            ),
        )
    }
}
