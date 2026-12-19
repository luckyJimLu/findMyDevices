package com.findmydevices.core.model

/**
 * 集中管理信号滤波、方向估计、距离趋势与近场判定的默认参数。
 * 默认值面向家庭室内常见 BLE 设备（手环、耳机、防丢器等）与家具遮挡环境。
 */
data class FinderConfig(
    val kalmanInitialRssi: Double = -75.0,
    val kalmanInitialCovariance: Double = 1.0,
    val kalmanProcessNoiseQ: Double = 0.05,
    val kalmanMeasurementNoiseR: Double = 4.0,
    val sectorCount: Int = 12,
    val sectorSigmaDeg: Double = 25.0,
    val sectorTauMs: Double = 8000.0,
    val minSpatialWeight: Double = 0.15,
    val minEmaAlpha: Double = 0.05,
    val maxEmaAlpha: Double = 0.40,
    val maxSectorWeight: Double = 4.0,
    val peakSwitchHysteresisDb: Double = 2.0,
    val azimuthSmoothingAlpha: Double = 0.25,
    val refRssiAt1m: Double = -68.0,
    val pathLossExponent: Double = 2.7,
    val trackingConfidenceThreshold: Double = 0.45,
    val alignedConfidenceThreshold: Double = 0.5,
    val alignedMaxAngleDeg: Double = 25.0,
    val nearFieldDistanceMeters: Double = 0.5,
    val nearFieldRssiDbm: Double = -54.0,
    val hapticTriggerRssiDbm: Double = -58.0,
    val veryCloseDistanceMeters: Double = 0.25,
    val minHapticIntervalMs: Long = 120L,
    val staleDeviceTimeoutMs: Long = 12_000L,
    val gattRssiPollIntervalMs: Long = 350L,
    val bleAdSilenceFallbackMs: Long = 2_000L,
    val deviceRefreshMinDurationMs: Long = 500L,
)
