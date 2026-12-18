package com.findmydevices.feedback

import com.findmydevices.core.algorithm.FeedbackCalculator
import com.findmydevices.core.model.FinderConfig
import com.findmydevices.core.model.FinderResult
import com.findmydevices.core.port.Clock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ProximityBeeperTest {
    private class FakeToneOutput : ToneOutput {
        var startCount = 0
        var stopCount = 0
        val writtenBuffers = mutableListOf<ShortArray>()

        override fun start() {
            startCount += 1
        }

        override fun write(pcm: ShortArray) {
            writtenBuffers.add(pcm)
        }

        override fun stop() {
            stopCount += 1
        }
    }

    private class FakeHapticOutput : HapticOutput {
        val triggers = mutableListOf<Boolean>()
        var cancelCount = 0

        override fun vibrate(isVeryClose: Boolean) {
            triggers.add(isVeryClose)
        }

        override fun cancel() {
            cancelCount += 1
        }
    }

    private fun sampleResult(
        filteredRssi: Double = -44.0,
        estimatedDistance: Double = 0.22,
        isNearField: Boolean = true,
    ) = FinderResult(
        filteredRssi = filteredRssi,
        estimatedDistance = estimatedDistance,
        targetAbsoluteAzimuth = 0.0,
        pointerRelativeAngle = 5.0,
        directionConfidence = 0.8,
        isNearField = isNearField,
        sectorHeatList = List(12) { 0.8f },
    )

    private fun TestScope.createBeeper(
        tone: FakeToneOutput = FakeToneOutput(),
        haptic: FakeHapticOutput = FakeHapticOutput(),
        config: FinderConfig = FinderConfig(),
        yawProvider: () -> Float? = { null },
    ): ProximityBeeper {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = Clock { testScheduler.currentTime }
        return ProximityBeeper(
            scope = backgroundScope,
            toneOutput = tone,
            hapticOutput = haptic,
            clock = clock,
            config = config,
            dispatcher = dispatcher,
            yawProvider = yawProvider,
        )
    }

    @Test
    fun mutedNearField_skipsToneWriteButStillVibrates() = runTest {
        val tone = FakeToneOutput()
        val haptic = FakeHapticOutput()
        val beeper = createBeeper(tone = tone, haptic = haptic)

        beeper.toggleMute()
        assertTrue(beeper.isMuted.value)
        beeper.updateSignal(sampleResult(filteredRssi = -56.0, estimatedDistance = 0.4))
        beeper.start()
        runCurrent()
        advanceTimeBy(300L)
        runCurrent()

        assertTrue(tone.writtenBuffers.isEmpty())
        assertTrue(haptic.triggers.isNotEmpty())
        assertEquals(listOf(false), haptic.triggers.distinct())

        beeper.stop()
    }

    @Test
    fun unmutedVeryClose_writesToneAndTriggersHeavyClick() = runTest {
        val tone = FakeToneOutput()
        val haptic = FakeHapticOutput()
        val beeper = createBeeper(tone = tone, haptic = haptic)

        beeper.updateSignal(sampleResult(filteredRssi = -44.0, estimatedDistance = 0.2))
        beeper.start()
        runCurrent()

        assertEquals(1, tone.writtenBuffers.size)
        assertTrue(tone.writtenBuffers.first().isNotEmpty())
        assertEquals(listOf(true), haptic.triggers)

        beeper.stop()
    }

    @Test
    fun hapticInterval_respectsMinHapticIntervalMs() = runTest {
        val tone = FakeToneOutput()
        val haptic = FakeHapticOutput()
        val beeper = createBeeper(
            tone = tone,
            haptic = haptic,
            config = FinderConfig(minHapticIntervalMs = 300L),
        )

        beeper.updateSignal(sampleResult(filteredRssi = -42.0, estimatedDistance = 0.19))
        beeper.start()
        runCurrent() // t = 0: beep #1 + haptic #1
        advanceTimeBy(250L)
        runCurrent() // t = 70, 140, 210: within 300 ms -> no extra haptic
        assertEquals(1, haptic.triggers.size)

        advanceTimeBy(150L)
        runCurrent() // t >= 300 -> haptic #2 allowed
        assertEquals(2, haptic.triggers.size)

        beeper.stop()
    }

    @Test
    fun nullSignal_producesNoAudioOrHaptic() = runTest {
        val tone = FakeToneOutput()
        val haptic = FakeHapticOutput()
        val beeper = createBeeper(tone = tone, haptic = haptic)

        beeper.updateSignal(null)
        beeper.start()
        runCurrent()
        advanceTimeBy(400L)
        runCurrent()

        assertTrue(tone.writtenBuffers.isEmpty())
        assertTrue(haptic.triggers.isEmpty())

        beeper.stop()
    }

    @Test
    fun stop_cancelsLoopAndReleasesToneAndHapticOutputs() = runTest {
        val tone = FakeToneOutput()
        val haptic = FakeHapticOutput()
        val beeper = createBeeper(tone = tone, haptic = haptic)

        beeper.updateSignal(sampleResult())
        beeper.start()
        runCurrent()
        val countBeforeStop = tone.writtenBuffers.size

        beeper.stop()
        advanceTimeBy(500L)
        runCurrent()

        assertEquals(1, tone.startCount)
        assertEquals(1, tone.stopCount)
        assertEquals(1, haptic.cancelCount)
        assertEquals(countBeforeStop, tone.writtenBuffers.size)
    }

    @Test
    fun liveYawProvider_updatesAlignedHarmonicWithoutNewSignal() = runTest {
        val tone = FakeToneOutput()
        val haptic = FakeHapticOutput()
        var currentYaw = 90f
        val beeper = createBeeper(
            tone = tone,
            haptic = haptic,
            yawProvider = { currentYaw },
        )

        val staleResult = FinderResult(
            filteredRssi = -68.0,
            estimatedDistance = 1.0,
            targetAbsoluteAzimuth = 90.0,
            pointerRelativeAngle = 120.0,
            directionConfidence = 0.8,
            isNearField = false,
            sectorHeatList = List(12) { 0.5f },
        )
        val baseParams = FeedbackCalculator.calculate(staleResult)
        val expectedHarmonic = FeedbackCalculator.generateTonePcm(
            freqHz = baseParams.frequencyHz,
            durationMs = baseParams.beepDurationMs,
            addHarmonic = true,
        )
        val expectedPlain = FeedbackCalculator.generateTonePcm(
            freqHz = baseParams.frequencyHz,
            durationMs = baseParams.beepDurationMs,
            addHarmonic = false,
        )

        beeper.updateSignal(staleResult)
        beeper.start()
        runCurrent()
        assertEquals(1, tone.writtenBuffers.size)
        assertArrayEquals(expectedHarmonic, tone.writtenBuffers[0])

        currentYaw = 210f
        advanceTimeBy(baseParams.intervalMs)
        runCurrent()
        assertEquals(2, tone.writtenBuffers.size)
        assertArrayEquals(expectedPlain, tone.writtenBuffers[1])

        beeper.stop()
    }
}
