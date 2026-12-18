package com.findmydevices.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.findmydevices.core.model.CalibrationPresetId
import com.findmydevices.core.model.CalibrationSettings
import com.findmydevices.core.model.SavedTargetDevice
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DataStoreDeviceStorageTest {
    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    @Test
    fun savedTargetFlow_savesNormalizesMacAndClears() = runTest {
        val dataStore = PreferenceDataStoreFactory.create(
            scope = backgroundScope,
        ) {
            File(tempFolder.root, "device_finder_prefs.preferences_pb")
        }
        val storage = DataStoreDeviceStorage(dataStore)

        assertNull(storage.savedTargetFlow.first())

        storage.saveTargetDevice("  aa:bb:cc:dd:ee:ff ", "Fitbit Air")
        assertEquals(
            SavedTargetDevice("AA:BB:CC:DD:EE:FF", "Fitbit Air"),
            storage.savedTargetFlow.first(),
        )

        storage.clearSavedDevice()
        assertNull(storage.savedTargetFlow.first())
    }

    @Test
    fun saveTargetDevice_ignoresBlankMacAddress() = runTest {
        val dataStore = PreferenceDataStoreFactory.create(
            scope = backgroundScope,
        ) {
            File(tempFolder.root, "device_finder_blank.preferences_pb")
        }
        val storage = DataStoreDeviceStorage(dataStore)

        storage.saveTargetDevice("   ", "Ignored")
        assertNull(storage.savedTargetFlow.first())
    }

    @Test
    fun calibrationFlow_savesPresetCustomReferenceAndResets() = runTest {
        val dataStore = PreferenceDataStoreFactory.create(
            scope = backgroundScope,
        ) {
            File(tempFolder.root, "calibration_prefs.preferences_pb")
        }
        val storage = DataStoreDeviceStorage(dataStore)

        assertEquals(CalibrationSettings(), storage.calibrationFlow.first())

        val custom = CalibrationSettings(
            presetId = CalibrationPresetId.EARBUDS,
            customRefRssiAt1m = -71.5,
        )
        storage.saveCalibration(custom)
        assertEquals(custom, storage.calibrationFlow.first())

        val reset = CalibrationSettings(presetId = CalibrationPresetId.EARBUDS, customRefRssiAt1m = null)
        storage.saveCalibration(reset)
        assertEquals(reset, storage.calibrationFlow.first())
    }
}
