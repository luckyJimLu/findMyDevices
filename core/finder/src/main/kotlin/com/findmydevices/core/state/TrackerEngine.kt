package com.findmydevices.core.state

import com.findmydevices.core.algorithm.BleDirectionFinder
import com.findmydevices.core.algorithm.FinderMath
import com.findmydevices.core.model.BleAdvertisingPacket
import com.findmydevices.core.model.CalibrationPresetId
import com.findmydevices.core.model.CalibrationSettings
import com.findmydevices.core.model.DeviceProfile
import com.findmydevices.core.model.DeviceProfiles
import com.findmydevices.core.model.FinderConfig
import com.findmydevices.core.model.FinderResult
import com.findmydevices.core.model.FinderState
import com.findmydevices.core.model.HistoricalBleDevice
import com.findmydevices.core.model.SavedTargetDevice
import com.findmydevices.core.model.ScannedBleDevice
import com.findmydevices.core.port.AudioDeviceRinger
import com.findmydevices.core.port.BleScanner
import com.findmydevices.core.port.CalibrationStorage
import com.findmydevices.core.port.Clock
import com.findmydevices.core.port.ConnectedRssiPoller
import com.findmydevices.core.port.DeviceStorage
import com.findmydevices.core.port.FeedbackEngine
import com.findmydevices.core.port.KnownDeviceHistoryProvider
import com.findmydevices.core.port.YawSource
import com.findmydevices.core.profile.DeviceMatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 寻物核心协调器：负责冷启动三级预锁定、单次全量扫描、连接态 GATT RSSI 兜底、校准配置与算法/反馈驱动。
 */
