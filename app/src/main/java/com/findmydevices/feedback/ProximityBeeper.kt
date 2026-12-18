package com.findmydevices.feedback

import android.content.Context
import com.findmydevices.core.algorithm.FeedbackCalculator
import com.findmydevices.core.algorithm.FinderMath
import com.findmydevices.core.model.FinderConfig
import com.findmydevices.core.model.FinderResult
import com.findmydevices.core.port.Clock
import com.findmydevices.core.port.FeedbackEngine
import com.findmydevices.data.AndroidClock
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 多模态反馈引擎：负责实时 PCM 蜂鸣、独立静音与近场震动节流调度。
 */
class ProximityBeeper internal constructor(
    private val scope: CoroutineScope,
    private val toneOutput: ToneOutput,
    private val hapticOutput: HapticOutput,
    private val clock: Clock,
    config: FinderConfig = FinderConfig(),
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val yawProvider: () -> Float? = { null },
) : FeedbackEngine {
    constructor(
        context: Context,
        scope: CoroutineScope,
        clock: Clock = AndroidClock(),
        config: FinderConfig = FinderConfig(),
        yawProvider: () -> Float? = { null },
    ) : this(
        scope = scope,
        toneOutput = AudioTrackToneOutput(),
        hapticOutput = VibratorHapticOutput(context.applicationContext),
        clock = clock,
        config = config,
        dispatcher = Dispatchers.Default,
        yawProvider = yawProvider,
    )

    private val _isMuted = MutableStateFlow(false)
    override val isMuted: StateFlow<Boolean> = _isMuted.asStateFlow()

    @Volatile
    private var currentConfig: FinderConfig = config

    @Volatile
    private var latestResult: FinderResult? = null
    private var feedbackJob: Job? = null
    private var lastHapticMs: Long? = null

    override fun start() {
        if (feedbackJob?.isActive == true) return
        toneOutput.start()
        feedbackJob = scope.launch(dispatcher) {
            while (isActive) {
                val result = latestResult
                if (result == null) {
                    delay(IDLE_POLL_MS)
                    continue
                }

                val activeConfig = currentConfig
                val liveYaw = yawProvider()
                val effectiveResult = if (liveYaw != null) {
                    result.copy(
                        pointerRelativeAngle = FinderMath.relativeAngleDeg(
                            result.targetAbsoluteAzimuth,
                            liveYaw.toDouble(),
                        ),
                    )
                } else {
                    result
                }
                val params = FeedbackCalculator.calculate(effectiveResult, activeConfig)
                if (params.shouldVibrate) {
                    val nowMs = clock.elapsedRealtimeMs()
                    val canVibrate = lastHapticMs?.let { nowMs - it >= activeConfig.minHapticIntervalMs } != false
                    if (canVibrate) {
                        hapticOutput.vibrate(params.isVeryClose)
                        lastHapticMs = nowMs
                    }
                }

                if (!_isMuted.value) {
                    val pcm = FeedbackCalculator.generateTonePcm(
                        freqHz = params.frequencyHz,
                        durationMs = params.beepDurationMs,
                        addHarmonic = params.addHarmonic,
                    )
                    toneOutput.write(pcm)
                    delay((params.intervalMs - params.beepDurationMs).coerceAtLeast(MIN_AUDIBLE_PAUSE_MS))
                } else {
                    delay(params.intervalMs.coerceAtLeast(MIN_MUTED_PAUSE_MS))
                }
            }
        }
    }

    override fun stop() {
        feedbackJob?.cancel()
        feedbackJob = null
        hapticOutput.cancel()
        toneOutput.stop()
    }

    override fun updateSignal(result: FinderResult?) {
        latestResult = result
    }

    override fun updateConfig(config: FinderConfig) {
        currentConfig = config
    }

    override fun toggleMute() {
        _isMuted.value = !_isMuted.value
    }

    private companion object {
        const val IDLE_POLL_MS = 150L
        const val MIN_AUDIBLE_PAUSE_MS = 35L
        const val MIN_MUTED_PAUSE_MS = 80L
    }
}
