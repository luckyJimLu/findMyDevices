package com.findmydevices.core.state

import com.findmydevices.core.model.FinderConfig
import com.findmydevices.core.model.ScannedBleDevice
import com.findmydevices.core.profile.DeviceMatcher

/**
 * 维护最近窗口内发现的 BLE 设备，预置并保留系统已配对 BLE 设备，
 * 保留粘性名称/画像元数据，并按“系统历史 > 激活画像 > 有名设备 > 首次发现顺序”稳定排列（不随实时 RSSI 跳动）。
 */
class ScannedDeviceCache(
    private val staleTimeoutMs: Long = FinderConfig().staleDeviceTimeoutMs,
) {
    private val entries = LinkedHashMap<String, ScannedBleDevice>()
    private val orderByMac = HashMap<String, Long>()
    private var nextOrder = 0L

    fun seedHistoryDevices(historyDevices: List<ScannedBleDevice>): List<ScannedBleDevice> {
        for (device in historyDevices) {
            val normalizedMac = DeviceMatcher.normalizeMac(device.macAddress)
            if (normalizedMac.isBlank()) continue
            if (!orderByMac.containsKey(normalizedMac)) {
                orderByMac[normalizedMac] = nextOrder++
            }
            if (!entries.containsKey(normalizedMac)) {
                entries[normalizedMac] = device.copy(
                    macAddress = normalizedMac,
                    rssi = null,
                    lastSeenMs = 0L,
                )
            }
        }
        return sortedSnapshot()
    }

    fun upsertAndPrune(device: ScannedBleDevice, nowMs: Long): List<ScannedBleDevice> {
        val normalizedMac = DeviceMatcher.normalizeMac(device.macAddress)
        if (!orderByMac.containsKey(normalizedMac)) {
            orderByMac[normalizedMac] = nextOrder++
        }
        val incoming = device.copy(macAddress = normalizedMac)
        entries[normalizedMac] = mergeMetadata(entries[normalizedMac], incoming)

        val iterator = entries.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            val item = entry.value
            if (item.lastSeenMs > 0L && nowMs - item.lastSeenMs > staleTimeoutMs) {
                if (item.isSystemPairedHistory) {
                    entry.setValue(item.copy(rssi = null, lastSeenMs = 0L))
                } else {
                    iterator.remove()
                }
            }
        }

        return sortedSnapshot()
    }

    fun updateLiveRssiIfPresent(macAddress: String, rssi: Int, nowMs: Long): List<ScannedBleDevice> {
        val normalizedMac = DeviceMatcher.normalizeMac(macAddress)
        val existing = entries[normalizedMac] ?: return sortedSnapshot()
        entries[normalizedMac] = existing.copy(rssi = rssi, lastSeenMs = nowMs)
        return sortedSnapshot()
    }

    fun clear() {
        entries.clear()
        orderByMac.clear()
        nextOrder = 0L
    }

    private fun sortedSnapshot(): List<ScannedBleDevice> =
        entries.values.sortedWith(
            compareByDescending<ScannedBleDevice> { it.isSystemPairedHistory }
                .thenByDescending { it.matchesActiveProfile }
                .thenByDescending { it.hasKnownName }
                .thenBy { orderByMac[it.macAddress] ?: Long.MAX_VALUE },
        )

    private fun mergeMetadata(
        existing: ScannedBleDevice?,
        incoming: ScannedBleDevice,
    ): ScannedBleDevice {
        if (existing == null) return incoming
        val keepExistingName = existing.hasKnownName && !incoming.hasKnownName
        return incoming.copy(
            displayName = if (keepExistingName) existing.displayName else incoming.displayName,
            hasKnownName = existing.hasKnownName || incoming.hasKnownName,
            matchesActiveProfile = existing.matchesActiveProfile || incoming.matchesActiveProfile,
            isSystemPairedHistory = existing.isSystemPairedHistory || incoming.isSystemPairedHistory,
            historySourceLabel = incoming.historySourceLabel ?: existing.historySourceLabel,
        )
    }
}
