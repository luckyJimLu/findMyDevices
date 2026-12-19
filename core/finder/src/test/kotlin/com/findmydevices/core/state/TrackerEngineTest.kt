package com.findmydevices.core.state

import com.findmydevices.core.model.BleAdvertisingPacket
import com.findmydevices.core.model.CalibrationPresetId
import com.findmydevices.core.model.CalibrationSettings
import com.findmydevices.core.model.FinderState
import com.findmydevices.core.model.HistoricalBleDevice
import com.findmydevices.core.model.SavedTargetDevice
import com.findmydevices.core.model.ScannedBleDevice
import com.findmydevices.core.port.ConnectedRssiSample
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TrackerEngineTest {
    private fun TestScope.createEngine(
        storage: FakeDeviceStorage = FakeDeviceStorage(),
        history: List<HistoricalBleDevice> = emptyList(),
        historyProvider: FakeHistoryProvider = FakeHistoryProvider(history),
        scanner: FakeBleScanner = FakeBleScanner(),
        yawSource: FakeYawSource = FakeYawSource(),
        feedback: FakeFeedbackEngine = FakeFeedbackEngine(),
        clock: FakeClock = FakeClock(),
        calibrationStorage: FakeCalibrationStorage? = null,
        connectedRssiPoller: FakeConnectedRssiPoller? = null,
        audioDeviceRinger: FakeAudioDeviceRinger? = null,
    ): TrackerEngine = TrackerEngine(
        scope = backgroundScope,
        bleScanner = scanner,
        historyProvider = historyProvider,
        yawSource = yawSource,
        feedbackEngine = feedback,
        deviceStorage = storage,
        clock = clock,
        calibrationStorage = calibrationStorage,
        connectedRssiPoller = connectedRssiPoller,
        audioDeviceRinger = audioDeviceRinger,
    )

    @Test
    fun coldStart_withSavedTarget_locksImmediatelyWithoutRedundantSave() = runTest {
        val storage = FakeDeviceStorage(SavedTargetDevice("aa:bb:cc:dd:ee:01", "Fitbit Air"))
        val engine = createEngine(
            storage = storage,
            history = listOf(HistoricalBleDevice("11:22:33:44:55:66", "Other", "系统已配对")),
        )

        runCurrent()

        assertFalse(engine.isInitializing.value)
        assertEquals(SavedTargetDevice("AA:BB:CC:DD:EE:01", "Fitbit Air"), engine.lockedDevice.value)
        assertEquals(0, storage.saveCalls)
    }

    @Test
    fun coldStart_withSingleHistoryAndNoSaved_autoLocksAndPersistsUppercaseMac() = runTest {
        val storage = FakeDeviceStorage(null)
        val engine = createEngine(
            storage = storage,
            history = listOf(HistoricalBleDevice("aa:bb:cc:dd:ee:01", "Fitbit Air", "系统已配对")),
        )

        runCurrent()

        assertFalse(engine.isInitializing.value)
        assertEquals(SavedTargetDevice("AA:BB:CC:DD:EE:01", "Fitbit Air"), engine.lockedDevice.value)
        assertEquals(1, storage.saveCalls)
    }

    @Test
    fun coldStart_withMultipleHistoryAndNoSaved_staysUnlocked() = runTest {
        val storage = FakeDeviceStorage(null)
        val engine = createEngine(
            storage = storage,
            history = listOf(
                HistoricalBleDevice("AA:BB:CC:DD:EE:01", "Fitbit Air", "系统已配对"),
                HistoricalBleDevice("AA:BB:CC:DD:EE:02", "Fitbit Charge", "后台已连接"),
            ),
        )

        runCurrent()

        assertFalse(engine.isInitializing.value)
        assertNull(engine.lockedDevice.value)
        assertEquals(0, storage.saveCalls)
    }

    @Test
    fun forgetSavedDevice_suppressesAutoRelockAndDoesNotRestartScan() = runTest {
        val storage = FakeDeviceStorage(null)
        val scanner = FakeBleScanner()
        val feedback = FakeFeedbackEngine()
        val engine = createEngine(
            storage = storage,
            history = listOf(HistoricalBleDevice("AA:BB:CC:DD:EE:01", "Fitbit Air", "系统已配对")),
            scanner = scanner,
            feedback = feedback,
        )

        runCurrent()
        engine.startSession()
        runCurrent()
        assertEquals("AA:BB:CC:DD:EE:01", engine.lockedDevice.value?.macAddress)

        engine.forgetSavedDevice()
        runCurrent()
        storage.pushExternal(null)
        runCurrent()

        assertNull(engine.lockedDevice.value)
        assertNull(engine.finderResult.value)
        assertEquals(FinderState.SEARCHING, engine.finderState.value)
        assertNull(feedback.lastSignal)
        assertEquals(1, storage.clearCalls)
        assertEquals(1, scanner.startCount)
        assertEquals(0, scanner.stopCount)
    }

    @Test
    fun switchingDevices_keepsSingleBleScanRunning() = runTest {
        val storage = FakeDeviceStorage(SavedTargetDevice("AA:00:00:00:00:01", "Device 1"))
        val scanner = FakeBleScanner()
        val engine = createEngine(storage = storage, scanner = scanner)
        runCurrent()

        engine.startSession()
        runCurrent()

        val second = ScannedBleDevice(
            macAddress = "AA:00:00:00:00:02",
            displayName = "Fitbit Charge",
            rssi = -58,
            matchesActiveProfile = true,
            isSystemPairedHistory = false,
            historySourceLabel = null,
            lastSeenMs = 1_500L,
        )
        engine.lockAndSaveDevice(second)
        runCurrent()

        assertEquals(SavedTargetDevice("AA:00:00:00:00:02", "Fitbit Charge"), engine.lockedDevice.value)
        assertEquals(1, scanner.startCount)
        assertEquals(0, scanner.stopCount)
    }

    @Test
    fun scanPackets_matchLockedTargetCaseInsensitivelyAndIgnoreOtherDevicesForTracking() = runTest {
        val storage = FakeDeviceStorage(SavedTargetDevice("AA:BB:CC:DD:EE:FF", "Fitbit Air"))
        val scanner = FakeBleScanner()
        val yawSource = FakeYawSource(initialYawDeg = 90f)
        val feedback = FakeFeedbackEngine()
        val engine = createEngine(
            storage = storage,
            scanner = scanner,
            yawSource = yawSource,
            feedback = feedback,
        )
        runCurrent()
        engine.startSession()
        runCurrent()

        scanner.emit(
            BleAdvertisingPacket(
                macAddress = "11:22:33:44:55:66",
                deviceName = "Other BLE",
                rssi = -40,
                timestampMs = 1_200L,
            ),
        )
        runCurrent()
        assertEquals(1, engine.scannedDevices.value.size)
        assertNull(engine.finderResult.value)
        assertEquals(FinderState.SEARCHING, engine.finderState.value)

        scanner.emit(
            BleAdvertisingPacket(
                macAddress = "aa:bb:cc:dd:ee:ff",
                deviceName = "Fitbit Air",
                rssi = -62,
                serviceUuids = setOf("0000fd62-0000-1000-8000-00805f9b34fb"),
                timestampMs = 1_500L,
            ),
        )
        runCurrent()

        assertEquals(2, engine.scannedDevices.value.size)
        assertNotNull(engine.finderResult.value)
        assertEquals(FinderState.CALIBRATING_DIR, engine.finderState.value)
        assertEquals(engine.finderResult.value, feedback.lastSignal)
    }

    @Test
    fun mutedNearFieldSignal_continuesUpdatingResultStateAndFeedback() = runTest {
        val storage = FakeDeviceStorage(SavedTargetDevice("AA:BB:CC:DD:EE:FF", "Fitbit Air"))
        val scanner = FakeBleScanner()
        val feedback = FakeFeedbackEngine()
        val engine = createEngine(storage = storage, scanner = scanner, feedback = feedback)
        runCurrent()

        engine.startSession()
        runCurrent()
        engine.toggleMute()
        assertTrue(engine.isMuted.value)

        repeat(20) { index ->
            scanner.emit(
                BleAdvertisingPacket(
                    macAddress = "AA:BB:CC:DD:EE:FF",
                    deviceName = "Fitbit Air",
                    rssi = -44,
                    timestampMs = 1_000L + index * 100L,
                ),
            )
            runCurrent()
        }

        assertTrue(engine.finderResult.value?.isNearField == true)
        assertEquals(FinderState.PROXIMITY_ALERT, engine.finderState.value)
        assertTrue(feedback.lastSignal?.isNearField == true)
    }

    @Test
    fun stopSession_stopsScannerYawAndFeedback_andCanResumeLater() = runTest {
        val scanner = FakeBleScanner()
        val yawSource = FakeYawSource()
        val feedback = FakeFeedbackEngine()
        val engine = createEngine(scanner = scanner, yawSource = yawSource, feedback = feedback)
        runCurrent()

        engine.startSession()
        engine.startSession()
        runCurrent()
        assertEquals(1, scanner.startCount)
        assertEquals(1, yawSource.startCount)
        assertEquals(1, feedback.startCount)

        engine.stopSession()
        runCurrent()
        assertEquals(1, scanner.stopCount)
        assertEquals(1, yawSource.stopCount)
        assertEquals(1, feedback.stopCount)

        engine.startSession()
        runCurrent()
        assertEquals(2, scanner.startCount)
        assertEquals(2, yawSource.startCount)
        assertEquals(2, feedback.startCount)
    }

    @Test
    fun nonProfilePairedDevice_displaysSystemPairedNameEvenWhenPacketHasNoName() = runTest {
        val storage = FakeDeviceStorage(null)
        val scanner = FakeBleScanner()
        val nonProfilePaired = HistoricalBleDevice(
            macAddress = "22:33:44:55:66:77",
            name = "Pixel Buds Pro",
            sourceLabel = "系统已配对",
            matchesActiveProfile = false,
        )
        val engine = createEngine(
            storage = storage,
            history = listOf(nonProfilePaired),
            scanner = scanner,
        )
        runCurrent()

        assertNull(engine.lockedDevice.value)

        engine.startSession()
        runCurrent()
        scanner.emit(
            BleAdvertisingPacket(
                macAddress = "22:33:44:55:66:77",
                deviceName = null,
                rssi = -60,
                timestampMs = 1_200L,
            ),
        )
        runCurrent()

        val item = engine.scannedDevices.value.single()
        assertEquals("Pixel Buds Pro", item.displayName)
        assertTrue(item.hasKnownName)
        assertTrue(item.isSystemPairedHistory)
        assertEquals("系统已配对", item.historySourceLabel)
        assertFalse(item.matchesActiveProfile)
    }

    @Test
    fun subsequentUnnamedPacket_doesNotErasePreviouslySeenDeviceName() = runTest {
        val scanner = FakeBleScanner()
        val engine = createEngine(scanner = scanner)
        runCurrent()

        engine.startSession()
        runCurrent()
        scanner.emit(
            BleAdvertisingPacket(
                macAddress = "33:44:55:66:77:88",
                deviceName = "Fitbit Charge 6",
                rssi = -64,
                timestampMs = 1_100L,
            ),
        )
        runCurrent()
        scanner.emit(
            BleAdvertisingPacket(
                macAddress = "33:44:55:66:77:88",
                deviceName = null,
                rssi = -61,
                timestampMs = 1_400L,
            ),
        )
        runCurrent()

        val item = engine.scannedDevices.value.single()
        assertEquals("Fitbit Charge 6", item.displayName)
        assertTrue(item.hasKnownName)
        assertTrue(item.matchesActiveProfile)
        assertEquals(-61, item.rssi)
    }

    @Test
    fun calibrationPresetAndOneMeterCalibration_recomputeDistanceAndPersist() = runTest {
        val storage = FakeDeviceStorage(SavedTargetDevice("AA:BB:CC:DD:EE:FF", "Fitbit Air"))
        val calibrationStorage = FakeCalibrationStorage()
        val scanner = FakeBleScanner()
        val feedback = FakeFeedbackEngine()
        val engine = createEngine(
            storage = storage,
            scanner = scanner,
            feedback = feedback,
            calibrationStorage = calibrationStorage,
        )
        runCurrent()

        assertFalse(engine.calibrateAtOneMeter())

        engine.startSession()
        runCurrent()
        repeat(25) { idx ->
            scanner.emit(
                BleAdvertisingPacket(
                    macAddress = "AA:BB:CC:DD:EE:FF",
                    deviceName = "Fitbit Air",
                    rssi = -76,
                    timestampMs = 1_000L + idx * 150L,
                ),
            )
            runCurrent()
        }

        val initialDist = engine.finderResult.value!!.estimatedDistance
        assertTrue(initialDist > 1.5)

        engine.selectCalibrationPreset(CalibrationPresetId.BAND_TRACKER)
        runCurrent()
        val bandDist = engine.finderResult.value!!.estimatedDistance
        assertTrue("Expected BandTracker preset distance < initialDist", bandDist < initialDist)
        assertEquals(CalibrationPresetId.BAND_TRACKER, engine.calibrationSettings.value.presetId)
        assertEquals(-72.0, feedback.lastConfig?.refRssiAt1m ?: 0.0, 1e-6)

        assertTrue(engine.calibrateAtOneMeter())
        runCurrent()
        assertEquals(1.0, engine.finderResult.value!!.estimatedDistance, 0.05)
        assertEquals(
            engine.calibrationSettings.value,
            CalibrationSettings(
                presetId = CalibrationPresetId.BAND_TRACKER,
                customRefRssiAt1m = engine.finderResult.value!!.filteredRssi,
            ),
        )

        engine.resetCalibration()
        runCurrent()
        assertNull(engine.calibrationSettings.value.customRefRssiAt1m)
        assertEquals(-72.0, engine.activeConfig.value.refRssiAt1m, 1e-6)
    }

    @Test
    fun coldStart_preSeedsAllPairedDevicesWithBleFirstAndMarksClassicNonBle() = runTest {
        val storage = FakeDeviceStorage(null)
        val history = listOf(
            HistoricalBleDevice("04:88:E2:DE:A8:35", "Powerbeats Wireless", "系统已配对", matchesActiveProfile = false, isBleCapable = false, isConnectedAudioOutput = true),
            HistoricalBleDevice("2A:07:98:4D:36:F1", "Selfie", "系统已配对", matchesActiveProfile = false, isBleCapable = true),
        )
        val engine = createEngine(storage = storage, history = history)
        runCurrent()

        assertEquals(2, engine.scannedDevices.value.size)
        val bleDevice = engine.scannedDevices.value[0]
        val classicDevice = engine.scannedDevices.value[1]
        assertEquals("2A:07:98:4D:36:F1", bleDevice.macAddress)
        assertTrue(bleDevice.isBleCapable)
        assertNull(bleDevice.rssi)

        assertEquals("04:88:E2:DE:A8:35", classicDevice.macAddress)
        assertEquals("Powerbeats Wireless", classicDevice.displayName)
        assertTrue(classicDevice.isSystemPairedHistory)
        assertFalse(classicDevice.isBleCapable)
        assertTrue(classicDevice.isConnectedAudioOutput)
        assertNull(classicDevice.rssi)
    }

    @Test
    fun startSession_refreshesSystemHistoryOnForegroundResume() = runTest {
        val provider = FakeHistoryProvider(
            listOf(
                HistoricalBleDevice("2A:07:98:4D:36:F1", "Selfie", "系统已配对", matchesActiveProfile = false, isBleCapable = true),
            ),
        )
        val engine = createEngine(storage = FakeDeviceStorage(null), historyProvider = provider)
        runCurrent()
        assertEquals(1, engine.scannedDevices.value.size)

        engine.startSession()
        runCurrent()
        engine.stopSession()
        runCurrent()

        provider.devices = listOf(
            HistoricalBleDevice("2A:07:98:4D:36:F1", "Selfie", "系统已配对", matchesActiveProfile = false, isBleCapable = true),
            HistoricalBleDevice("04:88:E2:DE:A8:35", "Powerbeats Wireless", "系统已配对", matchesActiveProfile = false, isBleCapable = false, isConnectedAudioOutput = true),
            HistoricalBleDevice("AA:BB:CC:DD:EE:99", "Fitbit Charge", "系统已配对", matchesActiveProfile = true, isBleCapable = true),
        )
        engine.startSession()
        runCurrent()

        assertEquals(
            listOf("AA:BB:CC:DD:EE:99", "2A:07:98:4D:36:F1", "04:88:E2:DE:A8:35"),
            engine.scannedDevices.value.map { it.macAddress },
        )
        assertFalse(engine.scannedDevices.value.last().isBleCapable)
        assertNull(engine.lockedDevice.value)

        // Removing Powerbeats from system history removes it on next resume
        engine.stopSession()
        runCurrent()
        provider.devices = listOf(
            HistoricalBleDevice("2A:07:98:4D:36:F1", "Selfie", "系统已配对", matchesActiveProfile = false, isBleCapable = true),
            HistoricalBleDevice("AA:BB:CC:DD:EE:99", "Fitbit Charge", "系统已配对", matchesActiveProfile = true, isBleCapable = true),
        )
        engine.startSession()
        runCurrent()

        assertEquals(2, engine.scannedDevices.value.size)
        assertTrue(engine.scannedDevices.value.none { it.macAddress == "04:88:E2:DE:A8:35" })
    }

    @Test
    fun lockAndSaveDevice_ignoresNonBleClassicDevice() = runTest {
        val storage = FakeDeviceStorage(null)
        val engine = createEngine(storage = storage)
        runCurrent()

        engine.lockAndSaveDevice(
            ScannedBleDevice(
                macAddress = "04:88:E2:DE:A8:35",
                displayName = "Powerbeats Wireless",
                rssi = null,
                matchesActiveProfile = false,
                isSystemPairedHistory = true,
                historySourceLabel = "系统已配对",
                lastSeenMs = 0L,
                isBleCapable = false,
                isConnectedAudioOutput = true,
            ),
        )
        runCurrent()

        assertNull(engine.lockedDevice.value)
        assertEquals(0, storage.saveCalls)
    }

    @Test
    fun toggleAudioRing_startsStopsSilencesBleFeedbackAndStopsOnSessionPauseOrLock() = runTest {
        val beatsMac = "04:88:E2:DE:A8:35"
        val bleMac = "AA:BB:CC:DD:EE:11"
        val ringer = FakeAudioDeviceRinger()
        val feedback = FakeFeedbackEngine()
        val scanner = FakeBleScanner()
        val storage = FakeDeviceStorage(SavedTargetDevice(bleMac, "Fitbit Air"))
        val provider = FakeHistoryProvider(
            listOf(
                HistoricalBleDevice(beatsMac, "Powerbeats Wireless", "系统已配对", matchesActiveProfile = false, isBleCapable = false, isConnectedAudioOutput = true),
            ),
        )
        val engine = createEngine(
            storage = storage,
            historyProvider = provider,
            scanner = scanner,
            feedback = feedback,
            audioDeviceRinger = ringer,
        )
        runCurrent()
        engine.startSession()
        runCurrent()

        val beatsDevice = engine.scannedDevices.value.single()
        assertFalse(
            engine.toggleAudioRing(
                beatsDevice.copy(isConnectedAudioOutput = false),
            ),
        )
        assertEquals(0, ringer.startCount)

        // Start ringing on connected Classic audio device
        assertTrue(engine.toggleAudioRing(beatsDevice))
        assertEquals(1, ringer.startCount)
        assertEquals(beatsMac, engine.ringingDeviceMac.value)
        assertNull(feedback.lastSignal)

        // Incoming BLE packets do not push feedback while ringing audio
        val historySizeBeforePacket = feedback.signalHistory.size
        scanner.emit(BleAdvertisingPacket(bleMac, "Fitbit Air", rssi = -60, timestampMs = 1_500L))
        runCurrent()
        assertEquals(historySizeBeforePacket, feedback.signalHistory.size)

        // Toggling same MAC stops ringing
        assertFalse(engine.toggleAudioRing(beatsDevice))
        assertEquals(1, ringer.stopCount)
        assertNull(engine.ringingDeviceMac.value)

        // Start again and verify stopSession stops ringing
        assertTrue(engine.toggleAudioRing(beatsDevice))
        assertEquals(beatsMac, engine.ringingDeviceMac.value)
        engine.stopSession()
        runCurrent()
        assertEquals(2, ringer.stopCount)
        assertNull(engine.ringingDeviceMac.value)

        // Start again and verify locking a BLE device stops ringing
        engine.startSession()
        runCurrent()
        assertTrue(engine.toggleAudioRing(beatsDevice))
        engine.lockAndSaveDevice(
            ScannedBleDevice(
                macAddress = "AA:BB:CC:DD:EE:22",
                displayName = "Fitbit Charge",
                rssi = -65,
                matchesActiveProfile = true,
                isSystemPairedHistory = false,
                historySourceLabel = null,
                lastSeenMs = 2_000L,
                isBleCapable = true,
            ),
        )
        runCurrent()
        assertEquals(3, ringer.stopCount)
        assertNull(engine.ringingDeviceMac.value)
    }

    @Test
    fun silentPairedBleDevice_pollsGattRssi_andStopsWhenPassiveResumesOrSessionStops() = runTest {
        val mac = "2A:07:98:4D:36:F1"
        val clock = FakeClock(nowMs = 1_000L)
        val storage = FakeDeviceStorage(SavedTargetDevice(mac, "Selfie"))
        val scanner = FakeBleScanner()
        val feedback = FakeFeedbackEngine()
        val poller = FakeConnectedRssiPoller()
        val history = listOf(
            HistoricalBleDevice(mac, "Selfie", "系统已配对", matchesActiveProfile = false, isBleCapable = true),
        )
        val engine = createEngine(
            storage = storage,
            history = history,
            scanner = scanner,
            feedback = feedback,
            clock = clock,
            connectedRssiPoller = poller,
        )
        runCurrent()

        engine.startSession()
        runCurrent()
        assertEquals(1, poller.startCount)
        assertEquals(mac, poller.lastPolledMac)

        poller.emit(ConnectedRssiSample(mac, rssi = -63, timestampMs = 1_100L))
        runCurrent()
        assertTrue(engine.isUsingGattPolling.value)
        assertNotNull(engine.finderResult.value)
        assertEquals(-63, engine.scannedDevices.value.single().rssi)
        assertEquals(engine.finderResult.value, feedback.lastSignal)

        // Passive BLE broadcast resumes -> GATT poller stops cleanly
        clock.nowMs = 1_500L
        scanner.emit(BleAdvertisingPacket(mac, "Selfie", rssi = -60, timestampMs = 1_500L))
        runCurrent()
        assertFalse(engine.isUsingGattPolling.value)
        assertEquals(1, poller.stopCount)

        // Passive silence > bleAdSilenceFallbackMs (2000ms) -> GATT resumes
        clock.nowMs = 3_600L
        advanceTimeBy(2_100L)
        runCurrent()
        assertEquals(2, poller.startCount)

        // stopSession cancels GATT cleanly
        engine.stopSession()
        runCurrent()
        assertEquals(2, poller.stopCount)
        assertFalse(engine.isUsingGattPolling.value)
    }

    @Test
    fun forgetSavedDevice_stopsGattPollerWithoutLeak() = runTest {
        val mac = "2A:07:98:4D:36:F1"
        val storage = FakeDeviceStorage(SavedTargetDevice(mac, "Selfie"))
        val poller = FakeConnectedRssiPoller()
        val history = listOf(
            HistoricalBleDevice(mac, "Selfie", "系统已配对", matchesActiveProfile = false, isBleCapable = true),
        )
        val engine = createEngine(
            storage = storage,
            history = history,
            connectedRssiPoller = poller,
        )
        runCurrent()
        engine.startSession()
        runCurrent()
        assertEquals(1, poller.startCount)

        engine.forgetSavedDevice()
        runCurrent()
        assertEquals(1, poller.stopCount)
        assertFalse(engine.isUsingGattPolling.value)
        assertNull(engine.lockedDevice.value)
    }

    @Test
    fun resetDirectionCalibration_clearsDirectionAndEntersCalibratingWithoutDroppingTargetOrScan() = runTest {
        val mac = "AA:BB:CC:DD:EE:FF"
        val storage = FakeDeviceStorage(SavedTargetDevice(mac, "Fitbit Air"))
        val scanner = FakeBleScanner()
        val yawSource = FakeYawSource()
        val feedback = FakeFeedbackEngine()
        val engine = createEngine(
            storage = storage,
            scanner = scanner,
            yawSource = yawSource,
            feedback = feedback,
        )
        runCurrent()
        engine.startSession()
        runCurrent()

        var nowMs = 1_000L
        for (step in 0 until 12) {
            val yaw = (step * 30).toFloat()
            val rssi = if (step == 3) -58 else -76
            yawSource.setYaw(yaw)
            scanner.emit(BleAdvertisingPacket(mac, "Fitbit Air", rssi = rssi, timestampMs = nowMs))
            runCurrent()
            nowMs += 200L
        }

        val beforeReset = engine.finderResult.value!!
        assertEquals(FinderState.TRACKING, engine.finderState.value)
        assertTrue(beforeReset.directionConfidence >= 0.45)

        engine.resetDirectionCalibration()
        runCurrent()

        val afterReset = engine.finderResult.value!!
        assertEquals(mac, engine.lockedDevice.value?.macAddress)
        assertEquals(1, scanner.startCount)
        assertEquals(0, scanner.stopCount)
        assertEquals(beforeReset.filteredRssi, afterReset.filteredRssi, 1e-6)
        assertEquals(beforeReset.estimatedDistance, afterReset.estimatedDistance, 1e-6)
        assertEquals(0.0, afterReset.directionConfidence, 1e-6)
        assertEquals(0.0, afterReset.targetAbsoluteAzimuth, 1e-6)
        assertEquals(0.0, afterReset.pointerRelativeAngle, 1e-6)
        assertTrue(afterReset.sectorHeatList.all { it == -1f })
        assertEquals(FinderState.CALIBRATING_DIR, engine.finderState.value)
        assertEquals(afterReset, feedback.lastSignal)
    }

    @Test
    fun refreshDevices_syncsHistoryPrunesStaleKeepsLiveAndDoesNotRestartActiveScan() = runTest {
        val p1Mac = "AA:BB:CC:DD:EE:01"
        val p2Mac = "AA:BB:CC:DD:EE:02"
        val nOldMac = "11:22:33:44:55:01"
        val nNewMac = "11:22:33:44:55:02"
        val clock = FakeClock(nowMs = 1_000L)
        val scanner = FakeBleScanner()
        val historyProvider = FakeHistoryProvider(
            listOf(
                HistoricalBleDevice(p1Mac, "Fitbit Air", "系统已配对", matchesActiveProfile = true, isBleCapable = true),
            ),
        )
        val engine = createEngine(
            storage = FakeDeviceStorage(SavedTargetDevice(p1Mac, "Fitbit Air")),
            historyProvider = historyProvider,
            scanner = scanner,
            clock = clock,
        )
        runCurrent()
        engine.startSession()
        runCurrent()

        scanner.emit(BleAdvertisingPacket(p1Mac, "Fitbit Air", rssi = -60, timestampMs = 1_000L))
        scanner.emit(BleAdvertisingPacket(nOldMac, "Old Nearby", rssi = -72, timestampMs = 1_000L))
        runCurrent()

        clock.nowMs = 10_000L
        scanner.emit(BleAdvertisingPacket(nNewMac, "Fresh Nearby", rssi = -68, timestampMs = 10_000L))
        runCurrent()

        clock.nowMs = 15_000L
        historyProvider.devices = historyProvider.devices + HistoricalBleDevice(
            p2Mac,
            "New Paired Audio",
            "系统已配对",
            matchesActiveProfile = false,
            isBleCapable = false,
            isConnectedAudioOutput = true,
        )
        val beforeResult = engine.finderResult.value
        val beforeState = engine.finderState.value

        engine.refreshDevices()
        runCurrent()

        assertEquals(1, scanner.startCount)
        assertEquals(0, scanner.stopCount)
        val byMac = engine.scannedDevices.value.associateBy { it.macAddress }
        assertNull(byMac[nOldMac])
        assertEquals(-68, byMac[nNewMac]?.rssi)
        assertTrue(byMac.containsKey(p1Mac))
        assertNull(byMac[p1Mac]?.rssi)
        assertTrue(byMac.containsKey(p2Mac))
        assertEquals(true, byMac[p2Mac]?.isConnectedAudioOutput)
        assertEquals(p1Mac, engine.lockedDevice.value?.macAddress)
        assertEquals(beforeResult, engine.finderResult.value)
        assertEquals(beforeState, engine.finderState.value)
    }

    @Test
    fun refreshDevices_recoversStoppedScanWhenSessionActiveAndSkipsWhenInactive() = runTest {
        val scanner = FakeBleScanner().apply { closeImmediately = true }
        val engine = createEngine(scanner = scanner)
        runCurrent()

        // Session not active -> must not start scan
        engine.refreshDevices()
        runCurrent()
        assertEquals(0, scanner.startCount)

        // Start session while scanner closes immediately (e.g. Bluetooth was off)
        engine.startSession()
        runCurrent()
        assertEquals(1, scanner.startCount)
        assertEquals(1, scanner.stopCount)

        // Scanner becomes available -> refreshDevices recovers scan
        scanner.closeImmediately = false
        engine.refreshDevices()
        runCurrent()
        assertEquals(2, scanner.startCount)
        assertEquals(1, scanner.stopCount)

        scanner.emit(BleAdvertisingPacket("11:22:33:44:55:99", "Recovered Device", rssi = -64, timestampMs = 1_500L))
        runCurrent()
        assertTrue(engine.scannedDevices.value.any { it.macAddress == "11:22:33:44:55:99" })

        // Calling refreshDevices again while scan is active must NOT restart it
        engine.refreshDevices()
        runCurrent()
        assertEquals(2, scanner.startCount)
        assertEquals(1, scanner.stopCount)
    }

    @Test
    fun refreshDevices_keepsAudioRingingWhenStillConnectedAndStopsWhenDisconnected() = runTest {
        val a1Mac = "04:88:E2:DE:A8:35"
        val historyProvider = FakeHistoryProvider(
            listOf(
                HistoricalBleDevice(
                    a1Mac,
                    "Powerbeats Wireless",
                    "系统已配对",
                    matchesActiveProfile = false,
                    isBleCapable = false,
                    isConnectedAudioOutput = true,
                ),
            ),
        )
        val ringer = FakeAudioDeviceRinger()
        val engine = createEngine(
            storage = FakeDeviceStorage(null),
            historyProvider = historyProvider,
            audioDeviceRinger = ringer,
        )
        runCurrent()

        val audioDevice = engine.scannedDevices.value.single()
        assertTrue(engine.toggleAudioRing(audioDevice))
        assertEquals(a1Mac, engine.ringingDeviceMac.value)

        // Still connected -> keep ringing
        engine.refreshDevices()
        runCurrent()
        assertEquals(a1Mac, engine.ringingDeviceMac.value)
        assertEquals(0, ringer.stopCount)

        // Disconnected -> stop ringing
        historyProvider.devices = listOf(
            HistoricalBleDevice(
                a1Mac,
                "Powerbeats Wireless",
                "系统已配对",
                matchesActiveProfile = false,
                isBleCapable = false,
                isConnectedAudioOutput = false,
            ),
        )
        engine.refreshDevices()
        runCurrent()
        assertNull(engine.ringingDeviceMac.value)
        assertEquals(1, ringer.stopCount)
    }
}
