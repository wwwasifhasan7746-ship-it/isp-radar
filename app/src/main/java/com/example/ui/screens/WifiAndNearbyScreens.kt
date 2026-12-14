package com.example.ui.screens

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.model.NearbyWifiAp
import com.example.domain.model.WifiScanState
import com.example.permissions.PermissionFeature
import com.example.ui.components.ContextualPermissionCard
import com.example.ui.components.LightCard
import com.example.ui.components.LightTabHeader
import com.example.ui.components.LimitationNoticeCard
import com.example.ui.components.PillTone
import com.example.ui.components.StatusPill
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.LightBgMain
import com.example.ui.theme.LightCardBg
import com.example.ui.theme.PrimaryBlue
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.IspRadarUiState
import com.example.ui.viewmodel.IspRadarViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun NearbyWifiScreen(
    uiState: IspRadarUiState,
    viewModel: IspRadarViewModel,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val permStatus = viewModel.evaluatePermission(PermissionFeature.WIFI_SCAN_AND_SSID, activity)
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        viewModel.onPermissionOutcome(PermissionFeature.WIFI_SCAN_AND_SSID)
    }

    val scanState = uiState.wifiScanState

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(LightBgMain),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 620.dp)
                .statusBarsPadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                LightTabHeader(
                    title = "Nearby Wi-Fi",
                    subtitle = "Detected access points via native WifiManager",
                    badgeText = when (scanState) {
                        is WifiScanState.Success -> if (scanState.isThrottled) "THROTTLED" else "${scanState.accessPoints.size} FOUND"
                        WifiScanState.PermissionRequired -> "PERMISSION"
                        WifiScanState.LocationDisabled -> "LOCATION OFF"
                        WifiScanState.Scanning -> "SCANNING"
                        is WifiScanState.Failed -> "FAILED"
                        else -> "READY"
                    },
                    badgeTone = when (scanState) {
                        is WifiScanState.Success -> if (scanState.isThrottled) PillTone.WARNING else PillTone.SUCCESS
                        WifiScanState.PermissionRequired, WifiScanState.LocationDisabled -> PillTone.WARNING
                        is WifiScanState.Failed -> PillTone.ERROR
                        else -> PillTone.INFO
                    },
                )
            }

            if (!permStatus.isGranted) {
                item {
                    ContextualPermissionCard(
                        status = permStatus,
                        onRequestPermission = {
                            launcher.launch(permStatus.requiredPermissions.toTypedArray())
                        },
                        onOpenSettings = { viewModel.openAppSettings(context) },
                    )
                }
            } else {
                item {
                    OutlinedButton(
                        onClick = { viewModel.refreshWifiAndScanNearby() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("nearby_scan_button"),
                        border = BorderStroke(1.5.dp, PrimaryBlue),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = LightCardBg,
                            contentColor = PrimaryBlue,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Scan Nearby Wi-Fi Networks")
                    }
                }
            }

            when (scanState) {
                WifiScanState.Idle -> {
                    item {
                        LimitationNoticeCard(
                            text = if (permStatus.isGranted) {
                                "Tap Scan Nearby Wi-Fi Networks to query WifiManager.getScanResults()."
                            } else {
                                "Grant Wi-Fi / Location permission above to scan nearby access points."
                            },
                        )
                    }
                }

                WifiScanState.PermissionRequired -> {
                    item {
                        LimitationNoticeCard(
                            text = "Nearby Wi-Fi scanning requires permission. No synthetic access points are displayed.",
                        )
                    }
                }

                WifiScanState.LocationDisabled -> {
                    item {
                        LightCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "Enable Location to Scan Wi-Fi",
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Android requires system Location to be turned on before WifiManager returns nearby scan results.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Button(
                                onClick = { viewModel.permissionManager.openLocationSettings(context) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = PrimaryBlue,
                                    contentColor = LightCardBg,
                                ),
                            ) {
                                Text("Open Location Settings")
                            }
                        }
                    }
                }

                WifiScanState.Scanning -> {
                    item {
                        LimitationNoticeCard(text = "Querying Android WifiManager scan results...")
                    }
                }

                is WifiScanState.Failed -> {
                    item {
                        LightCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "Scan Failed",
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = scanState.reason,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                        }
                    }
                }

                is WifiScanState.Unavailable -> {
                    item {
                        LightCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "Scan Unavailable",
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = scanState.reason,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                        }
                    }
                }

                is WifiScanState.Success -> {
                    val timeLabel = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
                        .format(Date(scanState.scannedAtEpochMs))
                    item {
                        LimitationNoticeCard(
                            text = scanState.osThrottledNotice
                                ?: "Last scan completed at $timeLabel. Android limits background/foreground scan frequency to protect battery.",
                        )
                    }
                    if (scanState.accessPoints.isEmpty()) {
                        item {
                            LightCard(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = "No Networks Found",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary,
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Android returned 0 scan results. Ensure device Location toggle and Wi-Fi radio are turned on.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                )
                            }
                        }
                    } else {
                        itemsIndexed(
                            items = scanState.accessPoints,
                            key = { index, ap -> "${index}_${ap.bssid}_${ap.frequencyMhz}" },
                        ) { _, ap ->
                            NearbyApCard(ap = ap)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NearbyApCard(ap: NearbyWifiAp) {
    val signalTone = when {
        ap.rssiDbm >= -60 -> PillTone.SUCCESS
        ap.rssiDbm >= -75 -> PillTone.WARNING
        else -> PillTone.ERROR
    }
    LightCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = ap.ssid,
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = ap.bssid,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            StatusPill(
                text = "${ap.rssiDbm} dBm",
                tone = signalTone,
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StatusPill(text = "${ap.frequencyMhz} MHz", tone = PillTone.NEUTRAL)
            ap.channel?.let { StatusPill(text = "Ch $it", tone = PillTone.INFO) }
            Surface(
                shape = MaterialTheme.shapes.extraSmall,
                color = LightBgMain,
                border = BorderStroke(1.dp, BorderSubtle),
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = ap.capabilities,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
    }
}
