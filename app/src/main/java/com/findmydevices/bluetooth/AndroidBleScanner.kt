package com.findmydevices.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.findmydevices.core.model.BleAdvertisingPacket
import com.findmydevices.core.port.BleScanner
import com.findmydevices.core.port.Clock
import com.findmydevices.data.AndroidClock
import com.findmydevices.permissions.BlePermissionPolicy
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/**
 * 基于 Android [BluetoothLeScanner] 的前台单次全量低延迟扫描适配器。
 */
class AndroidBleScanner(
    context: Context,
    private val clock: Clock = AndroidClock(),
) : BleScanner {
    private val appContext = context.applicationContext

    override fun scanPackets(): Flow<BleAdvertisingPacket> = callbackFlow {
        val scanPerm = BlePermissionPolicy.scanPermission()
        if (!hasPermission(scanPerm)) {
            close()
            return@callbackFlow
        }

        val bluetoothManager =
            appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = bluetoothManager?.adapter
        val scanner = if (adapter?.isEnabled == true) adapter.bluetoothLeScanner else null
        if (scanner == null) {
            close()
            return@callbackFlow
        }

        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                trySend(result.toAdvertisingPacket())
            }

            override fun onBatchScanResults(results: MutableList<ScanResult>) {
                for (result in results) {
                    trySend(result.toAdvertisingPacket())
                }
            }
        }

        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        val started = runCatching { startScanSafely(scanner, settings, callback) }.getOrDefault(false)
        if (!started) {
            close()
            return@callbackFlow
        }

        awaitClose {
            if (hasPermission(scanPerm)) {
                runCatching { stopScanSafely(scanner, callback) }
            }
        }
    }

    private fun ScanResult.toAdvertisingPacket(): BleAdvertisingPacket {
        val recordName = scanRecord?.deviceName?.trim()?.takeIf { it.isNotEmpty() }
        val deviceName = recordName ?: readDeviceNameIfPermitted(this)
        val serviceUuids = scanRecord?.serviceUuids
            ?.map { it.uuid.toString() }
            ?.toSet()
            ?: emptySet()

        return BleAdvertisingPacket(
            macAddress = device.address,
            deviceName = deviceName,
            rssi = rssi,
            serviceUuids = serviceUuids,
            timestampMs = clock.elapsedRealtimeMs(),
        )
    }

    private fun readDeviceNameIfPermitted(result: ScanResult): String? {
        val connectPerm = BlePermissionPolicy.connectPermissionOrNull()
        if (connectPerm != null && !hasPermission(connectPerm)) return null
        return runCatching { readDeviceNameSafely(result) }.getOrNull()
    }

    private fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(appContext, permission) ==
            PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    private fun startScanSafely(
        scanner: BluetoothLeScanner,
        settings: ScanSettings,
        callback: ScanCallback,
    ): Boolean {
        scanner.startScan(null, settings, callback)
        return true
    }

    @SuppressLint("MissingPermission")
    private fun stopScanSafely(
        scanner: BluetoothLeScanner,
        callback: ScanCallback,
    ) {
        scanner.stopScan(callback)
    }

    @SuppressLint("MissingPermission")
    private fun readDeviceNameSafely(result: ScanResult): String? =
        result.device.alias?.trim()?.takeIf { it.isNotEmpty() }
            ?: result.device.name?.trim()?.takeIf { it.isNotEmpty() }
}
