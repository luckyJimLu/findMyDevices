package com.findmydevices

import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.findmydevices.di.AppContainer
import com.findmydevices.permissions.BlePermissionPolicy
import com.findmydevices.permissions.BlePermissionState
import com.findmydevices.ui.PermissionGateScreen
import com.findmydevices.ui.TrackerHostScreen
import com.findmydevices.ui.TrackerViewModel
import com.findmydevices.ui.theme.FindMyDevicesTheme

class MainActivity : ComponentActivity() {
    private val appContainer by lazy { AppContainer(applicationContext) }

    private var permissionState by mutableStateOf<BlePermissionState>(
        BlePermissionState.Missing(BlePermissionPolicy.requiredRuntimePermissions()),
    )

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        refreshPermissionState()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        volumeControlStream = AudioManager.STREAM_MUSIC
        refreshPermissionState()

        setContent {
            FindMyDevicesTheme {
                PermissionGateScreen(
                    permissionState = permissionState,
                    onRequestPermissions = {
                        val missing = (permissionState as? BlePermissionState.Missing)
                            ?.missingPermissions
                            ?: BlePermissionPolicy.requiredRuntimePermissions()
                        permissionLauncher.launch(missing.toTypedArray())
                    },
                ) {
                    val trackerViewModel: TrackerViewModel = viewModel(
                        factory = TrackerViewModel.factory(appContainer),
                    )
                    TrackerHostScreen(viewModel = trackerViewModel)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionState()
    }

    private fun refreshPermissionState() {
        val granted = BlePermissionPolicy.requiredRuntimePermissions()
            .filter { permission ->
                ContextCompat.checkSelfPermission(this, permission) ==
                    PackageManager.PERMISSION_GRANTED
            }
            .toSet()
        permissionState = BlePermissionPolicy.evaluate(granted)
    }
}
