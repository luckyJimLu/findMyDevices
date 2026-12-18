package com.findmydevices.sensor

import kotlin.math.atan2

/**
 * 手机偏航角（Yaw）归一化与抗俯仰万向节锁姿态转换辅助函数。
 */
object OrientationMath {
    private const val MIN_HORIZONTAL_MAG_SQ = 0.04f

    fun normalizeYawDeg(degrees: Float): Float {
        val wrapped = ((degrees % 360f) + 360f) % 360f
        return if (wrapped == 0f || wrapped == 360f) 0f else wrapped
    }

    fun azimuthRadiansToYawDeg(azimuthRad: Float): Float =
        normalizeYawDeg(Math.toDegrees(azimuthRad.toDouble()).toFloat())

    /**
     * 通过世界垂向与手机 +X 轴叉乘（World_Up × X_dev）提取水平前向投影，
     * 避免竖握或倾斜接近 90° 时 SensorManager.getOrientation 发生万向节锁跳变。
     * 手机侧放导致 X 轴接近竖直时，退化回退至 +Y 轴水平投影或上次有效航向角。
     */
    fun rotationMatrixToYawDeg(
        rotationMatrix: FloatArray,
        fallbackYawDeg: Float = 0f,
    ): Float {
        if (rotationMatrix.size < 9) return normalizeYawDeg(fallbackYawDeg)

        val eastFromX = -rotationMatrix[3]
        val northFromX = rotationMatrix[0]
        if (eastFromX * eastFromX + northFromX * northFromX >= MIN_HORIZONTAL_MAG_SQ) {
            return azimuthRadiansToYawDeg(atan2(eastFromX, northFromX))
        }

        val eastFromY = rotationMatrix[1]
        val northFromY = rotationMatrix[4]
        if (eastFromY * eastFromY + northFromY * northFromY >= MIN_HORIZONTAL_MAG_SQ) {
            return azimuthRadiansToYawDeg(atan2(eastFromY, northFromY))
        }

        return normalizeYawDeg(fallbackYawDeg)
    }
}
