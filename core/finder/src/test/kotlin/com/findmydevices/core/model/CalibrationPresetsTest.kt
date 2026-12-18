package com.findmydevices.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class CalibrationPresetsTest {
    @Test
    fun allPresets_haveExpectedValuesAndFallback() {
        assertEquals(4, CalibrationPresets.all.size)
        assertEquals(CalibrationPresets.HomeGeneral, CalibrationPresets.byIdOrDefault(null))
        assertEquals(CalibrationPresets.HomeGeneral, CalibrationPresets.byIdOrDefault("UNKNOWN"))
        assertEquals(CalibrationPresets.BandTracker, CalibrationPresets.byIdOrDefault("BAND_TRACKER"))

        assertEquals(-72.0, CalibrationPresets.BandTracker.refRssiAt1m, 1e-6)
        assertEquals(2.8, CalibrationPresets.BandTracker.pathLossExponent, 1e-6)
        assertEquals(-58.0, CalibrationPresets.BandTracker.nearFieldRssiDbm, 1e-6)
        assertEquals(-62.0, CalibrationPresets.BandTracker.hapticTriggerRssiDbm, 1e-6)
    }

    @Test
    fun settings_applyToUsesPresetOrCustomOneMeterReferenceWithLinkedThresholds() {
        val bandConfig = CalibrationSettings(CalibrationPresetId.BAND_TRACKER).applyTo()
        assertEquals(-72.0, bandConfig.refRssiAt1m, 1e-6)
        assertEquals(2.8, bandConfig.pathLossExponent, 1e-6)
        assertEquals(-62.0, bandConfig.hapticTriggerRssiDbm, 1e-6)
        assertEquals(-58.0, bandConfig.nearFieldRssiDbm, 1e-6)

        val customConfig = CalibrationSettings(
            presetId = CalibrationPresetId.EARBUDS,
            customRefRssiAt1m = -74.0,
        ).applyTo()
        assertEquals(-74.0, customConfig.refRssiAt1m, 1e-6)
        assertEquals(2.6, customConfig.pathLossExponent, 1e-6)
        assertEquals(-64.0, customConfig.hapticTriggerRssiDbm, 1e-6)
        assertEquals(-60.0, customConfig.nearFieldRssiDbm, 1e-6)
    }
}
