package com.findmydevices.core.port

import kotlinx.coroutines.flow.Flow

/**
 * 连接态 GATT 主动读取的远端 RSSI 采样。
 */
data class ConnectedRssiSample(
    val macAddress: String,
    val rssi: Int,
    val timestampMs: Long,
)

/**
 * 当已配对/已连接的 BLE 设备停止发广播时，通过 GATT `readRemoteRssi()` 轮询信号的兜底通道。
 * 冷流：订阅即建立 LE GATT 连接并周期读取 RSSI，取消收集立即断开并释放 GATT 资源。
 */
interface ConnectedRssiPoller {
    fun pollRssi(macAddress: String, intervalMs: Long): Flow<ConnectedRssiSample>
}
