package com.findmydevices.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.findmydevices.core.model.CalibrationPresetId
import com.findmydevices.core.model.CalibrationSettings
import com.findmydevices.core.model.FinderConfig
import com.findmydevices.core.model.FinderResult
import com.findmydevices.core.model.FinderState
import com.findmydevices.core.model.SavedTargetDevice
import com.findmydevices.core.model.ScannedBleDevice
import com.findmydevices.core.state.TrackerEngine
import com.findmydevices.di.AppContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class AppTab {
    FINDER,
    DEVICES,
    CALIBRATION,
}

data class TrackerUiState(
    val isInitializing: Boolean = true,
    val scannedDevices: List<ScannedBleDevice> = emptyList(),
    val lockedDevice: SavedTargetDevice? = null,
    val finderResult: FinderResult? = null,
    val finderState: FinderState = FinderState.SEARCHING,
    val currentYawDeg: Float = 0f,
    val isMuted: Boolean = false,
    val isSensorAccuracyUnreliable: Boolean = false,
    val activeProfileName: String = "",
    val selectedTab: AppTab = AppTab.FINDER,
    val calibrationSettings: CalibrationSettings = CalibrationSettings(),
    val activeConfig: FinderConfig = FinderConfig(),
    val isUsingGattPolling: Boolean = false,
    val ringingDeviceMac: String? = null,
    val isRefreshingDevices: Boolean = false,
)

/**
 * 寻物界面 ViewModel：桥接 [TrackerEngine] 状态流、三 Tab 子功能导航与生命周期资源释放。
 */
