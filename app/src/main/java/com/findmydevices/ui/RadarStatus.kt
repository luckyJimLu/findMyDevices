package com.findmydevices.ui

import com.findmydevices.core.model.FinderState
import com.findmydevices.core.profile.DeviceMatcher
import java.util.Locale
import kotlin.math.roundToInt

data class RadarStatus(
    val title: String,
    val subtitle: String,
)

/**
 * 将引擎状态与遥测数值映射为雷达界面文案和格式化文本。
 */
object RadarStatusMapper {
    fun map(state: FinderState): RadarStatus =
        when (state) {
            FinderState.SEARCHING -> RadarStatus(
                title = "正在搜寻",
                subtitle = "慢慢四处走动",
            )

            FinderState.PROXIMITY_ALERT -> RadarStatus(
                title = "就在眼前",
                subtitle = "留意震动提示",
            )

            FinderState.CALIBRATING_DIR -> RadarStatus(
                title = "缓慢转一圈",
                subtitle = "建立空间方向",
            )

            FinderState.TRACKING -> RadarStatus(
                title = "沿箭头前进",
                subtitle = "声音越快越近",
            )
        }

    fun shouldShowPointer(state: FinderState): Boolean = state == FinderState.TRACKING

    fun formatApproxDistance(distanceMeters: Double?): String =
        when {
            distanceMeters == null -> "--"
            distanceMeters > 10.0 -> "> 10 m"
            else -> String.format(Locale.US, "约 %.1f m", distanceMeters)
        }

    fun formatRssi(filteredRssi: Double?): String =
        if (filteredRssi == null) {
            "--"
        } else {
            String.format(Locale.US, "%.0f dBm", filteredRssi)
        }

    fun formatConfidence(confidence: Double?): String =
        if (confidence == null) {
            "--"
        } else {
            "${(confidence.coerceIn(0.0, 1.0) * 100.0).toInt()}%"
        }

    fun formatHeadingDeg(yawDeg: Float): String {
        val normalized = ((yawDeg % 360f) + 360f) % 360f
        val rounded = normalized.roundToInt() % 360
        return "${rounded}°"
    }

    fun shortMacSuffix(macAddress: String): String {
        val normalized = DeviceMatcher.normalizeMac(macAddress)
        return normalized.takeLast(5)
    }
}
