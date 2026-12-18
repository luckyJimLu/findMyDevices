package com.findmydevices.core.model

enum class CalibrationPresetId {
    HOME_GENERAL,
    BAND_TRACKER,
    EARBUDS,
    PHONE_SPEAKER,
}

/**
 * 面向常见家庭蓝牙设备的路径损耗与近场阈值预设。
 */
data class CalibrationPreset(
    val id: CalibrationPresetId,
    val displayName: String,
    val refRssiAt1m: Double,
    val pathLossExponent: Double,
    val nearFieldRssiDbm: Double,
    val hapticTriggerRssiDbm: Double,
)

object CalibrationPresets {
    val HomeGeneral = CalibrationPreset(
        id = CalibrationPresetId.HOME_GENERAL,
        displayName = "通用家庭",
        refRssiAt1m = -68.0,
        pathLossExponent = 2.7,
        nearFieldRssiDbm = -54.0,
        hapticTriggerRssiDbm = -58.0,
    )

    val BandTracker = CalibrationPreset(
        id = CalibrationPresetId.BAND_TRACKER,
        displayName = "手环/防丢器",
        refRssiAt1m = -72.0,
        pathLossExponent = 2.8,
        nearFieldRssiDbm = -58.0,
        hapticTriggerRssiDbm = -62.0,
    )

    val Earbuds = CalibrationPreset(
        id = CalibrationPresetId.EARBUDS,
        displayName = "蓝牙耳机",
        refRssiAt1m = -66.0,
        pathLossExponent = 2.6,
        nearFieldRssiDbm = -52.0,
        hapticTriggerRssiDbm = -56.0,
    )

    val PhoneSpeaker = CalibrationPreset(
        id = CalibrationPresetId.PHONE_SPEAKER,
        displayName = "手机/音箱",
        refRssiAt1m = -62.0,
        pathLossExponent = 2.5,
        nearFieldRssiDbm = -48.0,
        hapticTriggerRssiDbm = -52.0,
    )

    val all: List<CalibrationPreset> = listOf(
        HomeGeneral,
        BandTracker,
        Earbuds,
        PhoneSpeaker,
    )

    fun byId(id: CalibrationPresetId): CalibrationPreset =
        all.first { it.id == id }

    fun byIdOrDefault(rawId: String?): CalibrationPreset {
        val parsed = rawId?.let { value ->
            CalibrationPresetId.entries.firstOrNull { it.name == value }
        } ?: CalibrationPresetId.HOME_GENERAL
        return byId(parsed)
    }
}

/**
 * 用户当前选定的设备预设与可选的 1 米实测 RSSI 基准。
 */
data class CalibrationSettings(
    val presetId: CalibrationPresetId = CalibrationPresetId.HOME_GENERAL,
    val customRefRssiAt1m: Double? = null,
) {
    fun applyTo(base: FinderConfig = FinderConfig()): FinderConfig {
        val preset = CalibrationPresets.byId(presetId)
        val customA = customRefRssiAt1m
        return if (customA == null) {
            base.copy(
                refRssiAt1m = preset.refRssiAt1m,
                pathLossExponent = preset.pathLossExponent,
                nearFieldRssiDbm = preset.nearFieldRssiDbm,
                hapticTriggerRssiDbm = preset.hapticTriggerRssiDbm,
            )
        } else {
            base.copy(
                refRssiAt1m = customA,
                pathLossExponent = preset.pathLossExponent,
                hapticTriggerRssiDbm = (customA + 10.0).coerceIn(-70.0, -45.0),
                nearFieldRssiDbm = (customA + 14.0).coerceIn(-66.0, -42.0),
            )
        }
    }
}
