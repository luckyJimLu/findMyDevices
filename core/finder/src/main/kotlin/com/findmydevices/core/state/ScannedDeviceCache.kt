package com.findmydevices.core.state

import com.findmydevices.core.model.FinderConfig
import com.findmydevices.core.model.ScannedBleDevice
import com.findmydevices.core.profile.DeviceMatcher

/**
 * 维护最近窗口内发现的 BLE 设备，预置并增量同步系统已配对（BLE 与纯经典蓝牙）及后台连接设备，
 * 保留粘性名称/画像元数据，并按“系统历史 > BLE 可测距 > 已连接音频 > 激活画像 > 有名设备 > 首次发现顺序”稳定排列。
 */
class ScannedDeviceCache(
    private val staleTimeoutMs: Long = FinderConfig().staleDeviceTimeoutMs,
) {
    private val entries = LinkedHashMap<String, ScannedBleDevice>()
    private val orderByMac = HashMap<String, Long>()
    private var nextOrder = 0L

    fun seedHistoryDevices(historyDevices: List<ScannedBleDevice>): List<ScannedBleDevice> =
        syncHistoryDevices(historyDevices)

    fun syncHistoryDevices(historyDevices: List<ScannedBleDevice>): List<ScannedBleDevice> {
        val incomingByMac = LinkedHashMap<String, ScannedBleDevice>()
        for (device in historyDevices) {
            val normalizedMac = DeviceMatcher.normalizeMac(device.macAddress)
            if (normalizedMac.isBlank()) continue
            incomingByMac[normalizedMac] = device.copy(macAddress = normalizedMac)
        }

        val iterator = entries.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            val item = entry.value
            if (item.isSystemPairedHistory && !incomingByMac.containsKey(entry.key)) {
                if (item.lastSeenMs == 0L) {
                    iterator.remove()
                    orderByMac.remove(entry.key)
                } else {
                    entry.setValue(
                        item.copy(
                            isSystemPairedHistory = false,
                            historySourceLabel = null,
                            isConnectedAudioOutput = false,
                        ),
                    )
                }
            }
        }

        for ((mac, incoming) in incomingByMac) {
            if (!orderByMac.containsKey(mac)) {
                orderByMac[mac] = nextOrder++
            }
            val existing = entries[mac]
            if (existing == null) {
                entries[mac] = incoming.copy(
                    macAddress = mac,
                    rssi = null,
                    lastSeenMs = 0L,
                    isSystemPairedHistory = true,
                )
            } else {
                val hasObservedLiveBle = existing.lastSeenMs > 0L
                entries[mac] = existing.copy(
                    displayName = if (incoming.hasKnownName) incoming.displayName else existing.displayName,
                    hasKnownName = existing.hasKnownName || incoming.hasKnownName,
                    matchesActiveProfile = existing.matchesActiveProfile || incoming.matchesActiveProfile,
                    isSystemPairedHistory = true,
                    historySourceLabel = incoming.historySourceLabel ?: existing.historySourceLabel,
                    isBleCapable = if (hasObservedLiveBle) true else incoming.isBleCapable,
                    isConnectedAudioOutput = incoming.isConnectedAudioOutput,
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
        pruneStaleEntries(nowMs)
        return sortedSnapshot()
    }

    fun pruneStale(nowMs: Long): List<ScannedBleDevice> {
        pruneStaleEntries(nowMs)
        return sortedSnapshot()
    }

    private fun pruneStaleEntries(nowMs: Long) {
        val iterator = entries.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            val item = entry.value
            if (item.lastSeenMs > 0L && nowMs - item.lastSeenMs > staleTimeoutMs) {
                if (item.isSystemPairedHistory) {
                    entry.setValue(item.copy(rssi = null, lastSeenMs = 0L))
                } else {
                    iterator.remove()
                    orderByMac.remove(entry.key)
                }
            }
        }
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
                .thenByDescending { it.isBleCapable }
                .thenByDescending { it.isConnectedAudioOutput }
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
            isBleCapable = existing.isBleCapable || incoming.isBleCapable,
            isConnectedAudioOutput = existing.isConnectedAudioOutput || incoming.isConnectedAudioOutput,
        )
    }
}