class TrackerViewModel internal constructor(
    engineFactory: (CoroutineScope) -> TrackerEngine,
    private val activeProfileName: String,
) : ViewModel() {
    private val engineJob = SupervisorJob(viewModelScope.coroutineContext[Job])
    private val engineScope = CoroutineScope(viewModelScope.coroutineContext + engineJob)
    private val engine: TrackerEngine = engineFactory(engineScope)
    private val selectedTab = MutableStateFlow(AppTab.FINDER)
    private val isRefreshingDevices = MutableStateFlow(false)
    private var refreshDevicesJob: Job? = null
    private var hasAppliedInitialTab = false

    private data class EngineSnapshot(
        val isInitializing: Boolean,
        val lockedDevice: SavedTargetDevice?,
        val finderResult: FinderResult?,
        val finderState: FinderState,
        val isMuted: Boolean,
    )

    private data class EnvironmentSnapshot(
        val scannedDevices: List<ScannedBleDevice>,
        val currentYawDeg: Float,
        val isSensorAccuracyUnreliable: Boolean,
        val selectedTab: AppTab,
        val isRefreshingDevices: Boolean,
    )

    private data class CalibrationSnapshot(
        val settings: CalibrationSettings,
        val activeConfig: FinderConfig,
        val isUsingGattPolling: Boolean,
        val ringingDeviceMac: String?,
    )

    init {
        engineScope.launch {
            combine(engine.isInitializing, engine.lockedDevice) { isInit, locked ->
                isInit to locked
            }.collect { (isInit, locked) ->
                if (!isInit && !hasAppliedInitialTab) {
                    hasAppliedInitialTab = true
                    selectedTab.value = if (locked == null) AppTab.DEVICES else AppTab.FINDER
                }
            }
        }
    }

    private val engineSnapshotFlow = combine(
        engine.isInitializing,
        engine.lockedDevice,
        engine.finderResult,
        engine.finderState,
        engine.isMuted,
    ) { isInit, locked, result, state, muted ->
        EngineSnapshot(
            isInitializing = isInit,
            lockedDevice = locked,
            finderResult = result,
            finderState = state,
            isMuted = muted,
        )
    }

    private val environmentSnapshotFlow = combine(
        engine.scannedDevices,
        engine.currentYawDeg,
        engine.isSensorAccuracyUnreliable,
        selectedTab,
        isRefreshingDevices,
    ) { scanned, yaw, unreliable, tab, refreshing ->
        EnvironmentSnapshot(
            scannedDevices = scanned,
            currentYawDeg = yaw,
            isSensorAccuracyUnreliable = unreliable,
            selectedTab = tab,
            isRefreshingDevices = refreshing,
        )
    }

    private val calibrationSnapshotFlow = combine(
        engine.calibrationSettings,
        engine.activeConfig,
        engine.isUsingGattPolling,
        engine.ringingDeviceMac,
    ) { settings, config, usingGatt, ringingMac ->
        CalibrationSnapshot(
            settings = settings,
            activeConfig = config,
            isUsingGattPolling = usingGatt,
            ringingDeviceMac = ringingMac,
        )
    }

    val uiState: StateFlow<TrackerUiState> = combine(
        engineSnapshotFlow,
        environmentSnapshotFlow,
        calibrationSnapshotFlow,
    ) { engineSnap, envSnap, calSnap ->
        TrackerUiState(
            isInitializing = engineSnap.isInitializing,
            scannedDevices = envSnap.scannedDevices,
            lockedDevice = engineSnap.lockedDevice,
            finderResult = engineSnap.finderResult,
            finderState = engineSnap.finderState,
            currentYawDeg = envSnap.currentYawDeg,
            isMuted = engineSnap.isMuted,
            isSensorAccuracyUnreliable = envSnap.isSensorAccuracyUnreliable,
            activeProfileName = activeProfileName,
            selectedTab = envSnap.selectedTab,
            calibrationSettings = calSnap.settings,
            activeConfig = calSnap.activeConfig,
            isUsingGattPolling = calSnap.isUsingGattPolling,
            ringingDeviceMac = calSnap.ringingDeviceMac,
            isRefreshingDevices = envSnap.isRefreshingDevices,
        )
    }.stateIn(
        scope = engineScope,
        started = SharingStarted.Eagerly,
        initialValue = TrackerUiState(activeProfileName = activeProfileName),
    )

    fun onForegroundResume() {
        engine.startSession()
    }

    fun onForegroundPause() {
        val activeRefresh = refreshDevicesJob
        refreshDevicesJob = null
        isRefreshingDevices.value = false
        activeRefresh?.cancel()
        engine.stopSession()
    }

    fun refreshDevices() {
        if (isRefreshingDevices.value) return
        isRefreshingDevices.value = true
        val minDurationMs = engine.activeConfig.value.deviceRefreshMinDurationMs
        refreshDevicesJob = engineScope.launch {
            val currentJob = coroutineContext[Job]
            try {
                engine.refreshDevices()
                delay(minDurationMs)
            } finally {
                if (refreshDevicesJob === currentJob) {
                    refreshDevicesJob = null
                    isRefreshingDevices.value = false
                }
            }
        }
    }

    fun toggleMute() {
        engine.toggleMute()
    }

    fun selectTab(tab: AppTab) {
        if (tab == AppTab.DEVICES) {
            engine.refreshKnownDevices()
        }
        selectedTab.value = tab
    }

    fun selectDevice(device: ScannedBleDevice) {
        if (!device.isBleCapable) return
        engine.lockAndSaveDevice(device)
        selectedTab.value = AppTab.FINDER
    }

    fun toggleAudioRing(device: ScannedBleDevice) {
        engine.toggleAudioRing(device)
    }

    fun forgetSavedDevice() {
        engine.forgetSavedDevice()
        selectedTab.value = AppTab.DEVICES
    }

    fun selectCalibrationPreset(presetId: CalibrationPresetId) {
        engine.selectCalibrationPreset(presetId)
    }

    fun calibrateAtOneMeter(): Boolean = engine.calibrateAtOneMeter()

    fun resetCalibration() {
        engine.resetCalibration()
    }

    fun resetDirectionCalibration() {
        engine.resetDirectionCalibration()
    }

    override fun onCleared() {
        engine.stopSession()
        engineScope.cancel()
        super.onCleared()
    }

    internal fun clearForTest() {
        onCleared()
    }

    companion object {
        fun factory(appContainer: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    require(modelClass.isAssignableFrom(TrackerViewModel::class.java)) {
                        "Unknown ViewModel class: ${modelClass.name}"
                    }
                    return TrackerViewModel(
                        engineFactory = appContainer::createTrackerEngine,
                        activeProfileName = appContainer.activeProfile.displayName,
                    ) as T
                }
            }
    }
}
