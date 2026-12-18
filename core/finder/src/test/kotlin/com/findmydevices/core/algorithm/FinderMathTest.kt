package com.findmydevices.core.algorithm

import com.findmydevices.core.model.FinderConfig
import com.findmydevices.core.model.FinderResult
import com.findmydevices.core.model.FinderState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FinderMathTest {
    @Test
    fun normalizeAngleDeg_wrapsIntoZeroTo360WithoutNegativeZero() {
        assertEquals(350.0, FinderMath.normalizeAngleDeg(-10.0), 1e-6)
        assertEquals(10.0, FinderMath.normalizeAngleDeg(370.0), 1e-6)
        assertEquals(0.0, FinderMath.normalizeAngleDeg(360.0), 1e-6)
        assertEquals(0.0, FinderMath.normalizeAngleDeg(-0.0), 1e-6)
        assertEquals(0, java.lang.Double.compare(0.0, FinderMath.normalizeAngleDeg(-360.0)))
    }

    @Test
    fun angularDiffDeg_usesShortestArcAcrossZero() {
        assertEquals(20.0, FinderMath.angularDiffDeg(350.0, 10.0), 1e-6)
        assertEquals(20.0, FinderMath.angularDiffDeg(10.0, 350.0), 1e-6)
        assertEquals(180.0, FinderMath.angularDiffDeg(0.0, 180.0), 1e-6)
        assertEquals(0.0, FinderMath.angularDiffDeg(45.0, 405.0), 1e-6)
    }

    @Test
    fun relativeAngleDeg_normalizesIntoSignedMinus180To180() {
        assertEquals(30.0, FinderMath.relativeAngleDeg(40.0, 10.0), 1e-6)
        assertEquals(-20.0, FinderMath.relativeAngleDeg(350.0, 10.0), 1e-6)
        assertEquals(20.0, FinderMath.relativeAngleDeg(10.0, 350.0), 1e-6)
        assertEquals(-180.0, FinderMath.relativeAngleDeg(180.0, 0.0), 1e-6)
        assertEquals(0, java.lang.Double.compare(0.0, FinderMath.relativeAngleDeg(90.0, 90.0)))
    }

    @Test
    fun estimateDistanceMeters_followsLogDistancePathLossModel() {
        assertEquals(1.0, FinderMath.estimateDistanceMeters(-68.0), 1e-6)
        assertEquals(10.0, FinderMath.estimateDistanceMeters(-95.0), 1e-6)
        assertEquals(0.1, FinderMath.estimateDistanceMeters(-41.0), 1e-6)
    }

    @Test
    fun isNearField_checksRssiOrDistanceThresholds() {
        assertTrue(FinderMath.isNearField(-54.0, 1.2))
        assertTrue(FinderMath.isNearField(-68.0, 0.5))
        assertFalse(FinderMath.isNearField(-54.1, 0.51))
    }

    @Test
    fun deriveFinderState_mapsNullNearFieldLowConfidenceAndTracking() {
        val config = FinderConfig()
        assertEquals(FinderState.SEARCHING, FinderMath.deriveFinderState(null, config))

        val base = FinderResult(
            filteredRssi = -62.0,
            estimatedDistance = 1.2,
            targetAbsoluteAzimuth = 90.0,
            pointerRelativeAngle = 15.0,
            directionConfidence = 0.6,
            isNearField = false,
            sectorHeatList = List(12) { -1f },
        )

        assertEquals(FinderState.TRACKING, FinderMath.deriveFinderState(base, config))
        assertEquals(
            FinderState.CALIBRATING_DIR,
            FinderMath.deriveFinderState(base.copy(directionConfidence = 0.44), config),
        )
        assertEquals(
            FinderState.PROXIMITY_ALERT,
            FinderMath.deriveFinderState(base.copy(directionConfidence = 0.1, isNearField = true), config),
        )
    }
}
