package com.findmydevices.core.algorithm

import com.findmydevices.core.model.FinderConfig
import com.findmydevices.core.model.FinderResult
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

/**
 * 基于 1D 卡尔曼滤波与 12 扇区高斯空间投影的近场 BLE 定向与距离估计算法。
 */
class BleDirectionFinder(
    config: FinderConfig = FinderConfig(),
) {
    @Volatile
    private var config: FinderConfig = config
    private val sectorCount = config.sectorCount
    private val sectorStep = 360.0 / sectorCount

    private var xEst = config.kalmanInitialRssi
    private var pEst = config.kalmanInitialCovariance
    private val sectorRssi = DoubleArray(sectorCount) { -100.0 }
    private val sectorWeight = DoubleArray(sectorCount) { 0.0 }
    private val sectorLastUpdate = LongArray(sectorCount) { 0L }
    private val sectorVisited = BooleanArray(sectorCount) { false }
    private var activePeakSector: Int? = null
    private var smoothedTargetAzimuth: Double? = null

    fun updateConfig(newConfig: FinderConfig) {
        config = newConfig
    }

    fun reset() {
        xEst = config.kalmanInitialRssi
        pEst = config.kalmanInitialCovariance
        resetDirection()
    }

    fun resetDirection() {
        sectorRssi.fill(-100.0)
        sectorWeight.fill(0.0)
        sectorLastUpdate.fill(0L)
        sectorVisited.fill(false)
        activePeakSector = null
        smoothedTargetAzimuth = null
    }

    fun update(rawRssi: Int, yawDeg: Float, timestampMs: Long): FinderResult {
        val normalizedYaw = FinderMath.normalizeAngleDeg(yawDeg.toDouble())
        val filteredRssi = applyKalmanFilter(rawRssi.toDouble())
        val clampedRawRssi = rawRssi.toDouble().coerceIn(MIN_VALID_RSSI_DBM, MAX_VALID_RSSI_DBM)
        updateSectors(clampedRawRssi, normalizedYaw, timestampMs)

        val (targetAzimuth, confidence) = computeTargetDirection()
        val relativeAngle = FinderMath.relativeAngleDeg(targetAzimuth, normalizedYaw)
        val distanceMeters = FinderMath.estimateDistanceMeters(filteredRssi, config)

        val heatList = (0 until sectorCount).map { index ->
            if (!sectorVisited[index]) {
                -1f
            } else {
                ((sectorRssi[index] + 95.0) / 50.0).coerceIn(0.0, 1.0).toFloat()
            }
        }

        return FinderResult(
            filteredRssi = filteredRssi,
            estimatedDistance = distanceMeters,
            targetAbsoluteAzimuth = targetAzimuth,
            pointerRelativeAngle = relativeAngle,
            directionConfidence = confidence,
            isNearField = FinderMath.isNearField(filteredRssi, distanceMeters, config),
            sectorHeatList = heatList,
        )
    }

    private fun applyKalmanFilter(measurement: Double): Double {
        val pPred = pEst + config.kalmanProcessNoiseQ
        val kGain = pPred / (pPred + config.kalmanMeasurementNoiseR)
        xEst += kGain * (measurement - xEst)
        pEst = (1.0 - kGain) * pPred
        return xEst
    }

    private fun updateSectors(rssi: Double, yawDeg: Double, nowMs: Long) {
        val twoSigmaSq = 2.0 * config.sectorSigmaDeg * config.sectorSigmaDeg
        for (i in 0 until sectorCount) {
            val centerAngle = i * sectorStep
            val diff = FinderMath.angularDiffDeg(yawDeg, centerAngle)
            val spatialWeight = exp(-(diff * diff) / twoSigmaSq)
            if (spatialWeight > config.minSpatialWeight) {
                if (!sectorVisited[i]) {
                    sectorRssi[i] = rssi
                    sectorWeight[i] = spatialWeight
                    sectorVisited[i] = true
                } else {
                    val dt = (nowMs - sectorLastUpdate[i]).coerceAtLeast(10L)
                    val decayedWeight = (sectorWeight[i] * exp(-dt / config.sectorTauMs))
                        .coerceAtMost(config.maxSectorWeight)
                    val rawAlpha = spatialWeight / (decayedWeight + spatialWeight)
                    val effectiveMaxAlpha = if (sectorWeight[i] >= 1.0) config.maxEmaAlpha else 1.0
                    val alpha = rawAlpha.coerceAtMost(effectiveMaxAlpha)
                    sectorRssi[i] = (1.0 - alpha) * sectorRssi[i] + alpha * rssi
                    sectorWeight[i] = (decayedWeight + spatialWeight).coerceAtMost(config.maxSectorWeight)
                }
                sectorLastUpdate[i] = nowMs
            }
        }
    }

    private fun computeTargetDirection(): Pair<Double, Double> {
        val visited = sectorVisited.indices.filter { sectorVisited[it] }
        if (visited.isEmpty()) return 0.0 to 0.0

        val bestIdx = visited.maxWithOrNull(
            compareBy<Int>({ sectorRssi[it] }, { sectorWeight[it] }),
        ) ?: 0
        val maxVal = sectorRssi[bestIdx]
        val minVal = visited.minOf { sectorRssi[it] }

        val currentPeak = activePeakSector
        val selectedPeak = if (currentPeak == null || !sectorVisited[currentPeak]) {
            bestIdx
        } else {
            val rawDist = abs(bestIdx - currentPeak)
            val sectorDist = minOf(rawDist, sectorCount - rawDist)
            if (sectorDist <= 1) {
                if (sectorRssi[bestIdx] > sectorRssi[currentPeak]) bestIdx else currentPeak
            } else {
                if (sectorRssi[bestIdx] >= sectorRssi[currentPeak] + config.peakSwitchHysteresisDb) {
                    bestIdx
                } else {
                    currentPeak
                }
            }
        }
        activePeakSector = selectedPeak

        var vx = 0.0
        var vy = 0.0
        for (offset in -1..1) {
            val idx = (selectedPeak + offset + sectorCount) % sectorCount
            if (sectorVisited[idx]) {
                val powerMw = 10.0.pow(sectorRssi[idx] / 10.0)
                val rad = Math.toRadians(idx * sectorStep)
                vx += powerMw * cos(rad)
                vy += powerMw * sin(rad)
            }
        }

        val rawTargetDeg = FinderMath.normalizeAngleDeg(Math.toDegrees(atan2(vy, vx)))
        val prevAzimuth = smoothedTargetAzimuth
        val targetDeg = if (prevAzimuth == null) {
            rawTargetDeg
        } else {
            val delta = FinderMath.relativeAngleDeg(rawTargetDeg, prevAzimuth)
            FinderMath.normalizeAngleDeg(prevAzimuth + config.azimuthSmoothingAlpha * delta)
        }
        smoothedTargetAzimuth = targetDeg
        val coverage = visited.size.toDouble() / sectorCount
        val spreadScore = ((maxVal - minVal) / 8.0).coerceIn(0.0, 1.0)
        val confidence = (coverage * 0.4 + spreadScore * 0.6).coerceIn(0.0, 1.0)
        return targetDeg to confidence
    }

    private companion object {
        const val MIN_VALID_RSSI_DBM = -110.0
        const val MAX_VALID_RSSI_DBM = -20.0
    }
}
