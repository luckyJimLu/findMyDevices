package com.findmydevices.core.port

/**
 * 单调毫秒时钟抽象，便于核心模块使用虚拟时钟进行确定性测试。
 */
fun interface Clock {
    fun elapsedRealtimeMs(): Long
}
