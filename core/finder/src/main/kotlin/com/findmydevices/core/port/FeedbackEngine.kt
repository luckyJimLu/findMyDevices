package com.findmydevices.core.port

import com.findmydevices.core.model.FinderConfig
import com.findmydevices.core.model.FinderResult
import kotlinx.coroutines.flow.StateFlow

/**
 * 声学蜂鸣与近场触觉反馈引擎抽象。
 */
interface FeedbackEngine {
    val isMuted: StateFlow<Boolean>

    fun start()

    fun stop()

    fun updateSignal(result: FinderResult?)

    fun updateConfig(config: FinderConfig) {}

    fun toggleMute()
}
