package com.findmydevices.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.findmydevices.core.model.CalibrationPresets
import com.findmydevices.core.model.CalibrationSettings
import com.findmydevices.core.model.SavedTargetDevice
import com.findmydevices.core.port.CalibrationStorage
import com.findmydevices.core.port.DeviceStorage
import com.findmydevices.core.profile.DeviceMatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.deviceFinderDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "device_finder_prefs",
)

/**
 * 基于 Jetpack Preferences DataStore 的目标设备与校准参数本地持久化实现。
 */
class DataStoreDeviceStorage internal constructor(
    private val dataStore: DataStore<Preferences>,
) : DeviceStorage, CalibrationStorage {
    constructor(context: Context) : this(context.applicationContext.deviceFinderDataStore)

    override val savedTargetFlow: Flow<SavedTargetDevice?> = dataStore.data.map { prefs ->
        val rawMac = prefs[Keys.SAVED_MAC]
        if (rawMac.isNullOrBlank()) {
            null
        } else {
            val normalizedMac = DeviceMatcher.normalizeMac(rawMac)
            val name = prefs[Keys.SAVED_NAME]?.takeIf { it.isNotBlank() } ?: FALLBACK_DEVICE_NAME
            SavedTargetDevice(macAddress = normalizedMac, deviceName = name)
        }
    }

    override val calibrationFlow: Flow<CalibrationSettings> = dataStore.data.map { prefs ->
        val preset = CalibrationPresets.byIdOrDefault(prefs[Keys.CALIBRATION_PRESET_ID])
        CalibrationSettings(
            presetId = preset.id,
            customRefRssiAt1m = prefs[Keys.CALIBRATION_CUSTOM_REF_RSSI],
        )
    }

    override suspend fun saveTargetDevice(macAddress: String, deviceName: String) {
        val normalizedMac = DeviceMatcher.normalizeMac(macAddress)
        if (normalizedMac.isBlank()) return
        val normalizedName = deviceName.trim().ifBlank { FALLBACK_DEVICE_NAME }
        dataStore.edit { prefs ->
            prefs[Keys.SAVED_MAC] = normalizedMac
            prefs[Keys.SAVED_NAME] = normalizedName
        }
    }

    override suspend fun clearSavedDevice() {
        dataStore.edit { prefs ->
            prefs.remove(Keys.SAVED_MAC)
            prefs.remove(Keys.SAVED_NAME)
        }
    }

    override suspend fun saveCalibration(settings: CalibrationSettings) {
        dataStore.edit { prefs ->
            prefs[Keys.CALIBRATION_PRESET_ID] = settings.presetId.name
            val customRef = settings.customRefRssiAt1m
            if (customRef != null) {
                prefs[Keys.CALIBRATION_CUSTOM_REF_RSSI] = customRef
            } else {
                prefs.remove(Keys.CALIBRATION_CUSTOM_REF_RSSI)
            }
        }
    }

    private object Keys {
        val SAVED_MAC = stringPreferencesKey("saved_target_mac")
        val SAVED_NAME = stringPreferencesKey("saved_target_name")
        val CALIBRATION_PRESET_ID = stringPreferencesKey("calibration_preset_id")
        val CALIBRATION_CUSTOM_REF_RSSI = doublePreferencesKey("calibration_custom_ref_rssi")
    }

    private companion object {
        const val FALLBACK_DEVICE_NAME = "未知设备"
    }
}
