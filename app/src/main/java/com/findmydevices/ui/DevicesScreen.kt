package com.findmydevices.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.findmydevices.core.model.SavedTargetDevice
import com.findmydevices.core.model.ScannedBleDevice
import com.findmydevices.core.profile.DeviceMatcher
import com.findmydevices.ui.theme.DangerCrimson
import com.findmydevices.ui.theme.InkPrimary
import com.findmydevices.ui.theme.InkSecondary
import com.findmydevices.ui.theme.InkTertiary
import com.findmydevices.ui.theme.InstrumentCanvas
import com.findmydevices.ui.theme.InstrumentDivider
import com.findmydevices.ui.theme.InstrumentSurface
import com.findmydevices.ui.theme.ProximityEmerald
import com.findmydevices.ui.theme.SignalCobalt

internal fun filterSelectableDevices(
    devices: List<ScannedBleDevice>,
    showUnnamed: Boolean,
): List<ScannedBleDevice> =
    if (showUnnamed) {
        devices
    } else {
        devices.filter { it.hasKnownName || it.isSystemPairedHistory || it.matchesActiveProfile }
    }

internal fun formatDeviceStatusText(device: ScannedBleDevice): String =
    when {
        !device.isBleCapable -> ""
        device.rssi != null -> "${device.rssi} dBm"
        else -> "已连接"
    }

