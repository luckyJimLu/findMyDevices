package com.findmydevices.core.algorithm

import com.findmydevices.core.model.AudioFeedbackParams
import com.findmydevices.core.model.FinderConfig
import com.findmydevices.core.model.FinderResult
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * 声学参数映射与 PCM 蜂鸣波形生成器（纯 JVM）。
 */
object FeedbackCalculator {
    const val DEFAULT_SAMPLE_RATE = 44_100
    private const val MAX_AMPLITUDE_RATIO = 0.85

    fun calculate(
        result: FinderResult,
        config: FinderConfig = FinderConfig(),
    ): AudioFeedbackParams {
        val proximity = ((result.filteredRssi + 98.0) / 56.0).coerceIn(0.0, 1.0)
        val frequencyHz = 440.0 * 2.0.pow(2.5 * proximity)
        val intervalMs = (900.0 - 780.0 * proximity).toLong()
        val beepDurationMs = (90.0 - 40.0 * proximity).toInt()
        val addHarmonic =
            result.directionConfidence >= config.alignedConfidenceThreshold &&
                abs(result.pointerRelativeAngle) <= config.alignedMaxAngleDeg
        val shouldVibrate =
            result.estimatedDistance <= config.nearFieldDistanceMeters ||
                result.filteredRssi >= config.hapticTriggerRssiDbm
        val isVeryClose =
            result.estimatedDistance <= config.veryCloseDistanceMeters ||
                result.filteredRssi >= config.nearFieldRssiDbm

        return AudioFeedbackParams(
            proximity = proximity,
            frequencyHz = frequencyHz,
            intervalMs = intervalMs,
            beepDurationMs = beepDurationMs,
            addHarmonic = addHarmonic,
            shouldVibrate = shouldVibrate,
            isVeryClose = isVeryClose,
        )
    }

    fun generateTonePcm(
        freqHz: Double,
        durationMs: Int,
        addHarmonic: Boolean,
        sampleRate: Int = DEFAULT_SAMPLE_RATE,
    ): ShortArray {
        val numSamples = ((sampleRate * durationMs) / 1000).coerceAtLeast(0)
        if (numSamples == 0) return ShortArray(0)

        val buffer = ShortArray(numSamples)
        val fadeSamples = (sampleRate * 0.005).toInt().coerceAtMost(numSamples / 3)
        for (i in 0 until numSamples) {
            val t = i.toDouble() / sampleRate
            var sample = sin(2.0 * PI * freqHz * t)
            if (addHarmonic) {
                sample = 0.8 * sample + 0.2 * sin(2.0 * PI * (freqHz * 3.0) * t)
            }
            val env = when {
                fadeSamples == 0 -> 1.0
                i < fadeSamples -> 0.5 * (1.0 - cos(PI * i / fadeSamples))
                i >= numSamples - fadeSamples -> {
                    val tailIdx = numSamples - 1 - i
                    0.5 * (1.0 - cos(PI * tailIdx / fadeSamples))
                }
                else -> 1.0
            }
            buffer[i] = (sample * env * Short.MAX_VALUE * MAX_AMPLITUDE_RATIO).toInt().toShort()
        }
        return buffer
    }
}
