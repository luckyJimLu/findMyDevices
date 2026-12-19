package com.findmydevices.ui

import com.findmydevices.core.model.BleAdvertisingPacket
import com.findmydevices.core.model.CalibrationPresetId
import com.findmydevices.core.model.DeviceProfile
import com.findmydevices.core.model.DeviceProfiles
import com.findmydevices.core.model.FinderResult
import com.findmydevices.core.model.FinderState
import com.findmydevices.core.model.HistoricalBleDevice
import com.findmydevices.core.model.SavedTargetDevice
import com.findmydevices.core.model.ScannedBleDevice
import com.findmydevices.core.port.AudioDeviceRinger
import com.findmydevices.core.port.BleScanner
import com.findmydevices.core.port.Clock
import com.findmydevices.core.port.DeviceStorage
import com.findmydevices.core.port.FeedbackEngine
import com.findmydevices.core.port.KnownDeviceHistoryProvider
import com.findmydevices.core.port.YawSource
import com.findmydevices.core.profile.DeviceMatcher
import com.findmydevices.core.state.TrackerEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TrackerViewModelTest {
    private val mainDispatcher = StandardTestDispatcher()

    private class FakeBleScanner : BleScanner {
        private val packets = MutableSharedFlow<BleAdvertisingPacket>(extraBufferCapacity = 16)
        var startCount = 0
        var stopCount = 0

        override fun scanPackets(): Flow<BleAdvertisingPacket> =
            packets
                .onStart { startCount += 1 }
                .onCompletion { stopCount += 1 }

        suspend fun emit(packet: BleAdvertisingPacket) {
            packets.emit(packet)
        }
    }

    private class FakeYawSource : YawSource {
        private val _yaw = MutableStateFlow(0f)
        override val currentYawDeg: StateFlow<Float> = _yaw.asStateFlow()
        private val _unreliable = MutableStateFlow(false)
        override val isAccuracyUnreliable: StateFlow<Boolean> = _unreliable.asStateFlow()
        var startCount = 0
        var stopCount = 0

        override fun start() {
            startCount += 1
        }

        override fun stop() {
            stopCount += 1
        }
    }

    private class FakeFeedbackEngine : FeedbackEngine {
        private val _muted = MutableStateFlow(false)
        override val isMuted: StateFlow<Boolean> = _muted.asStateFlow()
        var startCount = 0
        var stopCount = 0

        override fun start() {
            startCount += 1
        }

        override fun stop() {
            stopCount += 1
        }

        override fun updateSignal(result: FinderResult?) = Unit

        override fun toggleMute() {
            _muted.value = !_muted.value
        }
    }

    private class FakeDeviceStorage(
        initial: SavedTargetDevice? = null,
    ) : DeviceStorage {
        private val _flow = MutableStateFlow(initial)
        override val savedTargetFlow: Flow<SavedTargetDevice?> = _flow.asStateFlow()

        override suspend fun saveTargetDevice(macAddress: String, deviceName: String) {
            _flow.value = SavedTargetDevice(DeviceMatcher.normalizeMac(macAddress), deviceName)
        }

        override suspend fun clearSavedDevice() {
            _flow.value = null
        }
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class FakeAudioDeviceRinger : AudioDeviceRinger {
        private val _ringingMac = MutableStateFlow<String?>(null)
        override val ringingMacAddress: StateFlow<String?> = _ringingMac.asStateFlow()

        override fun startRinging(macAddress: String): Boolean {
            _ringingMac.value = DeviceMatcher.normalizeMac(macAddress)
            return true
        }

        override fun stopRinging() {
            _ringingMac.value = null
        }
    }

    private fun createViewModel(
        storage: FakeDeviceStorage = FakeDeviceStorage(),
        history: List<HistoricalBleDevice> = emptyList(),
        historyProvider: KnownDeviceHistoryProvider = KnownDeviceHistoryProvider { _: DeviceProfile -> history },
        scanner: FakeBleScanner = FakeBleScanner(),
        yawSource: FakeYawSource = FakeYawSource(),
        feedback: FakeFeedbackEngine = FakeFeedbackEngine(),
        clock: Clock = Clock { 1_000L },
        audioDeviceRinger: AudioDeviceRinger? = null,
    ): TrackerViewModel = TrackerViewModel(
        engineFactory = { scope ->
            TrackerEngine(
                scope = scope,
                bleScanner = scanner,
                historyProvider = historyProvider,
                yawSource = yawSource,
                feedbackEngine = feedback,
                deviceStorage = storage,
                clock = clock,
                activeProfile = DeviceProfiles.Fitbit,
                audioDeviceRinger = audioDeviceRinger,
            )
        },
        activeProfileName = DeviceProfiles.Fitbit.displayName,
    )

    @Test
    fun initialization_landsOnDevicesTabWhenUnlocked() = runTest(mainDispatcher) {
        val viewModel = createViewModel(storage = FakeDeviceStorage(null))

        assertTrue(viewModel.uiState.value.isInitializing)
        assertEquals(AppTab.FINDER, viewModel.uiState.value.selectedTab)

        runCurrent()

        assertFalse(viewModel.uiState.value.isInitializing)
        assertNull(viewModel.uiState.value.lockedDevice)
        assertEquals(AppTab.DEVICES, viewModel.uiState.value.selectedTab)

        viewModel.clearForTest()
    }

    @Test
    fun selectAndForgetDevice_switchesTabsAndResetsState() = runTest(mainDispatcher) {
        val viewModel = createViewModel(
            storage = FakeDeviceStorage(null),
            history = listOf(HistoricalBleDevice("AA:BB:CC:DD:EE:01", "Fitbit Air", "系统已配对")),
        )
        runCurrent()

        assertEquals("AA:BB:CC:DD:EE:01", viewModel.uiState.value.lockedDevice?.macAddress)
        assertEquals(AppTab.FINDER, viewModel.uiState.value.selectedTab)

        viewModel.selectTab(AppTab.DEVICES)
        runCurrent()
        assertEquals(AppTab.DEVICES, viewModel.uiState.value.selectedTab)

        val next = ScannedBleDevice(
            macAddress = "11:22:33:44:55:66",
            displayName = "Fitbit Charge",
            rssi = -56,
            matchesActiveProfile = true,
            isSystemPairedHistory = false,
            historySourceLabel = null,
            lastSeenMs = 2_000L,
        )
        viewModel.selectDevice(next)
        runCurrent()

        assertEquals("11:22:33:44:55:66", viewModel.uiState.value.lockedDevice?.macAddress)
        assertEquals(AppTab.FINDER, viewModel.uiState.value.selectedTab)

        viewModel.forgetSavedDevice()
        runCurrent()

        assertNull(viewModel.uiState.value.lockedDevice)
        assertEquals(FinderState.SEARCHING, viewModel.uiState.value.finderState)
        assertEquals(AppTab.DEVICES, viewModel.uiState.value.selectedTab)

        viewModel.clearForTest()
    }

    @Test
    fun foregroundLifecycleAndClear_startsAndStopsSessionResources() = runTest(mainDispatcher) {
        val scanner = FakeBleScanner()
        val yaw = FakeYawSource()
        val feedback = FakeFeedbackEngine()
        val viewModel = createViewModel(scanner = scanner, yawSource = yaw, feedback = feedback)
        runCurrent()

        viewModel.onForegroundResume()
        runCurrent()
        assertEquals(1, scanner.startCount)
        assertEquals(1, yaw.startCount)
        assertEquals(1, feedback.startCount)

        viewModel.onForegroundPause()
        runCurrent()
        assertEquals(1, scanner.stopCount)
        assertEquals(1, yaw.stopCount)
        assertEquals(1, feedback.stopCount)

        viewModel.onForegroundResume()
        runCurrent()
        assertEquals(2, scanner.startCount)

        viewModel.clearForTest()
        runCurrent()
        assertEquals(2, scanner.stopCount)
        assertEquals(2, yaw.stopCount)
        assertEquals(2, feedback.stopCount)
    }

    @Test
    fun calibrationTabAndActions_updateUiStateAndResetDirection() = runTest(mainDispatcher) {
        val scanner = FakeBleScanner()
        val mac = "AA:BB:CC:DD:EE:FF"
        val viewModel = createViewModel(
            storage = FakeDeviceStorage(SavedTargetDevice(mac, "Fitbit Air")),
            scanner = scanner,
        )
        runCurrent()
        viewModel.onForegroundResume()
        runCurrent()

        assertEquals(AppTab.FINDER, viewModel.uiState.value.selectedTab)
        assertFalse(viewModel.uiState.value.isUsingGattPolling)
        assertEquals(CalibrationPresetId.HOME_GENERAL, viewModel.uiState.value.calibrationSettings.presetId)

        viewModel.selectTab(AppTab.CALIBRATION)
        runCurrent()
        assertEquals(AppTab.CALIBRATION, viewModel.uiState.value.selectedTab)

        viewModel.selectCalibrationPreset(CalibrationPresetId.EARBUDS)
        runCurrent()
        assertEquals(CalibrationPresetId.EARBUDS, viewModel.uiState.value.calibrationSettings.presetId)
        assertEquals(-66.0, viewModel.uiState.value.activeConfig.refRssiAt1m, 1e-6)

        assertFalse(viewModel.calibrateAtOneMeter())
        scanner.emit(BleAdvertisingPacket(mac, "Fitbit Air", rssi = -63, timestampMs = 1_500L))
        runCurrent()
        assertTrue(viewModel.calibrateAtOneMeter())
        runCurrent()
        assertTrue(viewModel.uiState.value.calibrationSettings.customRefRssiAt1m != null)

        viewModel.resetDirectionCalibration()
        runCurrent()
        val afterDirReset = viewModel.uiState.value.finderResult!!
        assertEquals(0.0, afterDirReset.directionConfidence, 1e-6)
        assertTrue(afterDirReset.sectorHeatList.all { it == -1f })
        assertEquals(FinderState.CALIBRATING_DIR, viewModel.uiState.value.finderState)

        viewModel.resetCalibration()
        runCurrent()
        assertEquals(null, viewModel.uiState.value.calibrationSettings.customRefRssiAt1m)

        viewModel.clearForTest()
    }

    @Test
    fun selectDevice_ignoresClassicOnlyDeviceAndStaysOnDevicesTab() = runTest(mainDispatcher) {
        val viewModel = createViewModel(storage = FakeDeviceStorage(null))
        runCurrent()
        assertEquals(AppTab.DEVICES, viewModel.uiState.value.selectedTab)

        viewModel.selectDevice(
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

        assertNull(viewModel.uiState.value.lockedDevice)
        assertEquals(AppTab.DEVICES, viewModel.uiState.value.selectedTab)

        viewModel.clearForTest()
    }

    @Test
    fun resumeAndDevicesTab_refreshPairedDevicesAndToggleAudioRing() = runTest(mainDispatcher) {
        var currentHistory = listOf(
            HistoricalBleDevice("2A:07:98:4D:36:F1", "Selfie", "系统已配对", matchesActiveProfile = false, isBleCapable = true),
        )
        val ringer = FakeAudioDeviceRinger()
        val viewModel = createViewModel(
            storage = FakeDeviceStorage(null),
            historyProvider = KnownDeviceHistoryProvider { currentHistory },
            audioDeviceRinger = ringer,
        )
        runCurrent()
        assertEquals(1, viewModel.uiState.value.scannedDevices.size)

        viewModel.onForegroundResume()
        runCurrent()
        viewModel.onForegroundPause()
        runCurrent()

        currentHistory = listOf(
            HistoricalBleDevice("2A:07:98:4D:36:F1", "Selfie", "系统已配对", matchesActiveProfile = false, isBleCapable = true),
            HistoricalBleDevice("04:88:E2:DE:A8:35", "Powerbeats Wireless", "系统已配对", matchesActiveProfile = false, isBleCapable = false, isConnectedAudioOutput = true),
        )
        viewModel.onForegroundResume()
        runCurrent()

        assertEquals(2, viewModel.uiState.value.scannedDevices.size)
        val beats = viewModel.uiState.value.scannedDevices[1]
        assertEquals("04:88:E2:DE:A8:35", beats.macAddress)
        assertFalse(beats.isBleCapable)
        assertTrue(beats.isConnectedAudioOutput)

        viewModel.toggleAudioRing(beats)
        runCurrent()
        assertEquals("04:88:E2:DE:A8:35", viewModel.uiState.value.ringingDeviceMac)

        viewModel.toggleAudioRing(beats)
        runCurrent()
        assertNull(viewModel.uiState.value.ringingDeviceMac)

        // Switching to DEVICES tab refreshes newly paired device without restarting session
        currentHistory = currentHistory + HistoricalBleDevice(
            "AA:BB:CC:DD:EE:88",
            "Fitbit Charge",
            "系统已配对",
            matchesActiveProfile = true,
            isBleCapable = true,
        )
        viewModel.selectTab(AppTab.FINDER)
        runCurrent()
        viewModel.selectTab(AppTab.DEVICES)
        runCurrent()

        assertEquals(3, viewModel.uiState.value.scannedDevices.size)
        assertEquals("AA:BB:CC:DD:EE:88", viewModel.uiState.value.scannedDevices.first().macAddress)

        viewModel.clearForTest()
    }

    @Test
    fun refreshDevices_updatesListGuardsDuplicateCallsAndAutoDismisses() = runTest(mainDispatcher) {
        var currentHistory = listOf(
            HistoricalBleDevice("AA:BB:CC:DD:EE:01", "Selfie", "系统已配对", isBleCapable = true),
        )
        var historyQueries = 0
        val viewModel = createViewModel(
            storage = FakeDeviceStorage(null),
            historyProvider = KnownDeviceHistoryProvider {
                historyQueries += 1
                currentHistory
            },
        )
        runCurrent()
        viewModel.onForegroundResume()
        runCurrent()

        currentHistory = currentHistory + HistoricalBleDevice(
            "AA:BB:CC:DD:EE:02",
            "Fitbit Charge",
            "系统已配对",
            matchesActiveProfile = true,
            isBleCapable = true,
        )
        val queriesBefore = historyQueries

        viewModel.refreshDevices()
        runCurrent()
        assertTrue(viewModel.uiState.value.isRefreshingDevices)
        assertEquals(queriesBefore + 1, historyQueries)
        assertTrue(viewModel.uiState.value.scannedDevices.any { it.macAddress == "AA:BB:CC:DD:EE:02" })

        // Duplicate call while refreshing is ignored
        viewModel.refreshDevices()
        runCurrent()
        assertEquals(queriesBefore + 1, historyQueries)

        // Minimum duration holds indicator until 500ms elapses
        advanceTimeBy(499L)
        runCurrent()
        assertTrue(viewModel.uiState.value.isRefreshingDevices)

        advanceTimeBy(1L)
        runCurrent()
        assertFalse(viewModel.uiState.value.isRefreshingDevices)

        // Subsequent refresh works again after auto-dismiss
        viewModel.refreshDevices()
        runCurrent()
        assertTrue(viewModel.uiState.value.isRefreshingDevices)
        assertEquals(queriesBefore + 2, historyQueries)

        viewModel.clearForTest()
    }

    @Test
    fun onForegroundPause_cancelsActiveDeviceRefreshAndResetsIndicator() = runTest(mainDispatcher) {
        val viewModel = createViewModel(storage = FakeDeviceStorage(null))
        runCurrent()
        viewModel.onForegroundResume()
        runCurrent()

        viewModel.refreshDevices()
        runCurrent()
        assertTrue(viewModel.uiState.value.isRefreshingDevices)

        viewModel.onForegroundPause()
        runCurrent()
        assertFalse(viewModel.uiState.value.isRefreshingDevices)

        viewModel.onForegroundResume()
        runCurrent()
        assertFalse(viewModel.uiState.value.isRefreshingDevices)

        viewModel.clearForTest()
    }
}
