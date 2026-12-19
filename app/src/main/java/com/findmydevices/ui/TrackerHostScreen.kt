package com.findmydevices.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.findmydevices.ui.theme.InkSecondary
import com.findmydevices.ui.theme.InstrumentCanvas
import com.findmydevices.ui.theme.InstrumentDivider
import com.findmydevices.ui.theme.InstrumentSurface
import com.findmydevices.ui.theme.SignalCobalt

@Composable
fun TrackerHostScreen(
    viewModel: TrackerViewModel,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> viewModel.onForegroundResume()
                Lifecycle.Event.ON_PAUSE -> viewModel.onForegroundPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            viewModel.onForegroundResume()
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.onForegroundPause()
        }
    }

    if (uiState.isInitializing) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(InstrumentCanvas),
        )
        return
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = InstrumentCanvas,
        bottomBar = {
            InstrumentBottomBar(
                selectedTab = uiState.selectedTab,
                onSelectTab = viewModel::selectTab,
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(bottom = innerPadding.calculateBottomPadding()),
        ) {
            when (uiState.selectedTab) {
                AppTab.FINDER -> DeviceRadarScreen(
                    lockedDevice = uiState.lockedDevice,
                    result = uiState.finderResult,
                    finderState = uiState.finderState,
                    phoneYawDeg = uiState.currentYawDeg,
                    isMuted = uiState.isMuted,
                    isSensorAccuracyUnreliable = uiState.isSensorAccuracyUnreliable,
                    isUsingGattPolling = uiState.isUsingGattPolling,
                    onToggleMute = viewModel::toggleMute,
                    onOpenDevices = { viewModel.selectTab(AppTab.DEVICES) },
                )

                AppTab.DEVICES -> DevicesScreen(
                    devices = uiState.scannedDevices,
                    lockedDevice = uiState.lockedDevice,
                    activeProfileName = uiState.activeProfileName,
                    ringingDeviceMac = uiState.ringingDeviceMac,
                    isRefreshing = uiState.isRefreshingDevices,
                    onRefresh = viewModel::refreshDevices,
                    onSelectDevice = viewModel::selectDevice,
                    onToggleAudioRing = viewModel::toggleAudioRing,
                    onForgetDevice = viewModel::forgetSavedDevice,
                )

                AppTab.CALIBRATION -> CalibrationScreen(
                    lockedDevice = uiState.lockedDevice,
                    settings = uiState.calibrationSettings,
                    currentFilteredRssi = uiState.finderResult?.filteredRssi,
                    currentYawDeg = uiState.currentYawDeg,
                    isUsingGattPolling = uiState.isUsingGattPolling,
                    onSelectPreset = viewModel::selectCalibrationPreset,
                    onCalibrateAtOneMeter = viewModel::calibrateAtOneMeter,
                    onResetCalibration = viewModel::resetCalibration,
                    onResetDirectionCalibration = viewModel::resetDirectionCalibration,
                    onNavigateToFinder = { viewModel.selectTab(AppTab.FINDER) },
                )
            }
        }
    }
}

@Composable
private fun InstrumentBottomBar(
    selectedTab: AppTab,
    onSelectTab: (AppTab) -> Unit,
) {
    Surface(
        color = InstrumentSurface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.navigationBarsPadding()) {
            HorizontalDivider(color = InstrumentDivider, thickness = 1.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(60.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BottomTabItem(
                    label = "寻物",
                    icon = Icons.Rounded.Explore,
                    selected = selectedTab == AppTab.FINDER,
                    onClick = { onSelectTab(AppTab.FINDER) },
                    modifier = Modifier.weight(1f),
                )
                BottomTabItem(
                    label = "设备",
                    icon = Icons.Rounded.Bluetooth,
                    selected = selectedTab == AppTab.DEVICES,
                    onClick = { onSelectTab(AppTab.DEVICES) },
                    modifier = Modifier.weight(1f),
                )
                BottomTabItem(
                    label = "校准",
                    icon = Icons.Rounded.Tune,
                    selected = selectedTab == AppTab.CALIBRATION,
                    onClick = { onSelectTab(AppTab.CALIBRATION) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun BottomTabItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val contentColor = if (selected) SignalCobalt else InkSecondary
    val interactionSource = remember { MutableInteractionSource() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = contentColor,
            modifier = Modifier.size(22.dp),
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            color = contentColor,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}
