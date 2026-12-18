package com.findmydevices.core.port

import com.findmydevices.core.model.SavedTargetDevice
import kotlinx.coroutines.flow.Flow

/**
 * 锁定目标设备的本地持久化抽象。
 */
interface DeviceStorage {
    val savedTargetFlow: Flow<SavedTargetDevice?>

    suspend fun saveTargetDevice(macAddress: String, deviceName: String)

    suspend fun clearSavedDevice()
}
