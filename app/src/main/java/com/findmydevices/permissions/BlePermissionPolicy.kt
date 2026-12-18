package com.findmydevices.permissions

import android.Manifest
import android.os.Build

sealed interface BlePermissionState {
    data object Granted : BlePermissionState
    data class Missing(val missingPermissions: List<String>) : BlePermissionState
}

/**
 * 近场 BLE 扫描与历史设备读取所需的运行时权限策略（兼容 Android 11 / API 30 与 Android 12+ / API 31+）。
 */
object BlePermissionPolicy {
    fun requiredRuntimePermissions(sdkInt: Int = Build.VERSION.SDK_INT): List<String> =
        if (sdkInt >= Build.VERSION_CODES.S) {
            listOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT,
            )
        } else {
            listOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }

    fun scanPermission(sdkInt: Int = Build.VERSION.SDK_INT): String =
        if (sdkInt >= Build.VERSION_CODES.S) {
            Manifest.permission.BLUETOOTH_SCAN
        } else {
            Manifest.permission.ACCESS_FINE_LOCATION
        }

    fun connectPermissionOrNull(sdkInt: Int = Build.VERSION.SDK_INT): String? =
        if (sdkInt >= Build.VERSION_CODES.S) {
            Manifest.permission.BLUETOOTH_CONNECT
        } else {
            null
        }

    fun evaluate(
        grantedPermissions: Set<String>,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): BlePermissionState {
        val missing = requiredRuntimePermissions(sdkInt).filterNot { it in grantedPermissions }
        return if (missing.isEmpty()) {
            BlePermissionState.Granted
        } else {
            BlePermissionState.Missing(missing)
        }
    }
}
