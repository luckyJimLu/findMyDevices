package com.findmydevices.core.algorithm

import com.findmydevices.core.model.FinderResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.pow

class FeedbackCalculatorTest {
    private fun sampleResult(
        filteredRssi: Double = -66.0,
        estimatedDistance: Double = 1.7,
        pointerRelativeAngle: Double = 0.0,
        directionConfidence: Double = 0.6,
        isNearField: Boolean = false,
    ) = FinderResult(
        filteredRssi = filteredRssi,
        estimatedDistance = estimatedDistance,
        targetAbsoluteAzimuth = 0.0,
        pointerRelativeAngle = pointerRelativeAngle,
        directionConfidence = directionConfidence,
        isNearField = isNearField,
        sectorHeatList = List(12) { -1f },
    )

    @Test
    fun calculate_mapsProximityFrequencyIntervalAndDurationAcrossRange() {
        val far = FeedbackCalculator.calculate(sampleResult(filteredRssi = -98.0, estimatedDistance = 10.0))
        assertEquals(0.0, far.proximity, 1e-6)
        assertEquals(440.0, far.frequencyHz, 1e-6)
        assertEquals(900L, far.intervalMs)
        assertEquals(90, far.beepDurationMs)
        assertFalse(far.shouldVibrate)

        val mid = FeedbackCalculator.calculate(sampleResult(filteredRssi = -70.0, estimatedDistance = 2.5))
        assertEquals(0.5, mid.proximity, 1e-6)
        assertEquals(440.0 * 2.0.pow(1.25), mid.frequencyHz, 1e-6)
        assertEquals(510L, mid.intervalMs)
        assertEquals(70, mid.beepDurationMs)

        val near = FeedbackCalculator.calculate(sampleResult(filteredRssi = -42.0, estimatedDistance = 0.19, isNearField = true))
        assertEquals(1.0, near.proximity, 1e-6)
        assertEquals(440.0 * 2.0.pow(2.5), near.frequencyHz, 1e-6)
        assertEquals(120L, near.intervalMs)
        assertEquals(50, near.beepDurationMs)
        assertTrue(near.shouldVibrate)
        assertTrue(near.isVeryClose)
    }

    @Test
    fun calculate_checksAlignmentAndHapticThresholds() {
        assertTrue(
            FeedbackCalculator.calculate(
                sampleResult(directionConfidence = 0.5, pointerRelativeAngle = 25.0),
            ).addHarmonic,
        )
        assertFalse(
            FeedbackCalculator.calculate(
                sampleResult(directionConfidence = 0.49, pointerRelativeAngle = 0.0),
            ).addHarmonic,
        )
        assertFalse(
            FeedbackCalculator.calculate(
                sampleResult(directionConfidence = 0.6, pointerRelativeAngle = -25.1),
            ).addHarmonic,
        )

        val hapticAt58 = FeedbackCalculator.calculate(sampleResult(filteredRssi = -58.0, estimatedDistance = 0.9))
        assertTrue(hapticAt58.shouldVibrate)
        assertFalse(hapticAt58.isVeryClose)

        val veryCloseAt54 = FeedbackCalculator.calculate(sampleResult(filteredRssi = -54.0, estimatedDistance = 0.9))
        assertTrue(veryCloseAt54.shouldVibrate)
        assertTrue(veryCloseAt54.isVeryClose)

        val hapticAtHalfMeter = FeedbackCalculator.calculate(sampleResult(filteredRssi = -65.0, estimatedDistance = 0.5))
        assertTrue(hapticAtHalfMeter.shouldVibrate)
        assertFalse(hapticAtHalfMeter.isVeryClose)

        val veryCloseAtQuarterMeter = FeedbackCalculator.calculate(sampleResult(filteredRssi = -60.0, estimatedDistance = 0.25))
        assertTrue(veryCloseAtQuarterMeter.shouldVibrate)
        assertTrue(veryCloseAtQuarterMeter.isVeryClose)
    }

    @Test
    fun generateTonePcm_hasExpectedLengthFadeEnvelopeAndAmplitudeCap() {
        val pcm = FeedbackCalculator.generateTonePcm(
            freqHz = 440.0,
            durationMs = 90,
            addHarmonic = false,
        )

        assertEquals(3969, pcm.size)
        assertEquals(0, pcm.first().toInt())
        assertEquals(0, pcm.last().toInt())

        val maxSample = pcm.maxOf { abs(it.toInt()) }
        val maxAllowed = (Short.MAX_VALUE * 0.85).toInt() + 1
        assertTrue("Expected amplitude <= $maxAllowed, got $maxSample", maxSample <= maxAllowed)
        assertTrue("Expected non-silent middle samples", maxSample > 10_000)
    }

    @Test
    fun generateTonePcm_addsHarmonicWhenEnabled() {
        val plain = FeedbackCalculator.generateTonePcm(freqHz = 880.0, durationMs = 60, addHarmonic = false)
        val harmonic = FeedbackCalculator.generateTonePcm(freqHz = 880.0, durationMs = 60, addHarmonic = true)

        assertEquals(plain.size, harmonic.size)
        assertTrue(plain.indices.any { plain[it] != harmonic[it] })
    }

    @Test
    fun calculateRingRampGain_rampsSmoothlyFrom15PercentToFull() {
        val g0 = FeedbackCalculator.calculateRingRampGain(cycleIndex = 0, rampCycles = 6)
        val g3 = FeedbackCalculator.calculateRingRampGain(cycleIndex = 3, rampCycles = 6)
        val g6 = FeedbackCalculator.calculateRingRampGain(cycleIndex = 6, rampCycles = 6)
        val g10 = FeedbackCalculator.calculateRingRampGain(cycleIndex = 10, rampCycles = 6)

        assertEquals(0.15, g0, 1e-6)
        assertTrue(g3 > g0 && g3 < 1.0)
        assertEquals(1.0, g6, 1e-6)
        assertEquals(1.0, g10, 1e-6)
    }

    @Test
    fun generateFinderChirpPcm_hasExpectedLengthFadeEnvelopeAndGainScaling() {
        val quiet = FeedbackCalculator.generateFinderChirpPcm(
            startFreqHz = 2_200.0,
            endFreqHz = 3_600.0,
            durationMs = 180,
            gain = 0.2,
            sampleRate = 44_100,
        )
        val loud = FeedbackCalculator.generateFinderChirpPcm(
            startFreqHz = 2_200.0,
            endFreqHz = 3_600.0,
            durationMs = 180,
            gain = 1.0,
            sampleRate = 44_100,
        )

        assertEquals((44_100 * 180) / 1000, quiet.size)
        assertEquals((44_100 * 180) / 1000, loud.size)
        assertEquals(0, quiet.first().toInt())
        assertEquals(0, quiet.last().toInt())
        assertEquals(0, loud.first().toInt())
        assertEquals(0, loud.last().toInt())

        val quietMax = quiet.maxOf { abs(it.toInt()) }
        val loudMax = loud.maxOf { abs(it.toInt()) }
        val quietAllowed = (Short.MAX_VALUE * 0.85 * 0.2).toInt() + 1
        val loudAllowed = (Short.MAX_VALUE * 0.85).toInt() + 1

        assertTrue("Expected quietMax <= $quietAllowed, got $quietMax", quietMax <= quietAllowed)
        assertTrue("Expected loudMax <= $loudAllowed, got $loudMax", loudMax <= loudAllowed)
        assertTrue("Expected quietMax < loudMax, got $quietMax vs $loudMax", quietMax < loudMax)
    }
}
