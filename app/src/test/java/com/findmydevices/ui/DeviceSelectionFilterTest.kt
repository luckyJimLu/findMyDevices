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
        isBleCapable: Boolean = true,
        rssi: Int? = -65,
    ) = ScannedBleDevice(
        macAddress = mac,
        displayName = displayName,
        rssi = rssi,
        matchesActiveProfile = matchesProfile,
        isSystemPairedHistory = isHistory,
        historySourceLabel = if (isHistory) "系统已配对" else null,
        lastSeenMs = 1_000L,
        hasKnownName = hasKnownName,
        isBleCapable = isBleCapable,
    )

    @Test
    fun filterSelectableDevices_hidesUnnamedNonProfileNonHistoryDevicesWhenDisabled() {
        val pairedUnknownName = item("AA:00:00:00:00:01", "已配对设备", hasKnownName = false, isHistory = true)
        val profileUuidUnnamed = item("AA:00:00:00:00:02", "未知 BLE 设备", hasKnownName = false, matchesProfile = true)
        val namedOrdinary = item("AA:00:00:00:00:03", "Living Room TV", hasKnownName = true)
        val classicPaired = item("04:88:E2:DE:A8:35", "Powerbeats Wireless", hasKnownName = true, isHistory = true, isBleCapable = false, rssi = null)
        val pureUnnamed = item("AA:00:00:00:00:04", "未知 BLE 设备", hasKnownName = false)

        val all = listOf(pairedUnknownName, profileUuidUnnamed, namedOrdinary, classicPaired, pureUnnamed)

        assertEquals(
            listOf(pairedUnknownName, profileUuidUnnamed, namedOrdinary, classicPaired),
            filterSelectableDevices(all, showUnnamed = false),
        )
        assertEquals(all, filterSelectableDevices(all, showUnnamed = true))
    }

    @Test
    fun formatDeviceStatusText_formatsClassicConnectedAndRssiStates() {
        assertEquals(
            "",
            formatDeviceStatusText(item("04:88:E2:DE:A8:35", "Powerbeats Wireless", hasKnownName = true, isHistory = true, isBleCapable = false, rssi = null)),
        )
        assertEquals(
            "已连接",
            formatDeviceStatusText(item("2A:07:98:4D:36:F1", "Selfie", hasKnownName = true, isHistory = true, isBleCapable = true, rssi = null)),
        )
        assertEquals(
            "-62 dBm",
            formatDeviceStatusText(item("AA:BB:CC:DD:EE:FF", "Fitbit Air", hasKnownName = true, isBleCapable = true, rssi = -62)),
        )
    }

    @Test
    fun buildDeviceSubtitle_onlyShowsMacSuffixForDuplicatesOrUnnamedDevices() {
        val uniqueNamed = item("10:71:FA:80:9B:9A", "一加 11", hasKnownName = true)
        val duplicateNamed = item("70:86:CE:5D:4B:70", "midea", hasKnownName = true)
        val unnamed = item("AA:BB:CC:DD:EE:FF", "未知 BLE 设备", hasKnownName = false)
        val matched = item("AA:BB:CC:DD:EE:11", "Fitbit Air", hasKnownName = true, matchesProfile = true)
        val classicDisconnected = item("04:88:E2:DE:A8:35", "Powerbeats Wireless", hasKnownName = true, isHistory = true, isBleCapable = false, rssi = null)

        assertEquals(null, buildDeviceSubtitle(uniqueNamed, "Fitbit", hasDuplicateName = false))
        assertEquals("4B:70", buildDeviceSubtitle(duplicateNamed, "Fitbit", hasDuplicateName = true))
        assertEquals("EE:FF", buildDeviceSubtitle(unnamed, "Fitbit", hasDuplicateName = false))
        assertEquals("Fitbit", buildDeviceSubtitle(matched, "Fitbit", hasDuplicateName = false))
        assertEquals("未连接音频", buildDeviceSubtitle(classicDisconnected, "Fitbit", hasDuplicateName = false))
    }
}
