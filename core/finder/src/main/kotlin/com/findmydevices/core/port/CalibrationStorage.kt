package com.findmydevices.core.port

import com.findmydevices.core.model.CalibrationSettings
import kotlinx.coroutines.flow.Flow

/**
 * 家庭设备预设与 1 米实测校准参数的持久化抽象。
 */
interface CalibrationStorage {
    val calibrationFlow: Flow<CalibrationSettings>

    suspend fun saveCalibration(settings: CalibrationSettings)
}
