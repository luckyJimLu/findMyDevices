package com.findmydevices.core.port

import com.findmydevices.core.model.DeviceProfile
import com.findmydevices.core.model.HistoricalBleDevice

/**
 * 系统已配对与后台已连接蓝牙设备历史读取抽象。
 */
fun interface KnownDeviceHistoryProvider {
    fun getKnownDevices(profile: DeviceProfile): List<HistoricalBleDevice>
}
