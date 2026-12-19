package com.findmydevices.di

import android.content.Context
import com.findmydevices.bluetooth.AndroidBleScanner
import com.findmydevices.bluetooth.AndroidGattRssiPoller
import com.findmydevices.bluetooth.SystemBluetoothHistoryHelper
import com.findmydevices.core.model.DeviceProfile
import com.findmydevices.core.model.DeviceProfiles
import com.findmydevices.core.model.FinderConfig
import com.findmydevices.core.port.AudioDeviceRinger
import com.findmydevices.core.port.BleScanner
import com.findmydevices.core.port.CalibrationStorage
import com.findmydevices.core.port.Clock
import com.findmydevices.core.port.ConnectedRssiPoller
import com.findmydevices.core.port.DeviceStorage
import com.findmydevices.core.port.FeedbackEngine
import com.findmydevices.core.port.KnownDeviceHistoryProvider
import com.findmydevices.core.port.YawSource
import com.findmydevices.core.state.TrackerEngine
import com.findmydevices.data.AndroidClock
import com.findmydevices.data.DataStoreDeviceStorage
import com.findmydevices.feedback.AndroidAudioDeviceRinger
import com.findmydevices.feedback.ProximityBeeper
import com.findmydevices.sensor.SensorYawProvider
import kotlinx.coroutines.CoroutineScope

/**
 * 应用级手动依赖容器，避免引入注解处理器带来的构建与测试复杂性。
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    private val dataStoreStorage = DataStoreDeviceStorage(appContext)

    val finderConfig: FinderConfig = FinderConfig()
    val activeProfile: DeviceProfile = DeviceProfiles.Fitbit
    val clock: Clock = AndroidClock()
    val deviceStorage: DeviceStorage = dataStoreStorage
    val calibrationStorage: CalibrationStorage = dataStoreStorage
    val historyProvider: KnownDeviceHistoryProvider = SystemBluetoothHistoryHelper(appContext)
    val bleScanner: BleScanner = AndroidBleScanner(appContext, clock)
    val connectedRssiPoller: ConnectedRssiPoller = AndroidGattRssiPoller(appContext, clock)
    val yawSource: YawSource = SensorYawProvider(appContext)

    fun createFeedbackEngine(scope: CoroutineScope): FeedbackEngine =
        ProximityBeeper(
            context = appContext,
            scope = scope,
            clock = clock,
            config = finderConfig,
            yawProvider = { yawSource.currentYawDeg.value },
        )

    fun createAudioDeviceRinger(scope: CoroutineScope): AudioDeviceRinger =
        AndroidAudioDeviceRinger(
            context = appContext,
            scope = scope,
            clock = clock,
        )

    fun createTrackerEngine(scope: CoroutineScope): TrackerEngine =
        TrackerEngine(
            scope = scope,
            bleScanner = bleScanner,
            historyProvider = historyProvider,
            yawSource = yawSource,
            feedbackEngine = createFeedbackEngine(scope),
            deviceStorage = deviceStorage,
            clock = clock,
            activeProfile = activeProfile,
            config = finderConfig,
            calibrationStorage = calibrationStorage,
            connectedRssiPoller = connectedRssiPoller,
            audioDeviceRinger = createAudioDeviceRinger(scope),
        )
}
