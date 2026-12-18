package com.findmydevices.core.port

import com.findmydevices.core.model.BleAdvertisingPacket
import kotlinx.coroutines.flow.Flow

/**
 * 底层全量 BLE 扫描抽象。
 * 冷流：订阅即启动一次扫描，取消收集即停止扫描。
 */
interface BleScanner {
    fun scanPackets(): Flow<BleAdvertisingPacket>
}
