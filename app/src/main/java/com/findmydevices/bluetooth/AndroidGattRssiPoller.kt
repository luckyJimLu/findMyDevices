package com.findmydevices.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.findmydevices.core.port.Clock
import com.findmydevices.core.port.ConnectedRssiPoller
import com.findmydevices.core.port.ConnectedRssiSample
import com.findmydevices.core.profile.DeviceMatcher
import com.findmydevices.data.AndroidClock
import com.findmydevices.permissions.BlePermissionPolicy
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 基于 Android [BluetoothGatt.readRemoteRssi] 的连接态 BLE RSSI 主动轮询适配器。
 */
class AndroidGattRssiPoller(
    context: Context,
    private val clock: Clock = AndroidClock(),
) : ConnectedRssiPoller {
    private val appContext = context.applicationContext

    override fun pollRssi(macAddress: String, intervalMs: Long): Flow<ConnectedRssiSample> = callbackFlow {
        if (!hasConnectPermission()) {
            close()
            return@callbackFlow
        }

        val bluetoothManager =
            appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = bluetoothManager?.adapter
        if (adapter == null || !adapter.isEnabled) {
            close()
            return@callbackFlow
        }

        val normalizedMac = DeviceMatcher.normalizeMac(macAddress)
        val remoteDevice = runCatching { adapter.getRemoteDevice(normalizedMac) }.getOrNull()
        if (remoteDevice == null) {
            close()
            return@callbackFlow
        }

        val pollIntervalMs = intervalMs.coerceAtLeast(MIN_POLL_INTERVAL_MS)
        var pollJob: Job? = null

        val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                    pollJob?.cancel()
                    pollJob = launch {
                        while (isActive) {
                            if (hasConnectPermission()) {
                                runCatching { readRemoteRssiSafely(gatt) }
                            }
                            delay(pollIntervalMs)
                        }
                    }
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED || status != BluetoothGatt.GATT_SUCCESS) {
                    pollJob?.cancel()
                    close()
                }
            }

            override fun onReadRemoteRssi(gatt: BluetoothGatt, rssi: Int, status: Int) {
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    trySend(
                        ConnectedRssiSample(
                            macAddress = normalizedMac,
                            rssi = rssi,
                            timestampMs = clock.elapsedRealtimeMs(),
                        ),
                    )
                }
            }
        }

        val gatt = runCatching { connectGattSafely(remoteDevice, callback) }.getOrNull()
        if (gatt == null) {
            close()
            return@callbackFlow
        }

        awaitClose {
            pollJob?.cancel()
            if (hasConnectPermission()) {
                runCatching { closeGattSafely(gatt) }
            }
        }
    }

    private fun hasConnectPermission(): Boolean {
        val connectPerm = BlePermissionPolicy.connectPermissionOrNull() ?: return true
        return ContextCompat.checkSelfPermission(appContext, connectPerm) ==
            PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission")
    private fun connectGattSafely(
        device: BluetoothDevice,
        callback: BluetoothGattCallback,
    ): BluetoothGatt? =
        device.connectGatt(
            appContext,
            false,
            callback,
            BluetoothDevice.TRANSPORT_LE,
            BluetoothDevice.PHY_LE_1M_MASK,
        )

    @SuppressLint("MissingPermission")
    private fun readRemoteRssiSafely(gatt: BluetoothGatt) {
        gatt.readRemoteRssi()
    }

    @SuppressLint("MissingPermission")
    private fun closeGattSafely(gatt: BluetoothGatt) {
        gatt.disconnect()
        gatt.close()
    }

    private companion object {
        const val MIN_POLL_INTERVAL_MS = 200L
    }
}
