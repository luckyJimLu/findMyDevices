package com.findmydevices.core.state

import com.findmydevices.core.model.HistoricalBleDevice
import com.findmydevices.core.model.SavedTargetDevice
import org.junit.Assert.assertEquals
import org.junit.Test

class InitialLockDeciderTest {
    private val historyOne = HistoricalBleDevice("aa:bb:cc:dd:ee:01", "Fitbit Air", "系统已配对")
    private val historyTwo = HistoricalBleDevice("aa:bb:cc:dd:ee:02", "Fitbit Charge", "后台已连接")

    @Test
    fun decide_savedTargetOverridesHistoryWithoutPersistingAgain() {
        val saved = SavedTargetDevice("11:22:33:44:55:66", "My Fitbit")
        val decision = InitialLockDecider.decide(
            savedTarget = saved,
            knownHistory = listOf(historyOne, historyTwo),
            allowColdStartAutoLock = true,
        )

        assertEquals(
            InitialLockDecision.Lock(
                device = SavedTargetDevice("11:22:33:44:55:66", "My Fitbit"),
                shouldPersist = false,
            ),
            decision,
        )
    }

    @Test
    fun decide_singleHistoryOnColdStartAutoLocksAndPersistsNormalizedMac() {
        val decision = InitialLockDecider.decide(
            savedTarget = null,
            knownHistory = listOf(historyOne),
            allowColdStartAutoLock = true,
        )

        assertEquals(
            InitialLockDecision.Lock(
                device = SavedTargetDevice("AA:BB:CC:DD:EE:01", "Fitbit Air"),
                shouldPersist = true,
            ),
            decision,
        )
    }

    @Test
    fun decide_multipleHistoryShowsPicker() {
        val decision = InitialLockDecider.decide(
            savedTarget = null,
            knownHistory = listOf(historyOne, historyTwo),
            allowColdStartAutoLock = true,
        )

        assertEquals(InitialLockDecision.ShowPicker, decision)
    }

    @Test
    fun decide_singleHistoryWhenAutoLockSuppressedShowsPicker() {
        val decision = InitialLockDecider.decide(
            savedTarget = null,
            knownHistory = listOf(historyOne),
            allowColdStartAutoLock = false,
        )

        assertEquals(InitialLockDecision.ShowPicker, decision)
    }

    @Test
    fun decide_emptyHistoryWithoutSavedShowsPicker() {
        val decision = InitialLockDecider.decide(
            savedTarget = null,
            knownHistory = emptyList(),
            allowColdStartAutoLock = true,
        )

        assertEquals(InitialLockDecision.ShowPicker, decision)
    }

    @Test
    fun decide_ignoresNonProfileHistoryAndAutoLocksUniqueProfileMatch() {
        val nonProfileHistory = HistoricalBleDevice(
            macAddress = "22:33:44:55:66:77",
            name = "Pixel Buds",
            sourceLabel = "系统已配对",
            matchesActiveProfile = false,
        )

        val withOnlyNonProfile = InitialLockDecider.decide(
            savedTarget = null,
            knownHistory = listOf(nonProfileHistory),
            allowColdStartAutoLock = true,
        )
        assertEquals(InitialLockDecision.ShowPicker, withOnlyNonProfile)

        val withOneProfileMatch = InitialLockDecider.decide(
            savedTarget = null,
            knownHistory = listOf(nonProfileHistory, historyOne),
            allowColdStartAutoLock = true,
        )
        assertEquals(
            InitialLockDecision.Lock(
                device = SavedTargetDevice("AA:BB:CC:DD:EE:01", "Fitbit Air"),
                shouldPersist = true,
            ),
            withOneProfileMatch,
        )
    }

    @Test
    fun decide_ignoresClassicOnlyHistoryEvenWhenMatchingProfile() {
        val classicProfileMatch = HistoricalBleDevice(
            macAddress = "04:88:E2:DE:A8:35",
            name = "Fitbit Classic",
            sourceLabel = "系统已配对",
            matchesActiveProfile = true,
            isBleCapable = false,
        )

        val onlyClassic = InitialLockDecider.decide(
            savedTarget = null,
            knownHistory = listOf(classicProfileMatch),
            allowColdStartAutoLock = true,
        )
        assertEquals(InitialLockDecision.ShowPicker, onlyClassic)

        val withBleMatch = InitialLockDecider.decide(
            savedTarget = null,
            knownHistory = listOf(classicProfileMatch, historyOne),
            allowColdStartAutoLock = true,
        )
        assertEquals(
            InitialLockDecision.Lock(
                device = SavedTargetDevice("AA:BB:CC:DD:EE:01", "Fitbit Air"),
                shouldPersist = true,
            ),
            withBleMatch,
        )
    }
}
