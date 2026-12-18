package com.findmydevices.core.port

import kotlinx.coroutines.flow.StateFlow

/**
 * 手机水平偏航角（0°–360°）与传感器精度状态抽象。
 */
interface YawSource {
    val currentYawDeg: StateFlow<Float>
    val isAccuracyUnreliable: StateFlow<Boolean>

    fun start()

    fun stop()
}