class TrackerEngine(
    private val scope: CoroutineScope,
    private val bleScanner: BleScanner,
    private val historyProvider: KnownDeviceHistoryProvider,
    private val yawSource: YawSource,
    private val feedbackEngine: FeedbackEngine,
    private val deviceStorage: DeviceStorage,
    private val clock: Clock,
    private val activeProfile: DeviceProfile = DeviceProfiles.Fitbit,
    private val config: FinderConfig = FinderConfig(),
    private val directionFinder: BleDirectionFinder = BleDirectionFinder(config),
    private val calibrationStorage: CalibrationStorage? = null,
    private val connectedRssiPoller: ConnectedRssiPoller? = null,
    private val audioDeviceRinger: AudioDeviceRinger? = null,
) {
    private val stateLock = Any()
    private val scannedDeviceCache = ScannedDeviceCache(config.staleDeviceTimeoutMs)

    @Volatile
    private var systemHistoryMap: Map<String, HistoricalBleDevice> = emptyMap()
    private var hasCompletedColdStart = false
    private var suppressAutoLock = false
    private var isSessionActive = false
    private var lastTargetPassiveAdMs: Long? = null
    private var scanJob: Job? = null
    private var gattPollJob: Job? = null

    private val _isInitializing = MutableStateFlow(true)
    val isInitializing: StateFlow<Boolean> = _isInitializing.asStateFlow()

    private val _scannedDevices = MutableStateFlow<List<ScannedBleDevice>>(emptyList())
    val scannedDevices: StateFlow<List<ScannedBleDevice>> = _scannedDevices.asStateFlow()

    private val _lockedDevice = MutableStateFlow<SavedTargetDevice?>(null)
    val lockedDevice: StateFlow<SavedTargetDevice?> = _lockedDevice.asStateFlow()

    private val _finderResult = MutableStateFlow<FinderResult?>(null)
    val finderResult: StateFlow<FinderResult?> = _finderResult.asStateFlow()

    private val _finderState = MutableStateFlow(FinderState.SEARCHING)
    val finderState: StateFlow<FinderState> = _finderState.asStateFlow()

    private val _calibrationSettings = MutableStateFlow(CalibrationSettings())
    val calibrationSettings: StateFlow<CalibrationSettings> = _calibrationSettings.asStateFlow()

    private val _activeConfig = MutableStateFlow(config)
    val activeConfig: StateFlow<FinderConfig> = _activeConfig.asStateFlow()

    private val _isUsingGattPolling = MutableStateFlow(false)
    val isUsingGattPolling: StateFlow<Boolean> = _isUsingGattPolling.asStateFlow()

    val isMuted: StateFlow<Boolean> = feedbackEngine.isMuted
    val isSensorAccuracyUnreliable: StateFlow<Boolean> = yawSource.isAccuracyUnreliable
    val currentYawDeg: StateFlow<Float> = yawSource.currentYawDeg
    val ringingDeviceMac: StateFlow<String?> = audioDeviceRinger?.ringingMacAddress ?: MutableStateFlow(null)

    init {
        if (calibrationStorage != null) {
            scope.launch {
                calibrationStorage.calibrationFlow.collect { settings ->
                    applyCalibration(settings)
                }
            }
        }

        scope.launch {
            val history = refreshSystemHistory()

            deviceStorage.savedTargetFlow.collect { saved ->
                var deviceToPersist: SavedTargetDevice? = null
                var shouldClearFeedback = false

                synchronized(stateLock) {
                    val allowColdStartAutoLock = !hasCompletedColdStart && !suppressAutoLock
                    when (val decision = InitialLockDecider.decide(saved, history, allowColdStartAutoLock)) {
                        is InitialLockDecision.Lock -> {
                            if (_lockedDevice.value?.macAddress != decision.device.macAddress) {
                                resetTrackingLocked()
                                _lockedDevice.value = decision.device
                                shouldClearFeedback = true
                                syncGattPollingLocked()
                            }
                            if (decision.shouldPersist) {
                                deviceToPersist = decision.device
                            }
                        }

                        InitialLockDecision.ShowPicker -> {
                            if (_lockedDevice.value != null) {
                                resetTrackingLocked()
                                _lockedDevice.value = null
                                shouldClearFeedback = true
                                syncGattPollingLocked()
                            }
                        }
                    }
                    hasCompletedColdStart = true
                    _isInitializing.value = false
                }

                if (shouldClearFeedback) {
                    feedbackEngine.updateSignal(null)
                }
                deviceToPersist?.let { target ->
                    deviceStorage.saveTargetDevice(target.macAddress, target.deviceName)
                }
            }
        }
    }

    fun refreshKnownDevices() {
        refreshSystemHistory(pruneStale = true)
    }

    fun refreshDevices() {
        refreshSystemHistory(pruneStale = true)
        synchronized(stateLock) {
            ensureScanRunningLocked()
        }
    }

    private fun refreshSystemHistory(pruneStale: Boolean = false): List<HistoricalBleDevice> {
        val history = historyProvider.getKnownDevices(activeProfile)
        val historyMap = history.associateBy { DeviceMatcher.normalizeMac(it.macAddress) }
        val seeded = history.map {
            ScannedBleDevice(
                macAddress = DeviceMatcher.normalizeMac(it.macAddress),
                displayName = it.name,
                rssi = null,
                matchesActiveProfile = it.matchesActiveProfile,
                isSystemPairedHistory = true,
                historySourceLabel = it.sourceLabel,
                lastSeenMs = 0L,
                hasKnownName = true,
                isBleCapable = it.isBleCapable,
                isConnectedAudioOutput = it.isConnectedAudioOutput,
            )
        }
        val nowMs = if (pruneStale) clock.elapsedRealtimeMs() else 0L
        synchronized(stateLock) {
            systemHistoryMap = historyMap
            val synced = scannedDeviceCache.syncHistoryDevices(seeded)
            _scannedDevices.value = if (pruneStale) {
                scannedDeviceCache.pruneStale(nowMs)
            } else {
                synced
            }
        }
        val activeRingMac = audioDeviceRinger?.ringingMacAddress?.value
        if (activeRingMac != null) {
            val normalizedRingMac = DeviceMatcher.normalizeMac(activeRingMac)
            if (historyMap[normalizedRingMac]?.isConnectedAudioOutput != true) {
                audioDeviceRinger.stopRinging()
            }
        }
        return history
    }

    fun startSession() {
        val shouldStart = synchronized(stateLock) {
            if (isSessionActive) return@synchronized false
            isSessionActive = true
            true
        }
        if (!shouldStart) return

        refreshSystemHistory(pruneStale = true)

        synchronized(stateLock) {
            if (!isSessionActive) return
            yawSource.start()
            feedbackEngine.start()
            ensureScanRunningLocked()
            syncGattPollingLocked()
        }
    }

    private fun ensureScanRunningLocked() {
        if (!isSessionActive) return
        if (scanJob?.isActive == true) return
        scanJob = scope.launch {
            bleScanner.scanPackets().collect { packet ->
                handlePacket(packet)
            }
        }
    }

    fun stopSession() {
        val jobsToCancel = synchronized(stateLock) {
            if (!isSessionActive && scanJob == null && gattPollJob == null) return
            isSessionActive = false
            val sJob = scanJob
            val gJob = gattPollJob
            scanJob = null
            gattPollJob = null
            _isUsingGattPolling.value = false
            sJob to gJob
        }
        jobsToCancel.first?.cancel()
        jobsToCancel.second?.cancel()
        audioDeviceRinger?.stopRinging()
        yawSource.stop()
        feedbackEngine.stop()
    }

    fun lockAndSaveDevice(device: ScannedBleDevice) {
        if (!device.isBleCapable) return
        audioDeviceRinger?.stopRinging()
        val target = SavedTargetDevice(
            macAddress = DeviceMatcher.normalizeMac(device.macAddress),
            deviceName = device.displayName,
        )
        val shouldClearFeedback = synchronized(stateLock) {
            suppressAutoLock = false
            val changed = _lockedDevice.value?.macAddress != target.macAddress
            if (changed) {
                resetTrackingLocked()
                _lockedDevice.value = target
                syncGattPollingLocked()
            }
            changed
        }
        if (shouldClearFeedback) {
            feedbackEngine.updateSignal(null)
        }
        scope.launch {
            deviceStorage.saveTargetDevice(target.macAddress, target.deviceName)
        }
    }

    fun forgetSavedDevice() {
        synchronized(stateLock) {
            suppressAutoLock = true
            resetTrackingLocked()
            _lockedDevice.value = null
            syncGattPollingLocked()
        }
        feedbackEngine.updateSignal(null)
        scope.launch {
            deviceStorage.clearSavedDevice()
        }
    }

    fun toggleAudioRing(device: ScannedBleDevice): Boolean {
        val ringer = audioDeviceRinger ?: return false
        val mac = DeviceMatcher.normalizeMac(device.macAddress)
        if (DeviceMatcher.isSameMac(ringer.ringingMacAddress.value, mac)) {
            ringer.stopRinging()
            return false
        }
        if (!device.isConnectedAudioOutput) return false
        feedbackEngine.updateSignal(null)
        return ringer.startRinging(mac)
    }

    fun toggleMute() {
        feedbackEngine.toggleMute()
    }

    fun selectCalibrationPreset(presetId: CalibrationPresetId) {
        val next = CalibrationSettings(presetId = presetId, customRefRssiAt1m = null)
        applyCalibration(next)
        persistCalibration(next)
    }

    fun calibrateAtOneMeter(): Boolean {
        val currentRssi = synchronized(stateLock) {
            _finderResult.value?.filteredRssi
        } ?: return false
        val clampedRef = currentRssi.coerceIn(MIN_CALIBRATION_RSSI_DBM, MAX_CALIBRATION_RSSI_DBM)
        val next = _calibrationSettings.value.copy(customRefRssiAt1m = clampedRef)
        applyCalibration(next)
        persistCalibration(next)
        return true
    }

    fun resetCalibration() {
        val next = _calibrationSettings.value.copy(customRefRssiAt1m = null)
        applyCalibration(next)
        persistCalibration(next)
    }

    fun resetDirectionCalibration() {
        val updatedResult = synchronized(stateLock) {
            directionFinder.resetDirection()
            val existing = _finderResult.value
            if (existing != null) {
                val cleared = existing.copy(
                    targetAbsoluteAzimuth = 0.0,
                    pointerRelativeAngle = 0.0,
                    directionConfidence = 0.0,
                    sectorHeatList = List(_activeConfig.value.sectorCount) { -1f },
                )
                _finderResult.value = cleared
                _finderState.value = FinderMath.deriveFinderState(cleared, _activeConfig.value)
                cleared
            } else {
                null
            }
        }
        if (updatedResult != null) {
            feedbackEngine.updateSignal(updatedResult)
        }
    }

    private fun applyCalibration(settings: CalibrationSettings) {
        val newConfig = settings.applyTo(config)
        val updatedResult = synchronized(stateLock) {
            _calibrationSettings.value = settings
            _activeConfig.value = newConfig
            directionFinder.updateConfig(newConfig)
            val existing = _finderResult.value
            if (existing != null) {
                val updatedDistance = FinderMath.estimateDistanceMeters(existing.filteredRssi, newConfig)
                val updated = existing.copy(
                    estimatedDistance = updatedDistance,
                    isNearField = FinderMath.isNearField(existing.filteredRssi, updatedDistance, newConfig),
                )
                _finderResult.value = updated
                _finderState.value = FinderMath.deriveFinderState(updated, newConfig)
                updated
            } else {
                null
            }
        }
        feedbackEngine.updateConfig(newConfig)
        if (updatedResult != null) {
            feedbackEngine.updateSignal(updatedResult)
        }
    }

    private fun persistCalibration(settings: CalibrationSettings) {
        val storage = calibrationStorage ?: return
        scope.launch {
            storage.saveCalibration(settings)
        }
    }

    private fun syncGattPollingLocked() {
        gattPollJob?.cancel()
        gattPollJob = null
        _isUsingGattPolling.value = false

        val poller = connectedRssiPoller ?: return
        if (!isSessionActive) return
        val target = _lockedDevice.value ?: return
        val targetMac = target.macAddress
        val isKnownBleHistory = systemHistoryMap[targetMac]?.isBleCapable == true
        val silenceMs = _activeConfig.value.bleAdSilenceFallbackMs
        val pollIntervalMs = _activeConfig.value.gattRssiPollIntervalMs

        gattPollJob = scope.launch {
            while (isActive) {
                val lastPassiveMs = synchronized(stateLock) { lastTargetPassiveAdMs }
                if (lastPassiveMs == null) {
                    if (!isKnownBleHistory) {
                        delay(silenceMs)
                        val stillNoPassive = synchronized(stateLock) { lastTargetPassiveAdMs == null }
                        if (!stillNoPassive) continue
                    }
                    break
                }
                val elapsed = clock.elapsedRealtimeMs() - lastPassiveMs
                if (elapsed >= silenceMs) break
                delay((silenceMs - elapsed).coerceAtLeast(100L))
            }

            while (isActive) {
                poller.pollRssi(targetMac, pollIntervalMs).collect { sample ->
                    val sampleTime = if (sample.timestampMs > 0L) sample.timestampMs else clock.elapsedRealtimeMs()
                    handleGattSample(targetMac, sample.rssi, sampleTime)
                }
                delay(pollIntervalMs)
            }
        }
    }

    private fun handleGattSample(targetMac: String, rssi: Int, nowMs: Long) {
        val resultToEmit = synchronized(stateLock) {
            val currentTarget = _lockedDevice.value ?: return
            if (!isSessionActive || !DeviceMatcher.isSameMac(targetMac, currentTarget.macAddress)) {
                return
            }
            val result = directionFinder.update(
                rawRssi = rssi,
                yawDeg = yawSource.currentYawDeg.value,
                timestampMs = nowMs,
            )
            _isUsingGattPolling.value = true
            _finderResult.value = result
            _finderState.value = FinderMath.deriveFinderState(result, _activeConfig.value)
            _scannedDevices.value = scannedDeviceCache.updateLiveRssiIfPresent(currentTarget.macAddress, rssi, nowMs)
            result
        }
        if (audioDeviceRinger?.ringingMacAddress?.value == null) {
            feedbackEngine.updateSignal(resultToEmit)
        }
    }

    private fun handlePacket(packet: BleAdvertisingPacket) {
        val nowMs = if (packet.timestampMs > 0L) packet.timestampMs else clock.elapsedRealtimeMs()
        val mac = DeviceMatcher.normalizeMac(packet.macAddress)
        val historyInfo = systemHistoryMap[mac]
        val resolvedName = packet.deviceName?.trim()?.takeIf { it.isNotEmpty() }
            ?: historyInfo?.name
        val hasKnownName = resolvedName != null
        val displayName = resolvedName ?: UNKNOWN_BLE_DEVICE_NAME
        val matchesProfile = DeviceMatcher.matchesProfile(
            deviceName = resolvedName,
            serviceUuids = packet.serviceUuids,
            profile = activeProfile,
        ) || (historyInfo?.matchesActiveProfile == true)

        val scanned = ScannedBleDevice(
            macAddress = mac,
            displayName = displayName,
            rssi = packet.rssi,
            matchesActiveProfile = matchesProfile,
            isSystemPairedHistory = historyInfo != null,
            historySourceLabel = historyInfo?.sourceLabel,
            lastSeenMs = nowMs,
            hasKnownName = hasKnownName,
            isBleCapable = true,
            isConnectedAudioOutput = historyInfo?.isConnectedAudioOutput == true,
        )

        val resultToEmit = synchronized(stateLock) {
            _scannedDevices.value = scannedDeviceCache.upsertAndPrune(scanned, nowMs)
            val target = _lockedDevice.value
            if (target != null && DeviceMatcher.isSameMac(mac, target.macAddress)) {
                lastTargetPassiveAdMs = nowMs
                if (_isUsingGattPolling.value || gattPollJob != null) {
                    syncGattPollingLocked()
                }
                val result = directionFinder.update(
                    rawRssi = packet.rssi,
                    yawDeg = yawSource.currentYawDeg.value,
                    timestampMs = nowMs,
                )
                _finderResult.value = result
                _finderState.value = FinderMath.deriveFinderState(result, _activeConfig.value)
                result
            } else {
                null
            }
        }

        if (resultToEmit != null && audioDeviceRinger?.ringingMacAddress?.value == null) {
            feedbackEngine.updateSignal(resultToEmit)
        }
    }

    private fun resetTrackingLocked() {
        directionFinder.reset()
        lastTargetPassiveAdMs = null
        _isUsingGattPolling.value = false
        _finderResult.value = null
        _finderState.value = FinderState.SEARCHING
    }

    private companion object {
        const val UNKNOWN_BLE_DEVICE_NAME = "未知 BLE 设备"
        const val MIN_CALIBRATION_RSSI_DBM = -95.0
        const val MAX_CALIBRATION_RSSI_DBM = -35.0
    }
}
