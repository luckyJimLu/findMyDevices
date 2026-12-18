package com.findmydevices.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import com.findmydevices.core.port.YawSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 基于 [Sensor.TYPE_GAME_ROTATION_VECTOR]（无磁干扰优先，不可用时回退 [Sensor.TYPE_ROTATION_VECTOR]）
 * 的手机水平偏航角提供者（~50 Hz）。
 */
class SensorYawProvider(
    context: Context,
) : YawSource, SensorEventListener {
    private val sensorManager =
        context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val activeSensor: Sensor? =
        sensorManager?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
            ?: sensorManager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val usesMagnetometer: Boolean =
        activeSensor?.type == Sensor.TYPE_ROTATION_VECTOR

    private val rotationMatrix = FloatArray(9)
    private var isRegistered = false

    private val _currentYawDeg = MutableStateFlow(0f)
    override val currentYawDeg: StateFlow<Float> = _currentYawDeg.asStateFlow()

    private val _isAccuracyUnreliable = MutableStateFlow(false)
    override val isAccuracyUnreliable: StateFlow<Boolean> = _isAccuracyUnreliable.asStateFlow()

    override fun start() {
        if (isRegistered) return
        val manager = sensorManager ?: return
        val sensor = activeSensor ?: return
        isRegistered = manager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
    }

    override fun stop() {
        if (!isRegistered) return
        sensorManager?.unregisterListener(this)
        isRegistered = false
    }

    override fun onSensorChanged(event: SensorEvent) {
        val targetType = activeSensor?.type ?: return
        if (event.sensor.type != targetType) return
        SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
        _currentYawDeg.value = OrientationMath.rotationMatrixToYawDeg(
            rotationMatrix = rotationMatrix,
            fallbackYawDeg = _currentYawDeg.value,
        )
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        if (!usesMagnetometer) {
            _isAccuracyUnreliable.value = false
            return
        }
        if (sensor != null && sensor.type != activeSensor?.type) return
        _isAccuracyUnreliable.value = accuracy == SensorManager.SENSOR_STATUS_UNRELIABLE
    }
}
