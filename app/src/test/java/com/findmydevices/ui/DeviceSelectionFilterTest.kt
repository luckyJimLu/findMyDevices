package com.findmydevices.ui

import com.findmydevices.core.model.ScannedBleDevice
import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceSelectionFilterTest {
    private fun item(
        mac: String,
        displayName: String,
        hasKnownName: Boolean,
        isHistory: Boolean = false,
        matchesProfile: Boolean = false,
    ) = ScannedBleDevice(
        macAddress = mac,
        displayName = displayName,
        rssi = -65,
        matchesActiveProfile = matchesProfile,
        isSystemPairedHistory = isHistory,
        historySourceLabel = if (isHistory) "系统已配对" else null,
        lastSeenMs = 1_000L,
        hasKnownName = hasKnownName,
    )

    @Test
    fun filterSelectableDevices_hidesUnnamedNonProfileNonHistoryDevicesWhenDisabled() {
        val pairedUnknownName = item("AA:00:00:00:00:01", "已配对设备", hasKnownName = false, isHistory = true)
        val profileUuidUnnamed = item("AA:00:00:00:00:02", "未知 BLE 设备", hasKnownName = false, matchesProfile = true)
        val namedOrdinary = item("AA:00:00:00:00:03", "Living Room TV", hasKnownName = true)
        val pureUnnamed = item("AA:00:00:00:00:04", "未知 BLE 设备", hasKnownName = false)

        val all = listOf(pairedUnknownName, profileUuidUnnamed, namedOrdinary, pureUnnamed)

        assertEquals(
            listOf(pairedUnknownName, profileUuidUnnamed, namedOrdinary),
            filterSelectableDevices(all, showUnnamed = false),
        )
        assertEquals(all, filterSelectableDevices(all, showUnnamed = true))
    }
}
