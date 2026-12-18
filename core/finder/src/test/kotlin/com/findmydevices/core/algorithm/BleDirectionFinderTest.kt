package com.findmydevices.core.algorithm

import com.findmydevices.core.model.FinderConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BleDirectionFinderTest {
    @Test
    fun firstUpdate_marksOnlyAlignedSectorsVisited() {
        val finder = BleDirectionFinder()
        val result = finder.update(rawRssi = -50, yawDeg = 0f, timestampMs = 1_000L)

        // At yaw=0, sector 0 (0 deg) has weight 1.0, sector 1 (30 deg) & 11 (330 deg) have exp(-900/1250) ~= 0.487 > 0.15;
        // sector 2 (60 deg) has exp(-3600/1250) ~= 0.056 <= 0.15 -> unvisited (-1f).
        assertTrue(result.sectorHeatList[0] >= 0f)
        assertTrue(result.sectorHeatList[1] >= 0f)
        assertTrue(result.sectorHeatList[11] >= 0f)
        assertEquals(-1f, result.sectorHeatList[2], 1e-6f)
        assertEquals(-1f, result.sectorHeatList[6], 1e-6f)
        assertEquals(0.0, result.targetAbsoluteAzimuth, 1e-3)
        assertEquals(0.0, result.pointerRelativeAngle, 1e-3)
    }

    @Test
    fun angularDiffWrapsAcrossZero_visitsSectorZeroFrom350Deg() {
        val finder = BleDirectionFinder()
        val result = finder.update(rawRssi = -50, yawDeg = 350f, timestampMs = 1_000L)

        assertTrue(result.sectorHeatList[0] >= 0f)
        assertTrue(result.sectorHeatList[11] >= 0f)
    }

    @Test
    fun rotationScan_pointsTowardStrongestYawWithSufficientConfidence() {
        val finder = BleDirectionFinder()
        var nowMs = 1_000L
        var lastResult = finder.update(-70, 0f, nowMs)

        repeat(2) {
            for (step in 0 until 12) {
                val yaw = (step * 30).toFloat()
                val diffFrom90 = FinderMath.angularDiffDeg(yaw.toDouble(), 90.0)
                val rssi = (-52.0 - 0.18 * diffFrom90).toInt()
                repeat(8) {
                    nowMs += 100L
                    lastResult = finder.update(rssi, yaw, nowMs)
                }
            }
        }

        val azimuthError = FinderMath.angularDiffDeg(lastResult.targetAbsoluteAzimuth, 90.0)
        assertTrue("Expected azimuth near 90 deg, got ${lastResult.targetAbsoluteAzimuth}", azimuthError <= 30.0)
        assertTrue("Expected confidence >= 0.45, got ${lastResult.directionConfidence}", lastResult.directionConfidence >= 0.45)
    }

    @Test
    fun constantRssi_convergesToReferenceDistance() {
        val finder = BleDirectionFinder()
        var result = finder.update(-68, 0f, 1_000L)
        for (i in 2..100) {
            result = finder.update(-68, 0f, i * 200L)
        }

        assertEquals(-68.0, result.filteredRssi, 0.2)
        assertEquals(1.0, result.estimatedDistance, 0.05)
        assertFalse(result.isNearField)
    }

    @Test
    fun nearFieldFlag_triggersOnStrongRssi() {
        val finder = BleDirectionFinder()
        var result = finder.update(-45, 0f, 1_000L)
        for (i in 2..30) {
            result = finder.update(-45, 0f, i * 200L)
        }

        assertTrue(result.filteredRssi >= FinderConfig().nearFieldRssiDbm)
        assertTrue(result.isNearField)
    }

    @Test
    fun reset_clearsKalmanAndSectorHistory() {
        val finder = BleDirectionFinder()
        finder.update(-45, 0f, 1_000L)
        finder.reset()

        val afterReset = finder.update(-80, 180f, 2_000L)
        assertEquals(-1f, afterReset.sectorHeatList[0], 1e-6f)
        assertTrue(afterReset.sectorHeatList[6] >= 0f)
        assertTrue(FinderMath.angularDiffDeg(afterReset.targetAbsoluteAzimuth, 180.0) <= 20.0)
        assertTrue(afterReset.filteredRssi < -70.0)
    }

    @Test
    fun singleFastRotation_pointsAccuratelyWithoutKalmanLag() {
        val finder = BleDirectionFinder()
        var nowMs = 1_000L
        var lastResult = finder.update(-84, 0f, nowMs)

        for (step in 1 until 12) {
            nowMs += 350L
            val yaw = (step * 30).toFloat()
            val diffFrom90 = FinderMath.angularDiffDeg(yaw.toDouble(), 90.0)
            val rssi = (-52.0 - (32.0 * diffFrom90 / 180.0)).toInt()
            lastResult = finder.update(rssi, yaw, nowMs)
        }

        val azimuthError = FinderMath.angularDiffDeg(lastResult.targetAbsoluteAzimuth, 90.0)
        assertTrue(
            "Expected azimuth near 90 deg after single fast turn, got ${lastResult.targetAbsoluteAzimuth}",
            azimuthError <= 25.0,
        )
    }

    @Test
    fun competingDistantPeak_withinHysteresis_doesNotFlipDirection() {
        val finder = BleDirectionFinder()
        var nowMs = 1_000L
        var lastResult = finder.update(-58, 90f, nowMs)

        repeat(4) {
            nowMs += 200L
            lastResult = finder.update(-58, 90f, nowMs)
        }
        assertTrue(FinderMath.angularDiffDeg(lastResult.targetAbsoluteAzimuth, 90.0) <= 5.0)

        // Opposite peak at 270 deg is only +1 dB stronger (below 2.0 dB hysteresis)
        repeat(6) {
            nowMs += 200L
            lastResult = finder.update(-57, 270f, nowMs)
        }

        val azimuthError = FinderMath.angularDiffDeg(lastResult.targetAbsoluteAzimuth, 90.0)
        assertTrue(
            "Expected azimuth to stay near 90 deg within hysteresis, got ${lastResult.targetAbsoluteAzimuth}",
            azimuthError <= 10.0,
        )
    }

    @Test
    fun competingDistantPeak_exceedingHysteresis_switchesSmoothly() {
        val finder = BleDirectionFinder()
        var nowMs = 1_000L
        var lastResult = finder.update(-58, 90f, nowMs)

        repeat(4) {
            nowMs += 200L
            lastResult = finder.update(-58, 90f, nowMs)
        }

        val azimuths = mutableListOf<Double>()
        repeat(20) {
            nowMs += 200L
            lastResult = finder.update(-52, 270f, nowMs)
            azimuths.add(lastResult.targetAbsoluteAzimuth)
        }

        // Smooth transition: does not jump straight to 270 deg on first packet exceeding hysteresis
        val firstMovedIdx = azimuths.indexOfFirst { FinderMath.angularDiffDeg(it, 90.0) > 1.0 }
        assertTrue("Expected switch to occur", firstMovedIdx >= 0)
        assertTrue(
            "Expected smooth first step instead of instant 180 deg flip, got ${azimuths[firstMovedIdx]}",
            FinderMath.angularDiffDeg(azimuths[firstMovedIdx], 270.0) > 20.0,
        )
        assertTrue(
            "Expected final azimuth to converge near 270 deg, got ${lastResult.targetAbsoluteAzimuth}",
            FinderMath.angularDiffDeg(lastResult.targetAbsoluteAzimuth, 270.0) <= 15.0,
        )
    }

    @Test
    fun revisitAfterLongPause_singleNoisySpike_doesNotOverwriteSectorOrFlipPeak() {
        val finder = BleDirectionFinder()
        var nowMs = 1_000L
        repeat(6) {
            finder.update(-56, 90f, nowMs)
            nowMs += 200L
        }
        repeat(6) {
            finder.update(-74, 270f, nowMs)
            nowMs += 200L
        }
        val heatBeforeSpike = finder.update(-74, 270f, nowMs).sectorHeatList[9]

        nowMs += 15_000L
        val afterSpike = finder.update(-50, 270f, nowMs)
        val heatAfterSpike = afterSpike.sectorHeatList[9]
        val heatDelta = heatAfterSpike - heatBeforeSpike
        // A -74 -> -50 jump is +24 dB = +0.48 heat. With maxEmaAlpha = 0.40, delta must be <= 0.40 * 0.48 + epsilon.
        assertTrue(
            "Expected sector 9 heat delta capped by maxEmaAlpha, before=$heatBeforeSpike after=$heatAfterSpike delta=$heatDelta",
            heatDelta <= 0.21f,
        )
        assertTrue(
            "Expected target azimuth to stay near 90 deg after single noisy spike, got ${afterSpike.targetAbsoluteAzimuth}",
            FinderMath.angularDiffDeg(afterSpike.targetAbsoluteAzimuth, 90.0) <= 10.0,
        )
    }

    @Test
    fun circularAzimuthSmoothing_wrapsAcrossZeroViaShortestArc() {
        val finder = BleDirectionFinder()
        var nowMs = 1_000L
        repeat(5) {
            finder.update(-54, 350f, nowMs)
            nowMs += 200L
        }

        // Introduce stronger peak at 10 deg (adjacent sector across 0 deg)
        val seenAzimuths = mutableListOf<Double>()
        repeat(10) {
            val result = finder.update(-50, 10f, nowMs)
            seenAzimuths.add(result.targetAbsoluteAzimuth)
            nowMs += 200L
        }

        assertTrue(
            "Expected all intermediate azimuths to stay near 0 deg (within 25 deg), got $seenAzimuths",
            seenAzimuths.all { FinderMath.angularDiffDeg(it, 0.0) <= 25.0 },
        )
    }

    @Test
    fun resetDirection_clearsSectorsButPreservesKalmanRssi() {
        val finder = BleDirectionFinder()
        var nowMs = 1_000L
        repeat(30) {
            finder.update(-56, 0f, nowMs)
            nowMs += 200L
        }
        val beforeReset = finder.update(-56, 0f, nowMs)
        assertTrue(beforeReset.filteredRssi > -60.0)
        assertTrue(beforeReset.sectorHeatList[0] >= 0f)

        finder.resetDirection()
        val afterReset = finder.update(-56, 180f, nowMs + 200L)
        assertEquals(-1f, afterReset.sectorHeatList[0], 1e-6f)
        assertTrue(afterReset.sectorHeatList[6] >= 0f)
        assertTrue(
            "Expected Kalman filtered RSSI to stay converged near -56 dBm, got ${afterReset.filteredRssi}",
            afterReset.filteredRssi > -60.0,
        )
    }
}
