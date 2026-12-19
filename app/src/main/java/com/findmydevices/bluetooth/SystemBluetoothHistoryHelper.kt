package com.findmydevices.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import androidx.core.content.ContextCompat
import com.findmydevices.core.model.DeviceProfile
import com.findmydevices.core.model.HistoricalBleDevice
import com.findmydevices.core.port.KnownDeviceHistoryProvider
import com.findmydevices.core.profile.DeviceMatcher
import com.findmydevices.permissions.BlePermissionPolicy

internal data class HistoryCandidate(
    val macAddress: String,
    val name: String?,
    val isBleCapable: Boolean,
    val isConnectedAudioOutput: Boolean = false,
)

/**
 * 读取系统已配对设备、后台 GATT 已连接设备与已连接蓝牙 A2DP 音频输出，
 * 保留全量历史名称并标记 BLE 能力、音频连接态与 [DeviceProfile] 匹配度。
 */
class SystemBluetoothHistoryHelper(
    context: Context,
) : KnownDeviceHistoryProvider {
    private val appContext = context.applicationContext

    override fun getKnownDevices(profile: DeviceProfile): List<HistoricalBleDevice> {
        if (!hasConnectPermission()) return emptyList()
        val bluetoothManager =
            appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
                ?: return emptyList()
        val adapter = bluetoothManager.adapter ?: return emptyList()

        val (connectedAudioMacs, fallbackConnectedAudioNames) = readConnectedA2dpOutputs()
        val bonded = readBondedDevices(adapter, connectedAudioMacs, fallbackConnectedAudioNames)
        val connectedGatt = readConnectedGattDevices(bluetoothManager, connectedAudioMacs, fallbackConnectedAudioNames)
        return mergeHistoryCandidates(bonded = bonded, connectedGatt = connectedGatt, profile = profile)
    }

    private fun readConnectedA2dpOutputs(): Pair<Set<String>, Set<String>> {
        val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return emptySet<String>() to emptySet()
        val macs = LinkedHashSet<String>()
        val fallbackNames = LinkedHashSet<String>()
        val outputs = runCatching { audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS) }.getOrNull()
            ?: return emptySet<String>() to emptySet()
        for (device in outputs) {
            if (device.type != AudioDeviceInfo.TYPE_BLUETOOTH_A2DP) continue
            val normalizedMac = DeviceMatcher.normalizeMac(device.address)
            if (normalizedMac.isNotBlank()) {
                macs.add(normalizedMac)
            } else {
                val productName = device.productName?.toString()?.trim()?.lowercase().orEmpty()
                if (productName.isNotEmpty()) {
                    fallbackNames.add(productName)
                }
            }
        }
        return macs to fallbackNames
    }

    private fun hasConnectPermission(): Boolean {
        val connectPerm = BlePermissionPolicy.connectPermissionOrNull() ?: return true
        return ContextCompat.checkSelfPermission(appContext, connectPerm) ==
            PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission")
    private fun readBondedDevices(
        adapter: BluetoothAdapter,
        connectedAudioMacs: Set<String>,
        fallbackConnectedAudioNames: Set<String>,
    ): List<HistoryCandidate> =
        try {
            adapter.bondedDevices?.map { device ->
                val resolvedName = resolveDeviceName(device)
                HistoryCandidate(
                    macAddress = device.address,
                    name = resolvedName,
                    isBleCapable = device.type != BluetoothDevice.DEVICE_TYPE_CLASSIC,
                    isConnectedAudioOutput = isMatchingConnectedAudioOutput(
                        macAddress = device.address,
                        deviceName = resolvedName,
                        connectedAudioMacs = connectedAudioMacs,
                        fallbackConnectedAudioNames = fallbackConnectedAudioNames,
                    ),
                )
            }.orEmpty()
        } catch (_: SecurityException) {
            emptyList()
        }

    @SuppressLint("MissingPermission")
    private fun readConnectedGattDevices(
        bluetoothManager: BluetoothManager,
        connectedAudioMacs: Set<String>,
        fallbackConnectedAudioNames: Set<String>,
    ): List<HistoryCandidate> =
        try {
            bluetoothManager.getConnectedDevices(BluetoothProfile.GATT).map { device ->
                val resolvedName = resolveDeviceName(device)
                HistoryCandidate(
                    macAddress = device.address,
                    name = resolvedName,
                    isBleCapable = true,
                    isConnectedAudioOutput = isMatchingConnectedAudioOutput(
                        macAddress = device.address,
                        deviceName = resolvedName,
                        connectedAudioMacs = connectedAudioMacs,
                        fallbackConnectedAudioNames = fallbackConnectedAudioNames,
                    ),
                )
            }
        } catch (_: SecurityException) {
            emptyList()
        }

    @SuppressLint("MissingPermission")
    private fun resolveDeviceName(device: BluetoothDevice): String? =
        device.alias?.trim()?.takeIf { it.isNotEmpty() }
            ?: device.name?.trim()?.takeIf { it.isNotEmpty() }
}

internal fun isMatchingConnectedAudioOutput(
    macAddress: String,
    deviceName: String?,
    connectedAudioMacs: Set<String>,
    fallbackConnectedAudioNames: Set<String>,
): Boolean {
    val normalizedMac = DeviceMatcher.normalizeMac(macAddress)
    if (normalizedMac.isNotBlank() && normalizedMac in connectedAudioMacs) return true
    if (fallbackConnectedAudioNames.isEmpty()) return false
    val normalizedName = deviceName?.trim()?.lowercase().orEmpty()
    return normalizedName.isNotEmpty() && normalizedName in fallbackConnectedAudioNames
}

internal fun mergeHistoryCandidates(
    bonded: List<HistoryCandidate>,
    connectedGatt: List<HistoryCandidate>,
    profile: DeviceProfile,
): List<HistoricalBleDevice> {
    val result = LinkedHashMap<String, HistoricalBleDevice>()

    fun appendCandidates(entries: List<HistoryCandidate>, sourceLabel: String) {
        for (entry in entries) {
            val normalizedMac = DeviceMatcher.normalizeMac(entry.macAddress)
            if (normalizedMac.isBlank()) continue
            val existing = result[normalizedMac]
            if (existing != null) {
                val upgradedBle = existing.isBleCapable || entry.isBleCapable
                val upgradedAudio = existing.isConnectedAudioOutput || entry.isConnectedAudioOutput
                if (upgradedBle != existing.isBleCapable || upgradedAudio != existing.isConnectedAudioOutput) {
                    result[normalizedMac] = existing.copy(
                        isBleCapable = upgradedBle,
                        isConnectedAudioOutput = upgradedAudio,
                    )
                }
                continue
            }
            val cleanName = entry.name?.trim()?.takeIf { it.isNotEmpty() }
            result[normalizedMac] = HistoricalBleDevice(
                macAddress = normalizedMac,
                name = cleanName ?: "已配对设备",
                sourceLabel = sourceLabel,
                matchesActiveProfile = DeviceMatcher.matchesName(cleanName, profile),
                isBleCapable = entry.isBleCapable,
                isConnectedAudioOutput = entry.isConnectedAudioOutput,
            )
        }
    }

    appendCandidates(bonded, "系统已配对")
    appendCandidates(connectedGatt, "后台已连接")
    return result.values.toList()
}
