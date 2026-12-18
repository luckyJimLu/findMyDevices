package com.findmydevices.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.findmydevices.core.model.CalibrationPreset
import com.findmydevices.core.model.CalibrationPresetId
import com.findmydevices.core.model.CalibrationPresets
import com.findmydevices.core.model.CalibrationSettings
import com.findmydevices.core.model.SavedTargetDevice
import com.findmydevices.ui.theme.InkPrimary
import com.findmydevices.ui.theme.InkSecondary
import com.findmydevices.ui.theme.InkTertiary
import com.findmydevices.ui.theme.InstrumentCanvas
import com.findmydevices.ui.theme.InstrumentDivider
import com.findmydevices.ui.theme.InstrumentSurface
import com.findmydevices.ui.theme.ProximityEmerald
import com.findmydevices.ui.theme.SignalCobalt
import java.util.Locale

@Composable
fun CalibrationScreen(
    lockedDevice: SavedTargetDevice?,
    settings: CalibrationSettings,
    currentFilteredRssi: Double?,
    currentYawDeg: Float,
    isUsingGattPolling: Boolean,
    onSelectPreset: (CalibrationPresetId) -> Unit,
    onCalibrateAtOneMeter: () -> Boolean,
    onResetCalibration: () -> Unit,
    onResetDirectionCalibration: () -> Unit,
    onNavigateToFinder: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var oneMeterFeedback by remember { mutableStateOf<String?>(null) }
    var directionResetDone by remember { mutableStateOf(false) }

    val activePreset = remember(settings.presetId) {
        CalibrationPresets.all.firstOrNull { it.id == settings.presetId }
            ?: CalibrationPresets.all.first()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(InstrumentCanvas)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Column {
            Text(
                text = "校准",
                color = InkPrimary,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "标定 1 米距离基准、切换设备预设或重置方向图",
                color = InkSecondary,
                style = MaterialTheme.typography.bodySmall,
            )
        }

        // 分区 1：实时读数监视
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = lockedDevice?.let { "实时读数（${it.deviceName}）" } ?: "实时读数（未选择目标设备）",
                color = InkSecondary,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
            )
            Surface(
                color = InstrumentSurface,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, InstrumentDivider),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CalibrationReadout(
                        label = "当前信号",
                        value = RadarStatusMapper.formatRssi(currentFilteredRssi),
                        modifier = Modifier.weight(1f),
                    )
                    VerticalDivider(
                        color = InstrumentDivider,
                        thickness = 1.dp,
                        modifier = Modifier.height(34.dp),
                    )
                    CalibrationReadout(
                        label = "手机朝向",
                        value = RadarStatusMapper.formatHeadingDeg(currentYawDeg),
                        modifier = Modifier.weight(1f),
                    )
                    VerticalDivider(
                        color = InstrumentDivider,
                        thickness = 1.dp,
                        modifier = Modifier.height(34.dp),
                    )
                    CalibrationReadout(
                        label = "测距通道",
                        value = when {
                            lockedDevice == null -> "--"
                            isUsingGattPolling -> "已连接"
                            else -> "广播"
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // 分区 2：1 米实测距离标定
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "1 米距离标定",
                color = InkSecondary,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
            )
            Surface(
                color = InstrumentSurface,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, InstrumentDivider),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "将目标设备放在约 1 米处，待信号稳定后点击标定。",
                        color = InkSecondary,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    val customRef = settings.customRefRssiAt1m
                    if (customRef != null) {
                        Text(
                            text = String.format(Locale.US, "已启用实测基准：%.0f dBm", customRef),
                            color = ProximityEmerald,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFeatureSettings = "tnum",
                            ),
                            fontWeight = FontWeight.Medium,
                        )
                    } else {
                        Text(
                            text = String.format(
                                Locale.US,
                                "当前预设基准：%.0f dBm",
                                activePreset.refRssiAt1m,
                            ),
                            color = InkTertiary,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFeatureSettings = "tnum",
                            ),
                        )
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    Button(
                        onClick = {
                            if (onCalibrateAtOneMeter()) {
                                oneMeterFeedback = "已保存 1 米实测基准"
                            }
                        },
                        enabled = currentFilteredRssi != null,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SignalCobalt,
                            contentColor = Color.White,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                    ) {
                        Text(
                            text = "将当前信号设为 1 米基准",
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    if (oneMeterFeedback != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = oneMeterFeedback ?: "",
                            color = ProximityEmerald,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    if (customRef != null) {
                        Spacer(modifier = Modifier.height(4.dp))
                        TextButton(
                            onClick = {
                                onResetCalibration()
                                oneMeterFeedback = null
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "恢复预设默认值",
                                color = InkSecondary,
                            )
                        }
                    }
                }
            }
        }

        // 分区 3：独立方向校准
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "方向校准",
                color = InkSecondary,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
            )
            Surface(
                color = InstrumentSurface,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, InstrumentDivider),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "换房间、手持姿态变化或方向出现偏差时，可清空空间方向记录并重新旋转定向。",
                        color = InkSecondary,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    OutlinedButton(
                        onClick = {
                            onResetDirectionCalibration()
                            directionResetDone = true
                        },
                        enabled = lockedDevice != null,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, InstrumentDivider),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp),
                    ) {
                        Text(
                            text = "重置空间方向图",
                            color = if (lockedDevice != null) InkPrimary else InkTertiary,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    if (directionResetDone) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "方向图已清空，请返回寻物页原地缓慢转一圈",
                                color = ProximityEmerald,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = onNavigateToFinder) {
                                Text(
                                    text = "去寻物页",
                                    color = SignalCobalt,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }
                    }
                }
            }
        }

        // 分区 4：设备类型预设
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "设备类型预设",
                color = InkSecondary,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
            )
            Surface(
                color = InstrumentSurface,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, InstrumentDivider),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    CalibrationPresets.all.forEachIndexed { index, preset ->
                        PresetOptionRow(
                            preset = preset,
                            isSelected = preset.id == settings.presetId,
                            onClick = {
                                oneMeterFeedback = null
                                onSelectPreset(preset.id)
                            },
                        )
                        if (index < CalibrationPresets.all.lastIndex) {
                            HorizontalDivider(
                                color = InstrumentDivider,
                                thickness = 1.dp,
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CalibrationReadout(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = value,
            color = InkPrimary,
            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            color = InkTertiary,
            style = MaterialTheme.typography.labelSmall,
        )
    }
}

@Composable
private fun PresetOptionRow(
    preset: CalibrationPreset,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(CircleShape)
                .border(
                    width = if (isSelected) 5.dp else 1.5.dp,
                    color = if (isSelected) SignalCobalt else InkTertiary,
                    shape = CircleShape,
                ),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = preset.displayName,
                color = InkPrimary,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = String.format(
                    Locale.US,
                    "1 米基准 %.0f dBm，衰减指数 %.1f，近场 %.0f dBm",
                    preset.refRssiAt1m,
                    preset.pathLossExponent,
                    preset.nearFieldRssiDbm,
                ),
                color = InkTertiary,
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
            )
        }
    }
}
