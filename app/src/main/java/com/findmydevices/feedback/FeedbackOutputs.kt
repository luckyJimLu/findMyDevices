package com.findmydevices.feedback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.findmydevices.core.algorithm.FeedbackCalculator

internal interface ToneOutput {
    fun start()

    fun write(pcm: ShortArray)

    fun stop()
}

internal interface HapticOutput {
    fun vibrate(isVeryClose: Boolean)

    fun cancel()
}

/**
 * 基于 Android [AudioTrack]（44.1 kHz 单声道 16-bit PCM 流式输出）的实时音频播放器。
 */
internal class AudioTrackToneOutput(
    private val sampleRate: Int = FeedbackCalculator.DEFAULT_SAMPLE_RATE,
) : ToneOutput {
    private var audioTrack: AudioTrack? = null
    private var minBufferShorts: Int = 0

    override fun start() {
        if (audioTrack != null) return
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuf <= 0) return

        minBufferShorts = ((minBuf + 1) / 2).coerceAtLeast(1)
        audioTrack = runCatching {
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
                .apply { play() }
        }.getOrNull()
    }

    override fun write(pcm: ShortArray) {
        if (pcm.isEmpty()) return
        val track = audioTrack ?: return
        val payload = if (pcm.size < minBufferShorts) {
            ShortArray(minBufferShorts).also { padded ->
                pcm.copyInto(padded)
            }
        } else {
            pcm
        }
        runCatching {
            track.write(payload, 0, payload.size, AudioTrack.WRITE_BLOCKING)
        }.onFailure {
            stop()
        }
    }

    override fun stop() {
        val track = audioTrack ?: return
        audioTrack = null
        minBufferShorts = 0
        runCatching {
            track.pause()
            track.flush()
            track.release()
        }
    }
}

/**
 * 基于 [VibratorManager]（API 31+）与 [Vibrator]（API 30 回退）的线性马达近场触觉反馈输出。
 */
internal class VibratorHapticOutput(
    context: Context,
) : HapticOutput {
    private val vibrator: Vibrator? = run {
        val appContext = context.applicationContext
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)
                ?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    override fun vibrate(isVeryClose: Boolean) {
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        val effectId = if (isVeryClose) {
            VibrationEffect.EFFECT_HEAVY_CLICK
        } else {
            VibrationEffect.EFFECT_DOUBLE_CLICK
        }
        runCatching {
            vib.vibrate(VibrationEffect.createPredefined(effectId))
        }
    }

    override fun cancel() {
        runCatching {
            vibrator?.cancel()
        }
    }
}
