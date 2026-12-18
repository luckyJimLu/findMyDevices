package com.findmydevices.core.model

/**
 * 来自系统已配对列表或后台 GATT 已连接列表的历史蓝牙设备。
 */
data class HistoricalBleDevice(
    val macAddress: String,
    val name: String,
    val sourceLabel: String,
    val matchesActiveProfile: Boolean = true,
    val isBleCapable: Boolean = true,
)

/**
 * 底层 BLE 扫描器上抛的标准化广播包。
 */
data class BleAdvertisingPacket(
    val macAddress: String,
    val deviceName: String?,
    val rssi: Int,
    val serviceUuids: Set<String> = emptySet(),
    val timestampMs: Long,
)

/**
 * 供设备选择列表展示的实时扫描或预置历史 BLE 设备视图模型。
 * [rssi] 为 `null` 表示已配对但暂未收到被动广播（选定后将尝试连接态 GATT RSSI 轮询）。
 */
data class ScannedBleDevice(
    val macAddress: String,
    val displayName: String,
    val rssi: Int?,
    val matchesActiveProfile: Boolean,
    val isSystemPairedHistory: Boolean,
    val historySourceLabel: String?,
    val lastSeenMs: Long,
    val hasKnownName: Boolean = true,
)

/**
 * 本地持久化的目标锁定设备。
 */
data class SavedTargetDevice(
    val macAddress: String,
    val deviceName: String,
)
