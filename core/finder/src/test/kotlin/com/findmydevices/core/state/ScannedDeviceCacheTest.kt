package com.findmydevices.core.state

import com.findmydevices.core.model.ScannedBleDevice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScannedDeviceCacheTest {
    private fun device(
        mac: String,
        displayName: String = "Dev-$mac",
        rssi: Int?,
        hasKnownName: Boolean = true,
        isHistory: Boolean = false,
        matchesProfile: Boolean = false,
        lastSeenMs: Long = 1_000L,
        isBleCapable: Boolean = true,
        isConnectedAudioOutput: Boolean = false,
    ) = ScannedBleDevice(
        macAddress = mac,
        displayName = displayName,
        rssi = rssi,
        hasKnownName = hasKnownName,
        matchesActiveProfile = matchesProfile,
        isSystemPairedHistory = isHistory,
        historySourceLabel = if (isHistory) "系统已配对" else null,
        lastSeenMs = lastSeenMs,
        isBleCapable = isBleCapable,
        isConnectedAudioOutput = isConnectedAudioOutput,
    )

    @Test
    fun upsertAndPrune_normalizesMacAndEvictsStaleDevices() {
        val cache = ScannedDeviceCache(staleTimeoutMs = 12_000L)

        cache.upsertAndPrune(device("aa:bb:cc:dd:ee:01", rssi = -60, lastSeenMs = 0L), nowMs = 0L)
        cache.upsertAndPrune(device("AA:BB:CC:DD:EE:01", rssi = -55, lastSeenMs = 5_000L), nowMs = 5_000L)
        val afterPrune = cache.upsertAndPrune(
            device("AA:BB:CC:DD:EE:02", rssi = -70, lastSeenMs = 17_001L),
            nowMs = 17_001L,
        )

        assertEquals(1, afterPrune.size)
        assertEquals("AA:BB:CC:DD:EE:02", afterPrune.single().macAddress)
    }

    @Test
    fun upsertAndPrune_sortsHistoryThenProfileThenKnownNameThenFirstSeenOrder() {
        val cache = ScannedDeviceCache()
        cache.upsertAndPrune(
            device("AA:00:00:00:00:05", displayName = "未知 BLE 设备", rssi = -30, hasKnownName = false),
            1_000L,
        )
        cache.upsertAndPrune(
            device("AA:00:00:00:00:04", displayName = "Named BLE", rssi = -90, hasKnownName = true),
            1_000L,
        )
        cache.upsertAndPrune(
            device("AA:00:00:00:00:03", rssi = -80, matchesProfile = true),
            1_000L,
        )
        cache.upsertAndPrune(
            device("AA:00:00:00:00:02", rssi = -90, isHistory = true, matchesProfile = false),
            1_000L,
        )
        val sorted = cache.upsertAndPrune(
            device("AA:00:00:00:00:01", rssi = -95, isHistory = true, matchesProfile = true),
            1_000L,
        )

        assertEquals(
            listOf(
                "AA:00:00:00:00:01",
                "AA:00:00:00:00:02",
                "AA:00:00:00:00:03",
                "AA:00:00:00:00:04",
                "AA:00:00:00:00:05",
            ),
            sorted.map { it.macAddress },
        )
    }

    @Test
    fun rssiFluctuations_doNotChangeDeviceOrder() {
        val cache = ScannedDeviceCache()
        cache.upsertAndPrune(device("AA:00:00:00:00:01", displayName = "Alpha", rssi = -55), 1_000L)
        val initial = cache.upsertAndPrune(device("AA:00:00:00:00:02", displayName = "Beta", rssi = -85), 1_100L)
        assertEquals(listOf("AA:00:00:00:00:01", "AA:00:00:00:00:02"), initial.map { it.macAddress })

        // Beta surges ahead in RSSI and Alpha drops; list order must remain frozen.
        cache.upsertAndPrune(device("AA:00:00:00:00:02", displayName = "Beta", rssi = -40), 1_500L)
        val afterSwing = cache.upsertAndPrune(device("AA:00:00:00:00:01", displayName = "Alpha", rssi = -92), 1_600L)

        assertEquals(listOf("AA:00:00:00:00:01", "AA:00:00:00:00:02"), afterSwing.map { it.macAddress })
        assertEquals(-92, afterSwing[0].rssi)
        assertEquals(-40, afterSwing[1].rssi)
    }

    @Test
    fun stickyMetadata_preservesKnownNameAndProfileWhenLaterPacketIsUnnamed() {
        val cache = ScannedDeviceCache()
        cache.upsertAndPrune(
            device(
                mac = "AA:00:00:00:00:10",
                displayName = "Fitbit Air",
                rssi = -60,
                hasKnownName = true,
                matchesProfile = true,
            ),
            1_000L,
        )

        val updated = cache.upsertAndPrune(
            device(
                mac = "AA:00:00:00:00:10",
                displayName = "未知 BLE 设备",
                rssi = -58,
                hasKnownName = false,
                matchesProfile = false,
            ),
            1_500L,
        )

        val item = updated.single()
        assertEquals("Fitbit Air", item.displayName)
        assertTrue(item.hasKnownName)
        assertTrue(item.matchesActiveProfile)
        assertEquals(-58, item.rssi)
    }

    @Test
    fun seedHistoryDevices_keepsSilentPairedDevicesAndResetsStaleRssiToNullInsteadOfEvicting() {
        val cache = ScannedDeviceCache(staleTimeoutMs = 12_000L)
        val seeded = cache.seedHistoryDevices(
            listOf(
                device(
                    mac = "aa:bb:cc:dd:ee:01",
                    displayName = "Selfie",
                    rssi = -60,
                    isHistory = true,
                    lastSeenMs = 5_000L,
                ),
            ),
        )
        assertEquals(1, seeded.size)
        assertEquals(null, seeded.single().rssi)

        val live = cache.upsertAndPrune(
            device(
                mac = "AA:BB:CC:DD:EE:01",
                displayName = "Selfie",
                rssi = -61,
                isHistory = true,
                lastSeenMs = 1_000L,
            ),
            nowMs = 1_000L,
        )
        assertEquals(-61, live.single().rssi)

        val afterStale = cache.upsertAndPrune(
            device(
                mac = "AA:00:00:00:00:99",
                displayName = "Nearby",
                rssi = -70,
                isHistory = false,
                lastSeenMs = 20_000L,
            ),
            nowMs = 20_000L,
        )
        assertEquals(2, afterStale.size)
        assertEquals("AA:BB:CC:DD:EE:01", afterStale[0].macAddress)
        assertEquals(null, afterStale[0].rssi)
        assertEquals(-70, afterStale[1].rssi)
    }

    @Test
    fun syncHistoryDevices_addsNewUpdatesExistingRemovesUnpairedAndPreservesLiveRssi() {
        val cache = ScannedDeviceCache(staleTimeoutMs = 12_000L)
        val initial = cache.syncHistoryDevices(
            listOf(
                device("AA:00:00:00:00:02", "Classic Beats", rssi = null, isHistory = true, isBleCapable = false, lastSeenMs = 0L),
                device("AA:00:00:00:00:01", "Selfie", rssi = null, isHistory = true, isBleCapable = true, lastSeenMs = 0L),
            ),
        )
        assertEquals(listOf("AA:00:00:00:00:01", "AA:00:00:00:00:02"), initial.map { it.macAddress })

        // Live BLE packet for A and nearby non-history C
        cache.upsertAndPrune(device("AA:00:00:00:00:01", "Selfie", rssi = -58, isHistory = true, lastSeenMs = 1_500L), 1_500L)
        cache.upsertAndPrune(device("AA:00:00:00:00:03", "Nearby BLE", rssi = -70, isHistory = false, lastSeenMs = 1_500L), 1_500L)

        // Refresh history: rename A, remove silent B, add connected Classic audio D and disconnected Classic E
        val synced = cache.syncHistoryDevices(
            listOf(
                device("AA:00:00:00:00:05", "Classic Off", rssi = null, isHistory = true, isBleCapable = false, isConnectedAudioOutput = false, lastSeenMs = 0L),
                device("AA:00:00:00:00:04", "Powerbeats", rssi = null, isHistory = true, isBleCapable = false, isConnectedAudioOutput = true, lastSeenMs = 0L),
                device("AA:00:00:00:00:01", "Selfie-New", rssi = null, isHistory = true, isBleCapable = true, lastSeenMs = 0L),
            ),
        )
        assertEquals(
            listOf(
                "AA:00:00:00:00:01",
                "AA:00:00:00:00:04",
                "AA:00:00:00:00:05",
                "AA:00:00:00:00:03",
            ),
            synced.map { it.macAddress },
        )
        assertEquals("Selfie-New", synced[0].displayName)
        assertEquals(-58, synced[0].rssi)
        assertEquals(1_500L, synced[0].lastSeenMs)
        assertTrue(synced[0].isBleCapable)
        assertEquals(true, synced[1].isConnectedAudioOutput)
        assertEquals(false, synced[1].isBleCapable)
        assertEquals(false, synced[2].isConnectedAudioOutput)

        // Unpairing A while it still has live BLE packets demotes it instead of dropping immediately
        val demoted = cache.syncHistoryDevices(
            listOf(
                device("AA:00:00:00:00:04", "Powerbeats", rssi = null, isHistory = true, isBleCapable = false, isConnectedAudioOutput = true, lastSeenMs = 0L),
            ),
        )
        val deviceA = demoted.first { it.macAddress == "AA:00:00:00:00:01" }
        assertEquals(false, deviceA.isSystemPairedHistory)
        assertEquals(null, deviceA.historySourceLabel)
        assertEquals(false, deviceA.isConnectedAudioOutput)
        assertEquals(-58, deviceA.rssi)

        // Receiving a live BLE packet for Classic-seeded D upgrades isBleCapable while keeping isConnectedAudioOutput
        val upgraded = cache.upsertAndPrune(
            device("AA:00:00:00:00:04", "Powerbeats", rssi = -62, isHistory = false, isBleCapable = true, isConnectedAudioOutput = false, lastSeenMs = 2_000L),
            nowMs = 2_000L,
        )
        val deviceD = upgraded.first { it.macAddress == "AA:00:00:00:00:04" }
        assertTrue(deviceD.isBleCapable)
        assertTrue(deviceD.isConnectedAudioOutput)
        assertTrue(deviceD.isSystemPairedHistory)
    }

    @Test
    fun pruneStale_evictsExpiredNearbyResetsExpiredPairedAndKeepsFreshDevices() {
        val cache = ScannedDeviceCache(staleTimeoutMs = 12_000L)
        cache.seedHistoryDevices(
            listOf(
                device("AA:00:00:00:00:01", displayName = "Selfie", rssi = null, isHistory = true, lastSeenMs = 0L),
            ),
        )
        cache.upsertAndPrune(
            device("AA:00:00:00:00:01", displayName = "Selfie", rssi = -61, isHistory = true, lastSeenMs = 1_000L),
            nowMs = 1_000L,
        )
        cache.upsertAndPrune(
            device("AA:00:00:00:00:02", displayName = "Expired", rssi = -70, isHistory = false, lastSeenMs = 1_000L),
            nowMs = 1_000L,
        )
        cache.upsertAndPrune(
            device("AA:00:00:00:00:03", displayName = "Fresh", rssi = -65, isHistory = false, lastSeenMs = 10_000L),
            nowMs = 10_000L,
        )

        val pruned = cache.pruneStale(nowMs = 15_000L)

        assertEquals(listOf("AA:00:00:00:00:01", "AA:00:00:00:00:03"), pruned.map { it.macAddress })
        assertEquals(null, pruned[0].rssi)
        assertEquals(0L, pruned[0].lastSeenMs)
        assertEquals(-65, pruned[1].rssi)
        assertEquals(10_000L, pruned[1].lastSeenMs)
    }

    @Test
    fun pruneStale_afterSyncRemovesUnpairedAndExpiredDevice() {
        val cache = ScannedDeviceCache(staleTimeoutMs = 12_000L)
        cache.seedHistoryDevices(
            listOf(
                device("AA:00:00:00:00:01", displayName = "Selfie", rssi = null, isHistory = true, lastSeenMs = 0L),
            ),
        )
        cache.upsertAndPrune(
            device("AA:00:00:00:00:01", displayName = "Selfie", rssi = -61, isHistory = true, lastSeenMs = 1_000L),
            nowMs = 1_000L,
        )
        cache.syncHistoryDevices(emptyList())

        val pruned = cache.pruneStale(nowMs = 15_000L)

        assertTrue(pruned.isEmpty())
    }

    @Test
    fun clear_removesAllCachedEntries() {
        val cache = ScannedDeviceCache()
        cache.upsertAndPrune(device("AA:00:00:00:00:01", rssi = -60), 1_000L)
        cache.clear()
        val remaining = cache.upsertAndPrune(device("AA:00:00:00:00:02", rssi = -65), 2_000L)

        assertEquals(listOf("AA:00:00:00:00:02"), remaining.map { it.macAddress })
        assertTrue(remaining.size == 1)
    }
}
