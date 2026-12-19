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

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(InstrumentCanvas)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = "校准",
            color = InkPrimary,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
        )

        // 分区 1：精简实时读数条（仅保留信号与朝向）
        Surface(
            color = InstrumentSurface,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, InstrumentDivider),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CalibrationReadout(
                    label = "信号",
                    value = RadarStatusMapper.formatRssi(currentFilteredRssi),
                    modifier = Modifier.weight(1f),
                )
                VerticalDivider(
                    color = InstrumentDivider,
                    thickness = 1.dp,
                    modifier = Modifier.height(28.dp),
                )
                CalibrationReadout(
                    label = "朝向",
                    value = RadarStatusMapper.formatHeadingDeg(currentYawDeg),
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // 分区 2：快捷校准操作（1 米标定 + 重置方向）
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "快捷校准",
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
                    val customRef = settings.customRefRssiAt1m
                    Text(
                        text = if (customRef != null) {
                            String.format(Locale.US, "已保存 1 米实测基准：%.0f dBm", customRef)
                        } else {
                            "设备放在约 1 米处，信号稳定后标定"
                        },
                        color = if (customRef != null) ProximityEmerald else InkSecondary,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFeatureSettings = "tnum",
                        ),
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = {
                                if (onCalibrateAtOneMeter()) {
                                    oneMeterFeedback = "已保存 1 米基准"
                                }
                            },
                            enabled = currentFilteredRssi != null,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SignalCobalt,
                                contentColor = Color.White,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp),
                        ) {
                            Text(
                                text = "标定 1 米",
                                fontWeight = FontWeight.Medium,
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                onResetDirectionCalibration()
                                directionResetDone = true
                            },
                            enabled = lockedDevice != null,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, InstrumentDivider),
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp),
                        ) {
                            Text(
                                text = "重置方向",
                                color = if (lockedDevice != null) InkPrimary else InkTertiary,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                    if (oneMeterFeedback != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = oneMeterFeedback ?: "",
                            color = ProximityEmerald,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    if (directionResetDone) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "方向已清空，请回寻物页转一圈",
                                color = ProximityEmerald,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = onNavigateToFinder) {
                                Text(
                                    text = "去寻物",
                                    color = SignalCobalt,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }
                    }
                    if (customRef != null) {
                        Spacer(modifier = Modifier.height(2.dp))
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

        // 分区 3：设备类型预设（隐藏工程师内部衰减指数）
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "设备类型",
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
        Text(
            text = preset.displayName,
            color = InkPrimary,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}
