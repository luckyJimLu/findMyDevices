package com.findmydevices.feedback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import com.findmydevices.core.algorithm.FeedbackCalculator
import com.findmydevices.core.port.AudioDeviceRinger
import com.findmydevices.core.port.Clock
import com.findmydevices.core.profile.DeviceMatcher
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

internal interface TargetedAudioOutput {
    fun isTargetConnected(normalizedMac: String): Boolean

    fun startForTarget(normalizedMac: String): Boolean

    fun write(pcm: ShortArray): Boolean

    fun stop()
}

/**
 * 仅向指定已连接蓝牙 A2DP 设备路由音频的 [AudioTrack] 输出实现（目标未连接时绝不回退手机外放）。
 */
internal class A2dpAudioTrackOutput(
    context: Context,
    private val sampleRate: Int = FeedbackCalculator.DEFAULT_SAMPLE_RATE,
) : TargetedAudioOutput {
    private val audioManager =
        context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val trackLock = Any()
    private var audioTrack: AudioTrack? = null
    private var minBufferShorts: Int = 0

    override fun isTargetConnected(normalizedMac: String): Boolean =
        findTargetDevice(normalizedMac) != null

    override fun startForTarget(normalizedMac: String): Boolean {
        val targetDevice = findTargetDevice(normalizedMac) ?: return false
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuf <= 0) return false

        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setBufferSizeInBytes(minBuf)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        }.getOrNull() ?: return false

        val routed = runCatching { track.setPreferredDevice(targetDevice) }.getOrDefault(false)
        if (!routed) {
            releaseTrackSafely(track)
            return false
        }

        val started = runCatching { track.play() }.isSuccess
        if (!started) {
            releaseTrackSafely(track)
            return false
        }

        synchronized(trackLock) {
            val previous = audioTrack
            audioTrack = track
            minBufferShorts = ((minBuf + 1) / 2).coerceAtLeast(1)
            previous?.let(::releaseTrackSafely)
        }
        return true
    }

    override fun write(pcm: ShortArray): Boolean {
        if (pcm.isEmpty()) return true
        val track: AudioTrack
        val minShorts: Int
        synchronized(trackLock) {
            track = audioTrack ?: return false
            minShorts = minBufferShorts
        }
        val payload = if (pcm.size < minShorts) {
            ShortArray(minShorts).also { padded ->
                pcm.copyInto(padded)
            }
        } else {
            pcm
        }
        val written = runCatching {
            track.write(payload, 0, payload.size, AudioTrack.WRITE_BLOCKING)
        }.getOrDefault(-1)
        if (written < 0) {
            stop()
            return false
        }
        return true
    }

    override fun stop() {
        val track = synchronized(trackLock) {
            val existing = audioTrack
            audioTrack = null
            minBufferShorts = 0
            existing
        } ?: return
        releaseTrackSafely(track)
    }

    private fun findTargetDevice(normalizedMac: String): AudioDeviceInfo? {
        val outputs = runCatching {
            audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        }.getOrNull() ?: return null
        val a2dpDevices = outputs.filter { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }
        val exactMatch = a2dpDevices.firstOrNull { info ->
            DeviceMatcher.normalizeMac(info.address) == normalizedMac
        }
        if (exactMatch != null) return exactMatch
        return if (a2dpDevices.size == 1 && a2dpDevices.single().address.isNullOrBlank()) {
            a2dpDevices.single()
        } else {
            null
        }
    }

    private fun releaseTrackSafely(track: AudioTrack) {
        runCatching {
            track.pause()
            track.flush()
            track.release()
        }
    }
}

/**
 * 面向已连接经典蓝牙音频设备的渐强双脉冲扫频寻物播放器。
 * 默认 6 个周期从 15% 渐强至 100%，60 秒自动停止，目标断开即停。
 */
class AndroidAudioDeviceRinger internal constructor(
    private val scope: CoroutineScope,
    private val output: TargetedAudioOutput,
    private val clock: Clock,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val maxDurationMs: Long = DEFAULT_MAX_DURATION_MS,
) : AudioDeviceRinger {
    constructor(
        context: Context,
        scope: CoroutineScope,
        clock: Clock = AndroidClock(),
    ) : this(
        scope = scope,
        output = A2dpAudioTrackOutput(context.applicationContext),
        clock = clock,
        dispatcher = Dispatchers.Default,
        maxDurationMs = DEFAULT_MAX_DURATION_MS,
    )

    private val _ringingMacAddress = MutableStateFlow<String?>(null)
    override val ringingMacAddress: StateFlow<String?> = _ringingMacAddress.asStateFlow()

    private var ringJob: Job? = null

    override fun startRinging(macAddress: String): Boolean {
        val normalizedMac = DeviceMatcher.normalizeMac(macAddress)
        if (normalizedMac.isBlank()) return false

        stopRinging()
        if (!output.startForTarget(normalizedMac)) {
            return false
        }

        _ringingMacAddress.value = normalizedMac
        val startMs = clock.elapsedRealtimeMs()
        ringJob = scope.launch(dispatcher) {
            try {
                var cycle = 0
                while (isActive && clock.elapsedRealtimeMs() - startMs < maxDurationMs) {
                    if (!output.isTargetConnected(normalizedMac)) break
                    val gain = FeedbackCalculator.calculateRingRampGain(cycle, RAMP_CYCLES)
                    val chirp = FeedbackCalculator.generateFinderChirpPcm(gain = gain)
                    if (!output.write(chirp)) break
                    delay(DOUBLE_CHIRP_GAP_MS)
                    if (!output.isTargetConnected(normalizedMac)) break
                    if (!output.write(chirp)) break
                    delay(CYCLE_PAUSE_MS)
                    cycle += 1
                }
            } finally {
                output.stop()
                if (_ringingMacAddress.value == normalizedMac) {
                    _ringingMacAddress.value = null
                }
            }
        }
        return true
    }

    override fun stopRinging() {
        val activeJob = ringJob
        ringJob = null
        activeJob?.cancel()
        output.stop()
        _ringingMacAddress.value = null
    }

    private companion object {
        const val DEFAULT_MAX_DURATION_MS = 60_000L
        const val RAMP_CYCLES = 6
        const val DOUBLE_CHIRP_GAP_MS = 90L
        const val CYCLE_PAUSE_MS = 550L
    }
}
