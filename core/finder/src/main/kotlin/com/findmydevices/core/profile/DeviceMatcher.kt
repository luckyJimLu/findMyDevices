package com.findmydevices.core.profile

import com.findmydevices.core.model.DeviceProfile

/**
 * 依据 [DeviceProfile] 与 MAC 归一化规则判定设备匹配度。
 */
object DeviceMatcher {
    fun normalizeMac(macAddress: String): String = macAddress.trim().uppercase()

    fun isSameMac(a: String?, b: String?): Boolean {
        if (a.isNullOrBlank() || b.isNullOrBlank()) return false
        return normalizeMac(a) == normalizeMac(b)
    }

    fun matchesName(deviceName: String?, profile: DeviceProfile): Boolean {
        if (deviceName.isNullOrBlank()) return false
        return profile.nameKeywords.any { keyword ->
            keyword.isNotBlank() && deviceName.contains(keyword, ignoreCase = true)
        }
    }

    fun matchesServiceUuid(serviceUuids: Collection<String>, profile: DeviceProfile): Boolean {
        if (serviceUuids.isEmpty() || profile.serviceUuids.isEmpty()) return false
        val expected = profile.serviceUuids.map { it.trim().lowercase() }.toSet()
        return serviceUuids.any { uuid -> uuid.trim().lowercase() in expected }
    }

    fun matchesProfile(
        deviceName: String?,
        serviceUuids: Collection<String>,
        profile: DeviceProfile,
    ): Boolean = matchesName(deviceName, profile) || matchesServiceUuid(serviceUuids, profile)
}
