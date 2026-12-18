package com.findmydevices.core.algorithm

import com.findmydevices.core.model.FinderConfig
import com.findmydevices.core.model.FinderResult
import com.findmydevices.core.model.FinderState
import kotlin.math.abs
import kotlin.math.pow

/**
 * 纯函数角度、距离趋势与状态推导工具。
 */
object FinderMath {
    fun normalizeAngleDeg(angleDeg: Double): Double {
        val wrapped = ((angleDeg % 360.0) + 360.0) % 360.0
        return if (wrapped == 0.0 || wrapped == 360.0) 0.0 else wrapped
    }

    fun angularDiffDeg(a: Double, b: Double): Double {
        val d = abs(normalizeAngleDeg(a) - normalizeAngleDeg(b))
        return if (d > 180.0) 360.0 - d else d
    }

    fun relativeAngleDeg(targetAzimuthDeg: Double, phoneYawDeg: Double): Double {
        val shifted = ((targetAzimuthDeg - phoneYawDeg + 540.0) % 360.0 + 360.0) % 360.0 - 180.0
        return if (shifted == 0.0) 0.0 else shifted
    }

    fun estimateDistanceMeters(
        filteredRssi: Double,
        config: FinderConfig = FinderConfig(),
    ): Double = 10.0.pow((config.refRssiAt1m - filteredRssi) / (10.0 * config.pathLossExponent))

    fun isNearField(
        filteredRssi: Double,
        distanceMeters: Double,
        config: FinderConfig = FinderConfig(),
    ): Boolean =
        filteredRssi >= config.nearFieldRssiDbm ||
            distanceMeters <= config.nearFieldDistanceMeters

    fun deriveFinderState(
        result: FinderResult?,
        config: FinderConfig = FinderConfig(),
    ): FinderState {
        if (result == null) return FinderState.SEARCHING
        if (result.isNearField) return FinderState.PROXIMITY_ALERT
        if (result.directionConfidence < config.trackingConfidenceThreshold) {
            return FinderState.CALIBRATING_DIR
        }
        return FinderState.TRACKING
    }
}
