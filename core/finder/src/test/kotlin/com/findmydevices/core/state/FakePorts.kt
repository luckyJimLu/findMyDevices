package com.findmydevices.core.state

import com.findmydevices.core.model.BleAdvertisingPacket
import com.findmydevices.core.model.CalibrationSettings
import com.findmydevices.core.model.DeviceProfile
import com.findmydevices.core.model.FinderConfig
import com.findmydevices.core.model.FinderResult
import com.findmydevices.core.model.HistoricalBleDevice
import com.findmydevices.core.model.SavedTargetDevice
import com.findmydevices.core.port.AudioDeviceRinger
import com.findmydevices.core.port.BleScanner
import com.findmydevices.core.port.CalibrationStorage
import com.findmydevices.core.port.Clock
import com.findmydevices.core.port.ConnectedRssiPoller
import com.findmydevices.core.port.ConnectedRssiSample
import com.findmydevices.core.port.DeviceStorage
import com.findmydevices.core.port.FeedbackEngine
import com.findmydevices.core.port.KnownDeviceHistoryProvider
import com.findmydevices.core.port.YawSource
import com.findmydevices.core.profile.DeviceMatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart

class FakeClock(var nowMs: Long = 1_000L) : Clock {
    override fun elapsedRealtimeMs(): Long = nowMs
}

class FakeBleScanner : BleScanner {
    private val packets = MutableSharedFlow<BleAdvertisingPacket>(extraBufferCapacity = 64)

    var closeImmediately: Boolean = false
    var startCount: Int = 0
        private set
    var stopCount: Int = 0
        private set

    override fun scanPackets(): Flow<BleAdvertisingPacket> =
        (if (closeImmediately) emptyFlow() else packets)
            .onStart { startCount += 1 }
            .onCompletion { stopCount += 1 }

    suspend fun emit(packet: BleAdvertisingPacket) {
        packets.emit(packet)
    }
}

class FakeHistoryProvider(
    var devices: List<HistoricalBleDevice> = emptyList(),
) : KnownDeviceHistoryProvider {
    var queryCount: Int = 0
        private set

    override fun getKnownDevices(profile: DeviceProfile): List<HistoricalBleDevice> {
        queryCount += 1
        return devices
    }
}

class FakeYawSource(
    initialYawDeg: Float = 0f,
) : YawSource {
    private val _currentYawDeg = MutableStateFlow(initialYawDeg)
    override val currentYawDeg: StateFlow<Float> = _currentYawDeg.asStateFlow()

    private val _isAccuracyUnreliable = MutableStateFlow(false)
    override val isAccuracyUnreliable: StateFlow<Boolean> = _isAccuracyUnreliable.asStateFlow()

    var startCount: Int = 0
        private set
    var stopCount: Int = 0
        private set

    override fun start() {
        startCount += 1
    }

    override fun stop() {
        stopCount += 1
    }

    fun setYaw(deg: Float) {
        _currentYawDeg.value = deg
    }

    fun setUnreliable(unreliable: Boolean) {
        _isAccuracyUnreliable.value = unreliable
    }
}

class FakeFeedbackEngine : FeedbackEngine {
    private val _isMuted = MutableStateFlow(false)
    override val isMuted: StateFlow<Boolean> = _isMuted.asStateFlow()

    var startCount: Int = 0
        private set
    var stopCount: Int = 0
        private set
    var lastSignal: FinderResult? = null
        private set
    var lastConfig: FinderConfig? = null
        private set
    val signalHistory = mutableListOf<FinderResult?>()

    override fun start() {
        startCount += 1
    }

    override fun stop() {
        stopCount += 1
    }

    override fun updateSignal(result: FinderResult?) {
        lastSignal = result
        signalHistory.add(result)
    }

    override fun updateConfig(config: FinderConfig) {
        lastConfig = config
    }

    override fun toggleMute() {
        _isMuted.value = !_isMuted.value
    }
}

class FakeDeviceStorage(
    initialSaved: SavedTargetDevice? = null,
) : DeviceStorage {
    private val _savedTargetFlow = MutableStateFlow(initialSaved)
    override val savedTargetFlow: Flow<SavedTargetDevice?> = _savedTargetFlow.asStateFlow()

    var saveCalls: Int = 0
        private set
    var clearCalls: Int = 0
        private set

    override suspend fun saveTargetDevice(macAddress: String, deviceName: String) {
        saveCalls += 1
        _savedTargetFlow.value = SavedTargetDevice(DeviceMatcher.normalizeMac(macAddress), deviceName)
    }

    override suspend fun clearSavedDevice() {
        clearCalls += 1
        _savedTargetFlow.value = null
    }

    fun pushExternal(saved: SavedTargetDevice?) {
        _savedTargetFlow.value = saved
    }
}

class FakeCalibrationStorage(
    initial: CalibrationSettings = CalibrationSettings(),
) : CalibrationStorage {
    private val _calibrationFlow = MutableStateFlow(initial)
    override val calibrationFlow: Flow<CalibrationSettings> = _calibrationFlow.asStateFlow()

    var saveCalls: Int = 0
        private set

    override suspend fun saveCalibration(settings: CalibrationSettings) {
        saveCalls += 1
        _calibrationFlow.value = settings
    }
}

class FakeConnectedRssiPoller : ConnectedRssiPoller {
    private val samples = MutableSharedFlow<ConnectedRssiSample>(extraBufferCapacity = 64)

    var startCount: Int = 0
        private set
    var stopCount: Int = 0
        private set
    var lastPolledMac: String? = null
        private set

    override fun pollRssi(macAddress: String, intervalMs: Long): Flow<ConnectedRssiSample> =
        samples
            .onStart {
                startCount += 1
                lastPolledMac = macAddress
            }
            .onCompletion {
                stopCount += 1
            }

    suspend fun emit(sample: ConnectedRssiSample) {
        samples.emit(sample)
    }
}

class FakeAudioDeviceRinger(
    var canRing: (String) -> Boolean = { true },
) : AudioDeviceRinger {
    private val _ringingMacAddress = MutableStateFlow<String?>(null)
    override val ringingMacAddress: StateFlow<String?> = _ringingMacAddress.asStateFlow()

    var startCount: Int = 0
        private set
    var stopCount: Int = 0
        private set
    var lastStartedMac: String? = null
        private set

    override fun startRinging(macAddress: String): Boolean {
        val normalized = DeviceMatcher.normalizeMac(macAddress)
        if (!canRing(normalized)) return false
        startCount += 1
        lastStartedMac = normalized
        _ringingMacAddress.value = normalized
        return true
    }

    override fun stopRinging() {
        stopCount += 1
        _ringingMacAddress.value = null
    }
}
