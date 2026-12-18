package com.findmydevices.core.model

/**
 * 寻物引擎对外暴露的状态机阶段。
 */
enum class FinderState {
    SEARCHING,
    CALIBRATING_DIR,
    TRACKING,
    PROXIMITY_ALERT,
}

/**
 * 每次收到目标设备广播后，方向与距离算法产出的结果快照。
 */
data class FinderResult(
    val filteredRssi: Double,
    val estimatedDistance: Double,
    val targetAbsoluteAzimuth: Double,
    val pointerRelativeAngle: Double,
    val directionConfidence: Double,
    val isNearField: Boolean,
    val sectorHeatList: List<Float>,
)

/**
 * 根据 [FinderResult] 计算出的声学与触觉反馈参数。
 */
data class AudioFeedbackParams(
    val proximity: Double,
    val frequencyHz: Double,
    val intervalMs: Long,
    val beepDurationMs: Int,
    val addHarmonic: Boolean,
    val shouldVibrate: Boolean,
    val isVeryClose: Boolean,
)
