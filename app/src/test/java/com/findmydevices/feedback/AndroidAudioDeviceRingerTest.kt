package com.findmydevices.feedback

import com.findmydevices.core.port.Clock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

@OptIn(ExperimentalCoroutinesApi::class)
class AndroidAudioDeviceRingerTest {
    private class FakeTargetedAudioOutput(
        var connected: Boolean = true,
        var startSucceeds: Boolean = true,
    ) : TargetedAudioOutput {
        var startCalls = 0
        var stopCalls = 0
        var lastTargetMac: String? = null
        val writtenChunks = mutableListOf<ShortArray>()
        var onWrite: ((Int) -> Unit)? = null

        override fun isTargetConnected(normalizedMac: String): Boolean = connected

        override fun startForTarget(normalizedMac: String): Boolean {
            startCalls += 1
            lastTargetMac = normalizedMac
            return connected && startSucceeds
        }

        override fun write(pcm: ShortArray): Boolean {
            if (!connected) return false
            writtenChunks.add(pcm)
            onWrite?.invoke(writtenChunks.size)
            return true
        }

        override fun stop() {
            stopCalls += 1
        }
    }

    @Test
    fun startRinging_returnsFalseWhenTargetA2dpNotConnected() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val output = FakeTargetedAudioOutput(connected = false)
        val ringer = AndroidAudioDeviceRinger(
            scope = backgroundScope,
            output = output,
            clock = Clock { testScheduler.currentTime },
            dispatcher = dispatcher,
        )

        assertFalse(ringer.startRinging("04:88:e2:de:a8:35"))
        assertNull(ringer.ringingMacAddress.value)
        assertTrue(output.writtenChunks.isEmpty())
    }

    @Test
    fun startRinging_rampsAmplitudeAcrossCyclesAndStopsOnStopRinging() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val output = FakeTargetedAudioOutput(connected = true)
        val ringer = AndroidAudioDeviceRinger(
            scope = backgroundScope,
            output = output,
            clock = Clock { testScheduler.currentTime },
            dispatcher = dispatcher,
            maxDurationMs = 10_000L,
        )

        assertTrue(ringer.startRinging("04:88:e2:de:a8:35"))
        assertEquals("04:88:E2:DE:A8:35", ringer.ringingMacAddress.value)

        // Advance through 3 full double-chirp cycles (each cycle = 90 + 550 = 640 ms)
        advanceTimeBy(1_500L)
        runCurrent()

        assertTrue("Expected >= 4 chirp chunks, got ${output.writtenChunks.size}", output.writtenChunks.size >= 4)
        val firstCyclePeak = output.writtenChunks[0].maxOf { abs(it.toInt()) }
        val secondCyclePeak = output.writtenChunks[2].maxOf { abs(it.toInt()) }
        assertTrue("Expected amplitude ramp up: $firstCyclePeak -> $secondCyclePeak", secondCyclePeak > firstCyclePeak)

        val stopsBefore = output.stopCalls
        ringer.stopRinging()
        runCurrent()
        assertNull(ringer.ringingMacAddress.value)
        assertTrue(output.stopCalls > stopsBefore)
    }

    @Test
    fun startRinging_stopsImmediatelyWhenTargetDisconnects() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val output = FakeTargetedAudioOutput(connected = true)
        output.onWrite = { count ->
            if (count == 2) {
                output.connected = false
            }
        }
        val ringer = AndroidAudioDeviceRinger(
            scope = backgroundScope,
            output = output,
            clock = Clock { testScheduler.currentTime },
            dispatcher = dispatcher,
        )

        assertTrue(ringer.startRinging("04:88:E2:DE:A8:35"))
        advanceTimeBy(2_000L)
        runCurrent()

        assertEquals(2, output.writtenChunks.size)
        assertNull(ringer.ringingMacAddress.value)
        assertTrue(output.stopCalls >= 1)
    }

    @Test
    fun startRinging_autoStopsAfterMaxDuration() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val output = FakeTargetedAudioOutput(connected = true)
        val ringer = AndroidAudioDeviceRinger(
            scope = backgroundScope,
            output = output,
            clock = Clock { testScheduler.currentTime },
            dispatcher = dispatcher,
            maxDurationMs = 1_500L,
        )

        assertTrue(ringer.startRinging("04:88:E2:DE:A8:35"))
        advanceTimeBy(2_500L)
        runCurrent()

        assertNull(ringer.ringingMacAddress.value)
        val chunksAfterStop = output.writtenChunks.size
        advanceTimeBy(2_000L)
        runCurrent()
        assertEquals(chunksAfterStop, output.writtenChunks.size)
    }
}
