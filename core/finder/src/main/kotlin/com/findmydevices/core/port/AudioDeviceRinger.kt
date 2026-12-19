package com.findmydevices.core.port

import kotlinx.coroutines.flow.StateFlow

/**
 * 面向已连接经典音频设备（A2DP）的“播放寻物音”端口接口。
 */
interface AudioDeviceRinger {
    val ringingMacAddress: StateFlow<String?>

    fun startRinging(macAddress: String): Boolean

    fun stopRinging()
}
