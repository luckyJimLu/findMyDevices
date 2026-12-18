package com.findmydevices.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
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
)

/**
 * 读取系统已配对设备与后台 GATT 已连接设备，并保留全量历史名称同时标记 BLE 能力与 [DeviceProfile] 匹配度。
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

        val bonded = readBondedDevices(adapter)
        val connectedGatt = readConnectedGattDevices(bluetoothManager)
        return mergeHistoryCandidates(bonded = bonded, connectedGatt = connectedGatt, profile = profile)
    }

    private fun hasConnectPermission(): Boolean {
        val connectPerm = BlePermissionPolicy.connectPermissionOrNull() ?: return true
        return ContextCompat.checkSelfPermission(appContext, connectPerm) ==
            PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission")
    private fun readBondedDevices(adapter: BluetoothAdapter): List<HistoryCandidate> =
        try {
            adapter.bondedDevices?.map { device ->
                HistoryCandidate(
                    macAddress = device.address,
                    name = resolveDeviceName(device),
                    isBleCapable = device.type != BluetoothDevice.DEVICE_TYPE_CLASSIC,
                )
            }.orEmpty()
        } catch (_: SecurityException) {
            emptyList()
        }

    @SuppressLint("MissingPermission")
    private fun readConnectedGattDevices(
        bluetoothManager: BluetoothManager,
    ): List<HistoryCandidate> =
        try {
            bluetoothManager.getConnectedDevices(BluetoothProfile.GATT).map { device ->
                HistoryCandidate(
                    macAddress = device.address,
                    name = resolveDeviceName(device),
                    isBleCapable = true,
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
                if (!existing.isBleCapable && entry.isBleCapable) {
                    result[normalizedMac] = existing.copy(isBleCapable = true)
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
            )
        }
    }

    appendCandidates(bonded, "系统已配对")
    appendCandidates(connectedGatt, "后台已连接")
    return result.values.toList()
}
