package com.findmydevices.bluetooth

import com.findmydevices.core.model.DeviceProfiles
import com.findmydevices.core.model.HistoricalBleDevice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemBluetoothHistoryHelperTest {
    @Test
    fun mergeHistoryCandidates_keepsAllDevicesWithBleCapabilityAudioAndBondedPriority() {
        val bonded = listOf(
            HistoryCandidate("aa:bb:cc:dd:ee:01", "Fitbit Air", isBleCapable = true),
            HistoryCandidate("11:22:33:44:55:66", "Powerbeats Wireless", isBleCapable = false, isConnectedAudioOutput = true),
        )
        val connectedGatt = listOf(
            HistoryCandidate("AA:BB:CC:DD:EE:01", "Fitbit Air", isBleCapable = true),
            HistoryCandidate("aa:bb:cc:dd:ee:02", "Selfie", isBleCapable = true),
            HistoryCandidate("99:88:77:66:55:44", null, isBleCapable = true),
        )

        val merged = mergeHistoryCandidates(
            bonded = bonded,
            connectedGatt = connectedGatt,
            profile = DeviceProfiles.Fitbit,
        )

        assertEquals(
            listOf(
                HistoricalBleDevice(
                    macAddress = "AA:BB:CC:DD:EE:01",
                    name = "Fitbit Air",
                    sourceLabel = "系统已配对",
                    matchesActiveProfile = true,
                    isBleCapable = true,
                    isConnectedAudioOutput = false,
                ),
                HistoricalBleDevice(
                    macAddress = "11:22:33:44:55:66",
                    name = "Powerbeats Wireless",
                    sourceLabel = "系统已配对",
                    matchesActiveProfile = false,
                    isBleCapable = false,
                    isConnectedAudioOutput = true,
                ),
                HistoricalBleDevice(
                    macAddress = "AA:BB:CC:DD:EE:02",
                    name = "Selfie",
                    sourceLabel = "后台已连接",
                    matchesActiveProfile = false,
                    isBleCapable = true,
                    isConnectedAudioOutput = false,
                ),
                HistoricalBleDevice(
                    macAddress = "99:88:77:66:55:44",
                    name = "已配对设备",
                    sourceLabel = "后台已连接",
                    matchesActiveProfile = false,
                    isBleCapable = true,
                    isConnectedAudioOutput = false,
                ),
            ),
            merged,
        )
    }

    @Test
    fun isMatchingConnectedAudioOutput_matchesNormalizedMacOrBlankAddressNameFallback() {
        assertTrue(
            isMatchingConnectedAudioOutput(
                macAddress = "04:88:e2:de:a8:35",
                deviceName = "Powerbeats Wireless",
                connectedAudioMacs = setOf("04:88:E2:DE:A8:35"),
                fallbackConnectedAudioNames = emptySet(),
            ),
        )
        assertTrue(
            isMatchingConnectedAudioOutput(
                macAddress = "04:88:e2:de:a8:35",
                deviceName = " Powerbeats Wireless ",
                connectedAudioMacs = emptySet(),
                fallbackConnectedAudioNames = setOf("powerbeats wireless"),
            ),
        )
        assertFalse(
            isMatchingConnectedAudioOutput(
                macAddress = "10:71:FA:80:9B:9A",
                deviceName = "一加 11",
                connectedAudioMacs = setOf("04:88:E2:DE:A8:35"),
                fallbackConnectedAudioNames = setOf("powerbeats wireless"),
            ),
        )
    }
}