internal fun buildDeviceSubtitle(
    device: ScannedBleDevice,
    activeProfileName: String,
    hasDuplicateName: Boolean,
): String? {
    if (!device.isBleCapable) {
        return if (device.isConnectedAudioOutput) "已连接音频" else "未连接音频"
    }
    val parts = buildList {
        if (!device.hasKnownName || hasDuplicateName) {
            add(RadarStatusMapper.shortMacSuffix(device.macAddress))
        }
        if (device.matchesActiveProfile && activeProfileName.isNotBlank()) {
            add(activeProfileName)
        }
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DevicesScreen(
    devices: List<ScannedBleDevice>,
    lockedDevice: SavedTargetDevice?,
    activeProfileName: String,
    onSelectDevice: (ScannedBleDevice) -> Unit,
    onForgetDevice: () -> Unit,
    modifier: Modifier = Modifier,
    ringingDeviceMac: String? = null,
    onToggleAudioRing: (ScannedBleDevice) -> Unit = {},
    isRefreshing: Boolean = false,
    onRefresh: () -> Unit = {},
) {
    var showUnnamedDevices by remember { mutableStateOf(false) }
    val pullToRefreshState = rememberPullToRefreshState()

    val visibleDevices = remember(devices, showUnnamedDevices, lockedDevice) {
        filterSelectableDevices(devices, showUnnamedDevices).filterNot {
            DeviceMatcher.isSameMac(it.macAddress, lockedDevice?.macAddress)
        }
    }
    val duplicateNames = remember(visibleDevices) {
        visibleDevices
            .groupingBy { it.displayName }
            .eachCount()
            .filterValues { it > 1 }
            .keys
    }
    val unnamedCount = remember(devices, lockedDevice) {
        devices.count {
            !it.hasKnownName &&
                !it.isSystemPairedHistory &&
                !it.matchesActiveProfile &&
                !DeviceMatcher.isSameMac(it.macAddress, lockedDevice?.macAddress)
        }
    }
    val pairedDevices = remember(visibleDevices) {
        visibleDevices.filter { it.isSystemPairedHistory }
    }
    val nearbyDevices = remember(visibleDevices) {
        visibleDevices.filter { !it.isSystemPairedHistory }
    }
    val lockedLiveRssi = remember(devices, lockedDevice) {
        lockedDevice?.let { target ->
            devices.firstOrNull { DeviceMatcher.isSameMac(it.macAddress, target.macAddress) }?.rssi
        }
    }

    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        state = pullToRefreshState,
        indicator = {
            PullToRefreshDefaults.Indicator(
                state = pullToRefreshState,
                isRefreshing = isRefreshing,
                modifier = Modifier.align(Alignment.TopCenter),
                containerColor = InstrumentSurface,
                color = SignalCobalt,
            )
        },
        modifier = modifier
            .fillMaxSize()
            .background(InstrumentCanvas),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            item(key = "header") {
                Text(
                    text = "设备",
                    color = InkPrimary,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            if (lockedDevice != null) {
                item(key = "current_target") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionTitle(text = "当前追踪")
                        Surface(
                            color = InstrumentSurface,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, InstrumentDivider),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = lockedDevice.deviceName,
                                        color = InkPrimary,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = lockedLiveRssi?.let { "$it dBm" } ?: "等待信号",
                                        color = if (lockedLiveRssi != null) InkSecondary else InkTertiary,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontFeatureSettings = "tnum",
                                        ),
                                    )
                                }
                                TextButton(onClick = onForgetDevice) {
                                    Text(
                                        text = "忘记",
                                        color = DangerCrimson,
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (pairedDevices.isNotEmpty()) {
                item(key = "paired_section") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionTitle(text = "已配对")
                        GroupedDeviceList(
                            devices = pairedDevices,
                            duplicateNames = duplicateNames,
                            currentLockedMac = lockedDevice?.macAddress,
                            activeProfileName = activeProfileName,
                            ringingDeviceMac = ringingDeviceMac,
                            onSelectDevice = onSelectDevice,
                            onToggleAudioRing = onToggleAudioRing,
                        )
                    }
                }
            }

            item(key = "nearby_section") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionTitle(text = "附近设备")

                    when {
                        devices.isEmpty() -> {
                            Surface(
                                color = InstrumentSurface,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, InstrumentDivider),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 20.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    CircularProgressIndicator(
                                        color = SignalCobalt,
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Text(
                                        text = "正在扫描周围设备",
                                        color = InkSecondary,
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                            }
                        }

                        nearbyDevices.isEmpty() -> {
                            Surface(
                                color = InstrumentSurface,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, InstrumentDivider),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = "暂未发现附近设备",
                                    color = InkSecondary,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(16.dp),
                                )
                            }
                        }

                        else -> {
                            GroupedDeviceList(
                                devices = nearbyDevices,
                                duplicateNames = duplicateNames,
                                currentLockedMac = lockedDevice?.macAddress,
                                activeProfileName = activeProfileName,
                                ringingDeviceMac = ringingDeviceMac,
                                onSelectDevice = onSelectDevice,
                                onToggleAudioRing = onToggleAudioRing,
                            )
                        }
                    }

                    if (unnamedCount > 0) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            TextButton(onClick = { showUnnamedDevices = !showUnnamedDevices }) {
                                Text(
                                    text = if (showUnnamedDevices) "隐藏无名设备" else "显示无名设备 ($unnamedCount)",
                                    color = InkSecondary,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        color = InkSecondary,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Medium,
    )
}

@Composable
private fun GroupedDeviceList(
    devices: List<ScannedBleDevice>,
    duplicateNames: Set<String>,
    currentLockedMac: String?,
    activeProfileName: String,
    ringingDeviceMac: String?,
    onSelectDevice: (ScannedBleDevice) -> Unit,
    onToggleAudioRing: (ScannedBleDevice) -> Unit,
) {
    Surface(
        color = InstrumentSurface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, InstrumentDivider),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            devices.forEachIndexed { index, device ->
                val isSelected = DeviceMatcher.isSameMac(device.macAddress, currentLockedMac)
                DeviceRow(
                    device = device,
                    hasDuplicateName = device.displayName in duplicateNames,
                    activeProfileName = activeProfileName,
                    isSelected = isSelected,
                    ringingDeviceMac = ringingDeviceMac,
                    onClick = { onSelectDevice(device) },
                    onToggleAudioRing = { onToggleAudioRing(device) },
                )
                if (index < devices.lastIndex) {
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

@Composable
private fun DeviceRow(
    device: ScannedBleDevice,
    hasDuplicateName: Boolean,
    activeProfileName: String,
    isSelected: Boolean,
    ringingDeviceMac: String?,
    onClick: () -> Unit,
    onToggleAudioRing: () -> Unit,
) {
    val isSelectable = device.isBleCapable
    val canRingAudio = !device.isBleCapable && device.isConnectedAudioOutput
    val isRinging = canRingAudio && DeviceMatcher.isSameMac(device.macAddress, ringingDeviceMac)
    val titleColor = if (isSelectable || canRingAudio) InkPrimary else InkTertiary

    val subtitle = if (isRinging) {
        "正在播放寻物音…"
    } else {
        buildDeviceSubtitle(device, activeProfileName, hasDuplicateName)
    }
    val rssi = device.rssi
    val rssiText = formatDeviceStatusText(device)
    val rssiColor = when {
        !isSelectable -> InkTertiary
        rssi == null -> InkSecondary
        rssi >= -65 -> ProximityEmerald
        else -> InkSecondary
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = isSelectable, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = device.displayName,
                color = titleColor,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (isSelected && isSelectable) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    color = when {
                        isRinging -> SignalCobalt
                        canRingAudio -> InkSecondary
                        else -> InkTertiary
                    },
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (canRingAudio) {
            Spacer(modifier = Modifier.width(12.dp))
            Surface(
                color = if (isRinging) {
                    DangerCrimson.copy(alpha = 0.12f)
                } else {
                    SignalCobalt.copy(alpha = 0.10f)
                },
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.clickable(onClick = onToggleAudioRing),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = if (isRinging) {
                            Icons.Rounded.Stop
                        } else {
                            Icons.AutoMirrored.Rounded.VolumeUp
                        },
                        contentDescription = if (isRinging) "停止" else "响铃",
                        tint = if (isRinging) DangerCrimson else SignalCobalt,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (isRinging) "停止" else "响铃",
                        color = if (isRinging) DangerCrimson else SignalCobalt,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        } else if (rssiText.isNotEmpty() || (isSelected && isSelectable)) {
            Spacer(modifier = Modifier.width(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (rssiText.isNotEmpty()) {
                    Text(
                        text = rssiText,
                        color = rssiColor,
                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Medium,
                    )
                }
                if (isSelected && isSelectable) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "当前已选",
                        tint = SignalCobalt,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}
