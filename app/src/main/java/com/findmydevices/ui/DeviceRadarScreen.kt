package com.findmydevices.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.findmydevices.core.model.FinderResult
import com.findmydevices.core.model.FinderState
import com.findmydevices.core.model.SavedTargetDevice
import com.findmydevices.ui.theme.CautionAmber
import com.findmydevices.ui.theme.InkPrimary
import com.findmydevices.ui.theme.InkSecondary
import com.findmydevices.ui.theme.InkTertiary
import com.findmydevices.ui.theme.InstrumentCanvas
import com.findmydevices.ui.theme.InstrumentDivider
import com.findmydevices.ui.theme.InstrumentSurface
import com.findmydevices.ui.theme.InstrumentSurfaceSubtle
import com.findmydevices.ui.theme.ProximityEmerald
import com.findmydevices.ui.theme.SignalCobalt
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun DeviceRadarScreen(
    lockedDevice: SavedTargetDevice?,
    result: FinderResult?,
    finderState: FinderState,
    phoneYawDeg: Float,
    isMuted: Boolean,
    isSensorAccuracyUnreliable: Boolean,
    isUsingGattPolling: Boolean,
    onToggleMute: () -> Unit,
    onOpenDevices: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (lockedDevice == null) {
        EmptyFinderView(
            onOpenDevices = onOpenDevices,
            modifier = modifier,
        )
        return
    }

    val status = RadarStatusMapper.map(finderState)
    val accentColor = when (finderState) {
        FinderState.PROXIMITY_ALERT -> ProximityEmerald
        FinderState.CALIBRATING_DIR, FinderState.SEARCHING -> CautionAmber
        FinderState.TRACKING -> SignalCobalt
    }

    var continuousTargetAzimuthDeg by remember { mutableFloatStateOf(0f) }
    var hasInitializedTargetAzimuth by remember { mutableStateOf(false) }
    val rawTargetAzimuthDeg = result?.targetAbsoluteAzimuth?.toFloat()
    LaunchedEffect(rawTargetAzimuthDeg) {
        if (rawTargetAzimuthDeg == null) {
            hasInitializedTargetAzimuth = false
        } else if (!hasInitializedTargetAzimuth) {
            continuousTargetAzimuthDeg = rawTargetAzimuthDeg
            hasInitializedTargetAzimuth = true
        } else {
            val shortestDelta =
                (((rawTargetAzimuthDeg - continuousTargetAzimuthDeg) % 360f) + 540f) % 360f - 180f
            continuousTargetAzimuthDeg += shortestDelta
        }
    }
    val animatedTargetAzimuthDeg by animateFloatAsState(
        targetValue = continuousTargetAzimuthDeg,
        animationSpec = spring(dampingRatio = 1.0f, stiffness = 180f),
        label = "targetAzimuth",
    )
    val displayPointerDeg = animatedTargetAzimuthDeg - phoneYawDeg

    val searchPulseProgress = if (finderState == FinderState.SEARCHING) {
        val infiniteTransition = rememberInfiniteTransition(label = "searchingPulse")
        val progress by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "searchingPulseProgress",
        )
        progress
    } else {
        0f
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(InstrumentCanvas)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        // 顶部栏：左侧目标设备（可点击切换），右侧单个声音开关
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(onClick = onOpenDevices)
                        .padding(end = 12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = lockedDevice.deviceName,
                            color = InkPrimary,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = "切换设备",
                            tint = InkTertiary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    if (isUsingGattPolling) {
                        Text(
                            text = "已连接",
                            color = InkSecondary,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }

                Surface(
                    color = InstrumentSurface,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (isMuted) CautionAmber.copy(alpha = 0.45f) else InstrumentDivider,
                    ),
                    modifier = Modifier
                        .size(44.dp)
                        .clickable(onClick = onToggleMute),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isMuted) {
                                Icons.AutoMirrored.Rounded.VolumeOff
                            } else {
                                Icons.AutoMirrored.Rounded.VolumeUp
                            },
                            contentDescription = if (isMuted) "取消静音" else "静音",
                            tint = if (isMuted) CautionAmber else InkPrimary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            if (isSensorAccuracyUnreliable) {
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    color = CautionAmber.copy(alpha = 0.08f),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, CautionAmber.copy(alpha = 0.30f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = CautionAmber,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "传感器受磁场干扰，远离磁吸配件并画“8”字校准",
                            color = CautionAmber,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }

        // 中央精密指南针表盘
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.Center,
        ) {
            val heatList = result?.sectorHeatList
            val showPointer = RadarStatusMapper.shouldShowPointer(finderState)

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .padding(horizontal = 8.dp, vertical = 12.dp),
            ) {
                val maxRadius = size.minDimension / 2f
                val center = Offset(size.width / 2f, size.height / 2f)

                // 表盘瓷白底盘与细边框
                val dialRadius = maxRadius * 0.94f
                drawCircle(
                    color = InstrumentSurface,
                    radius = dialRadius,
                    center = center,
                )
                drawCircle(
                    color = InstrumentDivider,
                    radius = dialRadius,
                    center = center,
                    style = Stroke(width = 1.5.dp.toPx()),
                )

                // 36 格细密表圈刻度（每 10° 一格，正方向略长）
                for (tick in 0 until 36) {
                    val angleRad = Math.toRadians((tick * 10 - 90).toDouble())
                    val isCardinal = tick % 9 == 0
                    val isMajor = tick % 3 == 0
                    val outerR = dialRadius - 2.dp.toPx()
                    val tickLen = when {
                        isCardinal -> 10.dp.toPx()
                        isMajor -> 6.5.dp.toPx()
                        else -> 4.dp.toPx()
                    }
                    val innerR = outerR - tickLen
                    val start = Offset(
                        center.x + (innerR * cos(angleRad)).toFloat(),
                        center.y + (innerR * sin(angleRad)).toFloat(),
                    )
                    val end = Offset(
                        center.x + (outerR * cos(angleRad)).toFloat(),
                        center.y + (outerR * sin(angleRad)).toFloat(),
                    )
                    drawLine(
                        color = if (isMajor) InkTertiary else InstrumentDivider,
                        start = start,
                        end = end,
                        strokeWidth = if (isCardinal) 1.6.dp.toPx() else 1.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }

                // 12 扇区环形热度带（保持盘面中心通透）
                val sectorCount = 12
                val sectorStep = 360f / sectorCount
                val bandOuterRadius = maxRadius * 0.78f
                val bandInnerRadius = maxRadius * 0.60f
                val bandWidth = bandOuterRadius - bandInnerRadius
                val bandMidRadius = (bandOuterRadius + bandInnerRadius) / 2f
                val arcTopLeft = Offset(center.x - bandMidRadius, center.y - bandMidRadius)
                val arcSize = Size(bandMidRadius * 2f, bandMidRadius * 2f)

                rotate(degrees = -phoneYawDeg, pivot = center) {
                    for (index in 0 until sectorCount) {
                        val heat = heatList?.getOrNull(index) ?: -1f
                        val sectorColor = if (heat < 0f) {
                            InstrumentSurfaceSubtle
                        } else {
                            accentColor.copy(alpha = 0.14f + heat.coerceIn(0f, 1f) * 0.48f)
                        }
                        val startAngle = -90f + index * sectorStep - sectorStep / 2f + 1.5f
                        drawArc(
                            color = sectorColor,
                            startAngle = startAngle,
                            sweepAngle = sectorStep - 3f,
                            useCenter = false,
                            topLeft = arcTopLeft,
                            size = arcSize,
                            style = Stroke(width = bandWidth, cap = StrokeCap.Butt),
                        )
                    }
                }

                // 内圈参考细环
                drawCircle(
                    color = InstrumentDivider,
                    radius = maxRadius * 0.36f,
                    center = center,
                    style = Stroke(width = 1.dp.toPx()),
                )

                // 仅在搜寻态保留缓慢克制的搜索波纹
                if (finderState == FinderState.SEARCHING) {
                    val pulseRadius = maxRadius * (0.12f + searchPulseProgress * 0.72f)
                    drawCircle(
                        color = CautionAmber.copy(alpha = (1f - searchPulseProgress) * 0.50f),
                        radius = pulseRadius,
                        center = center,
                        style = Stroke(width = 2.dp.toPx()),
                    )
                }

                // 顶部 12 点固定手机朝向三角标记
                val markerTipY = center.y - dialRadius - 3.dp.toPx()
                val markerPath = Path().apply {
                    moveTo(center.x, markerTipY + 9.dp.toPx())
                    lineTo(center.x - 5.5.dp.toPx(), markerTipY)
                    lineTo(center.x + 5.5.dp.toPx(), markerTipY)
                    close()
                }
                drawPath(path = markerPath, color = InkPrimary)

                // 指针 / 近场确认
                when {
                    showPointer -> {
                        rotate(degrees = displayPointerDeg, pivot = center) {
                            val arrowTipY = center.y - maxRadius * 0.72f
                            val tailEndY = center.y + maxRadius * 0.16f

                            // 细长尾平衡杆
                            drawLine(
                                color = InkTertiary.copy(alpha = 0.7f),
                                start = center,
                                end = Offset(center.x, tailEndY),
                                strokeWidth = 2.5.dp.toPx(),
                                cap = StrokeCap.Round,
                            )

                            // 主指针杆
                            drawLine(
                                color = SignalCobalt,
                                start = center,
                                end = Offset(center.x, arrowTipY + 18.dp.toPx()),
                                strokeWidth = 3.5.dp.toPx(),
                                cap = StrokeCap.Round,
                            )

                            // 利落指针箭头
                            val arrowHead = Path().apply {
                                moveTo(center.x, arrowTipY)
                                lineTo(center.x - 10.dp.toPx(), arrowTipY + 24.dp.toPx())
                                lineTo(center.x, arrowTipY + 18.dp.toPx())
                                lineTo(center.x + 10.dp.toPx(), arrowTipY + 24.dp.toPx())
                                close()
                            }
                            drawPath(path = arrowHead, color = SignalCobalt)
                        }
                        drawCircle(
                            color = InkPrimary,
                            radius = 6.5.dp.toPx(),
                            center = center,
                        )
                        drawCircle(
                            color = InstrumentSurface,
                            radius = 2.5.dp.toPx(),
                            center = center,
                        )
                    }

                    finderState == FinderState.PROXIMITY_ALERT -> {
                        drawCircle(
                            color = ProximityEmerald.copy(alpha = 0.16f),
                            radius = maxRadius * 0.28f,
                            center = center,
                        )
                        drawCircle(
                            color = ProximityEmerald,
                            radius = maxRadius * 0.28f,
                            center = center,
                            style = Stroke(width = 2.dp.toPx()),
                        )
                        drawCircle(
                            color = ProximityEmerald,
                            radius = 9.dp.toPx(),
                            center = center,
                        )
                    }

                    else -> {
                        drawCircle(
                            color = InkPrimary,
                            radius = 5.dp.toPx(),
                            center = center,
                        )
                    }
                }
            }
        }

        // 底部主读数与行动指引（无信号时隐藏空占位与调试指标）
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalAlignment = Alignment.Start,
        ) {
            val primaryReadout = when {
                finderState == FinderState.PROXIMITY_ALERT -> "就在眼前"
                result != null -> RadarStatusMapper.formatApproxDistance(result.estimatedDistance)
                else -> status.title
            }
            Text(
                text = primaryReadout,
                color = if (finderState == FinderState.PROXIMITY_ALERT) ProximityEmerald else InkPrimary,
                style = MaterialTheme.typography.displaySmall.copy(
                    fontSize = 38.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                ),
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = when {
                    finderState == FinderState.PROXIMITY_ALERT -> status.subtitle
                    result == null -> status.subtitle
                    else -> "${status.title} · ${status.subtitle}"
                },
                color = InkSecondary,
                style = MaterialTheme.typography.bodyMedium,
            )
            if (result != null) {
                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = InstrumentDivider, thickness = 1.dp)
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    Text(
                        text = "信号 ${RadarStatusMapper.formatRssi(result.filteredRssi)}",
                        color = InkTertiary,
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    )
                    Text(
                        text = "方向 ${RadarStatusMapper.formatConfidence(result.directionConfidence)}",
                        color = InkTertiary,
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyFinderView(
    onOpenDevices: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(InstrumentCanvas)
            .padding(horizontal = 24.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.Start,
    ) {
        Text(
            text = "尚未选择目标设备",
            color = InkPrimary,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "前往设备页选择要寻找的蓝牙设备。",
            color = InkSecondary,
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(modifier = Modifier.height(24.dp))
        Button(
            onClick = onOpenDevices,
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = SignalCobalt,
                contentColor = Color.White,
            ),
            modifier = Modifier.height(48.dp),
        ) {
            Text(text = "选择设备", fontWeight = FontWeight.Medium)
        }
    }
}
