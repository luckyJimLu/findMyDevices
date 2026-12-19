package com.findmydevices.core.state

import com.findmydevices.core.model.HistoricalBleDevice
import com.findmydevices.core.model.SavedTargetDevice
import com.findmydevices.core.profile.DeviceMatcher

/**
 * 三级预锁定漏斗的决策结果。
 */
sealed interface InitialLockDecision {
    data object ShowPicker : InitialLockDecision

    data class Lock(
        val device: SavedTargetDevice,
        val shouldPersist: Boolean,
    ) : InitialLockDecision
}

/**
 * P1（本地记忆）→ P2（冷启动系统历史激活画像唯一命中）→ P3（弹出选择器）。
 */
object InitialLockDecider {
    fun decide(
        savedTarget: SavedTargetDevice?,
        knownHistory: List<HistoricalBleDevice>,
        allowColdStartAutoLock: Boolean,
    ): InitialLockDecision {
        if (savedTarget != null) {
            return InitialLockDecision.Lock(
                device = savedTarget.copy(macAddress = DeviceMatcher.normalizeMac(savedTarget.macAddress)),
                shouldPersist = false,
            )
        }

        if (allowColdStartAutoLock) {
            val profileMatches = knownHistory.filter { it.isBleCapable && it.matchesActiveProfile }
            if (profileMatches.size == 1) {
                val only = profileMatches.first()
                return InitialLockDecision.Lock(
                    device = SavedTargetDevice(
                        macAddress = DeviceMatcher.normalizeMac(only.macAddress),
                        deviceName = only.name,
                    ),
                    shouldPersist = true,
                )
            }
        }

        return InitialLockDecision.ShowPicker
    }
}
