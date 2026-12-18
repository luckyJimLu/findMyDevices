package com.findmydevices.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.BluetoothSearching
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.findmydevices.R
import com.findmydevices.permissions.BlePermissionState
import com.findmydevices.ui.theme.InkPrimary
import com.findmydevices.ui.theme.InkSecondary
import com.findmydevices.ui.theme.InstrumentCanvas
import com.findmydevices.ui.theme.InstrumentDivider
import com.findmydevices.ui.theme.InstrumentSurface
import com.findmydevices.ui.theme.SignalCobalt

@Composable
fun PermissionGateScreen(
    permissionState: BlePermissionState,
    onRequestPermissions: () -> Unit,
    modifier: Modifier = Modifier,
    contentWhenGranted: @Composable () -> Unit,
) {
    when (permissionState) {
        is BlePermissionState.Missing -> {
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .background(InstrumentCanvas)
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.Start,
            ) {
                Surface(
                    color = InstrumentSurface,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, InstrumentDivider),
                    modifier = Modifier.size(48.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.BluetoothSearching,
                            contentDescription = null,
                            tint = SignalCobalt,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(20.dp))
                Text(
                    text = stringResource(R.string.permission_title),
                    color = InkPrimary,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.permission_subtitle),
                    color = InkSecondary,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(modifier = Modifier.height(28.dp))
                Button(
                    onClick = onRequestPermissions,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SignalCobalt,
                        contentColor = Color.White,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                ) {
                    Text(
                        text = stringResource(R.string.permission_grant_button),
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }

        BlePermissionState.Granted -> contentWhenGranted()
    }
}
