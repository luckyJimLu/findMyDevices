package com.findmydevices.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreBaselineTest {
    @Test
    fun finderConfig_defaultsMatchDesignBaseline() {
        val config = FinderConfig()

        assertEquals(-75.0, config.kalmanInitialRssi, 1e-6)
        assertEquals(1.0, config.kalmanInitialCovariance, 1e-6)
        assertEquals(0.05, config.kalmanProcessNoiseQ, 1e-6)
        assertEquals(4.0, config.kalmanMeasurementNoiseR, 1e-6)

        assertEquals(12, config.sectorCount)
        assertEquals(25.0, config.sectorSigmaDeg, 1e-6)
        assertEquals(8000.0, config.sectorTauMs, 1e-6)
        assertEquals(0.15, config.minSpatialWeight, 1e-6)
        assertEquals(0.05, config.minEmaAlpha, 1e-6)
        assertEquals(0.40, config.maxEmaAlpha, 1e-6)
        assertEquals(4.0, config.maxSectorWeight, 1e-6)
        assertEquals(2.0, config.peakSwitchHysteresisDb, 1e-6)
        assertEquals(0.25, config.azimuthSmoothingAlpha, 1e-6)

        assertEquals(-68.0, config.refRssiAt1m, 1e-6)
        assertEquals(2.7, config.pathLossExponent, 1e-6)

        assertEquals(0.45, config.trackingConfidenceThreshold, 1e-6)
        assertEquals(0.5, config.alignedConfidenceThreshold, 1e-6)
        assertEquals(25.0, config.alignedMaxAngleDeg, 1e-6)

        assertEquals(0.5, config.nearFieldDistanceMeters, 1e-6)
        assertEquals(-54.0, config.nearFieldRssiDbm, 1e-6)
        assertEquals(-58.0, config.hapticTriggerRssiDbm, 1e-6)
        assertEquals(0.25, config.veryCloseDistanceMeters, 1e-6)
        assertEquals(120L, config.minHapticIntervalMs)
        assertEquals(12_000L, config.staleDeviceTimeoutMs)
        assertEquals(350L, config.gattRssiPollIntervalMs)
        assertEquals(2_000L, config.bleAdSilenceFallbackMs)
        assertEquals(500L, config.deviceRefreshMinDurationMs)
    }

    @Test
    fun deviceProfiles_fitbitIncludesExpectedUuidAndKeywords() {
        val fitbit = DeviceProfiles.Fitbit

        assertEquals("fitbit", fitbit.id)
        assertEquals("Fitbit", fitbit.displayName)
        assertTrue(fitbit.serviceUuids.contains("0000fd62-0000-1000-8000-00805f9b34fb"))
        assertEquals(setOf("Fitbit", "Air", "Charge", "Inspire"), fitbit.nameKeywords)
    }
}
