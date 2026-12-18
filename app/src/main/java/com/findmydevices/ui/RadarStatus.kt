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
                title = "正在搜寻设备",
                subtitle = "保持蓝牙开启，向设备可能所在的区域移动",
            )

            FinderState.PROXIMITY_ALERT -> RadarStatus(
                title = "就在眼前",
                subtitle = "已进入 0.5 米内，留意手机震动提示",
            )

            FinderState.CALIBRATING_DIR -> RadarStatus(
                title = "原地缓慢转一圈",
                subtitle = "手持手机旋转以建立空间方向",
            )

            FinderState.TRACKING -> RadarStatus(
                title = "沿箭头前进",
                subtitle = "音调越急促代表越接近目标",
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
