package com.findmydevices.core.model

/**
 * 描述一类可寻 BLE 设备的识别特征，用于替代硬编码的品牌判断。
 */
data class DeviceProfile(
    val id: String,
    val displayName: String,
    val serviceUuids: Set<String>,
    val nameKeywords: Set<String>,
)

/**
 * 内置设备画像预设。
 */
object DeviceProfiles {
    val Fitbit = DeviceProfile(
        id = "fitbit",
        displayName = "Fitbit",
        serviceUuids = setOf("0000fd62-0000-1000-8000-00805f9b34fb"),
        nameKeywords = setOf("Fitbit", "Air", "Charge", "Inspire"),
    )
}
