package com.example.ui.screens

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.model.WifiScanState
import com.example.ui.components.ContextualPermissionCard
import com.example.ui.components.LightTabHeader
import com.example.ui.components.PillTone
import com.example.ui.components.StatusPill
import com.example.ui.theme.LightBgMain
import com.example.ui.theme.PrimaryBlue
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.WifiAnalyzerViewModel

@Composable
fun WifiAnalyzerScreen(
    viewModel: WifiAnalyzerViewModel,
    onOpenNearby: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = context as? Activity
    val lifecycleOwner = LocalLifecycleOwner.current

    // Keyed on permissionRevision & wifiPermissionAsked so OS revocation on Settings return re-evaluates immediately
    @Suppress("UNUSED_EXPRESSION")
    uiState.permissionRevision
    val permStatus = viewModel.evaluatePermission(activity)

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        viewModel.onPermissionOutcome()
    }

    LaunchedEffect(Unit) {
        viewModel.refreshLocalState()
    }

    // Lifecycle & battery protection: stop Signal, Throughput & Latency monitors when leaving screen or backgrounded
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshLocalState()
            } else if (event == Lifecycle.Event.ON_STOP) {
                viewModel.stopAllMonitors()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.stopAllMonitors()
        }
    }

    val wifi = uiState.wifiConnection
    val scanState = uiState.wifiScanState
    val nearbyAps = (scanState as? WifiScanState.Success)?.accessPoints.orEmpty()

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
                .statusBarsPadding()
                .testTag("wifi_analyzer_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Header
            item {
                LightTabHeader(
                    title = "Wi-Fi Analyzer",
                    subtitle = "Link, signal, throughput, latency & channels",
                    badgeText = if (wifi.isWifiActive) "WI-FI ACTIVE" else "DISCONNECTED",
                    badgeTone = if (wifi.isWifiActive) PillTone.SUCCESS else PillTone.NEUTRAL,
                )
            }

            // Contextual Permission Card / Location Banner (when missing)
            if (!permStatus.isGranted) {
                item {
                    ContextualPermissionCard(
                        status = permStatus,
                        onRequestPermission = {
                            permissionLauncher.launch(permStatus.requiredPermissions.toTypedArray())
                        },
                        onOpenSettings = { viewModel.openAppSettings(context) },
                    )
                }
            } else if (!wifi.isLocationEnabled) {
                item {
                    LocationDisabledBanner(
                        onOpenLocationSettings = { viewModel.openLocationSettings(context) },
                    )
                }
            }

            // 1. My Link (Current Wi-Fi Connection + Expandable IP/Gateway/DNS Details)
            item {
                MyLinkWifiCard(
                    uiState = uiState,
                    isPermissionGranted = permStatus.isGranted,
                    onToggleDetailsExpanded = viewModel::toggleDetailsExpanded,
                )
            }

            // 2. Signal Strength Monitor
            item {
                SignalStrengthMonitorCard(
                    uiState = uiState,
                    onStart = viewModel::startSignalMonitor,
                    onStop = viewModel::stopSignalMonitor,
                    onClear = viewModel::clearSignalHistory,
                )
            }

            // 3. Throughput Monitor (Device-wide OS TrafficStats)
            item {
                ThroughputMonitorCard(
                    uiState = uiState,
                    onStart = viewModel::startThroughputMonitor,
                    onStop = viewModel::stopThroughputMonitor,
                    onClear = viewModel::clearThroughputHistory,
                    onSelectInterval = viewModel::setThroughputInterval,
                )
            }

            // 4. Latency Monitor (Router Gateway, DNS, Cloudflare, Google)
            item {
                LatencyMonitorCard(
                    uiState = uiState,
                    onStart = viewModel::startLatencyMonitor,
                    onStop = viewModel::stopLatencyMonitor,
                    onClear = viewModel::clearLatencyHistory,
                )
            }

            // 5. Wi-Fi Channel Analysis & Congestion Summary
            item {
                WifiChannelAnalysisCard(
                    selectedBand = uiState.selectedBand,
                    is6GHzSupported = uiState.is6GHzSupported,
                    analysis = uiState.channelAnalysis,
                    connectedBssid = wifi.bssid,
                    onSelectBand = viewModel::selectBand,
                )
            }

            item {
                ChannelCongestionAnalysisCard(
                    analysis = uiState.channelAnalysis,
                    totalDetectedCount = nearbyAps.size,
                    expanded = uiState.congestionExpanded,
                    onToggleExpanded = viewModel::toggleCongestionExpanded,
                )
            }

            // 6. Nearby Wi-Fi Networks
            item {
                WifiScanControlCard(
                    scanState = scanState,
                    isPermissionGranted = permStatus.isGranted,
                    canRequestPermissionAgain = permStatus.canRequestAgain,
                    isLocationEnabled = wifi.isLocationEnabled,
                    onScanClick = {
                        if (!permStatus.isGranted) {
                            if (permStatus.canRequestAgain) {
                                permissionLauncher.launch(permStatus.requiredPermissions.toTypedArray())
                            } else {
                                viewModel.openAppSettings(context)
                            }
                        } else if (!wifi.isLocationEnabled) {
                            viewModel.openLocationSettings(context)
                        } else {
                            viewModel.scanNearbyWifi()
                        }
                    },
                    onOpenLocationSettings = { viewModel.openLocationSettings(context) },
                    onOpenAppSettings = { viewModel.openAppSettings(context) },
                )
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Nearby Wi-Fi Networks",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                        )
                        Text(
                            text = "Sorted strongest to weakest RSSI",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        StatusPill(
                            text = "${nearbyAps.size} APs",
                            tone = if (nearbyAps.isNotEmpty()) PillTone.INFO else PillTone.NEUTRAL,
                        )
                        TextButton(
                            onClick = onOpenNearby,
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Text("Full List", color = PrimaryBlue)
                        }
                    }
                }
            }

            when (scanState) {
                WifiScanState.Idle -> {
                    item {
                        EmptyScanStateCard(
                            title = "Ready to Scan",
                            message = "Tap Scan Nearby Wi-Fi above to query Android WifiManager scan results.",
                        )
                    }
                }
                WifiScanState.PermissionRequired -> {
                    item {
                        EmptyScanStateCard(
                            title = "Permission Required",
                            message = "Grant Location & Nearby Wi-Fi permission to list nearby networks.",
                        )
                    }
                }
                WifiScanState.LocationDisabled -> {
                    item {
                        EmptyScanStateCard(
                            title = "Enable Location to Scan Wi-Fi",
                            message = "System Location is turned off. Android requires Location enabled for Wi-Fi scan results.",
                        )
                    }
                }
                WifiScanState.Scanning -> {
                    item {
                        EmptyScanStateCard(
                            title = "Scanning",
                            message = "Querying WifiManager for nearby access points...",
                        )
                    }
                }
                is WifiScanState.Failed -> {
                    item {
                        EmptyScanStateCard(
                            title = "Scan Failed",
                            message = scanState.reason,
                        )
                    }
                }
                is WifiScanState.Unavailable -> {
                    item {
                        EmptyScanStateCard(
                            title = "Scan Unavailable",
                            message = scanState.reason,
                        )
                    }
                }
                is WifiScanState.Success -> {
                    if (scanState.accessPoints.isEmpty()) {
                        item {
                            EmptyScanStateCard(
                                title = "No Networks Found",
                                message = "Android returned 0 nearby access points in this scan.",
                            )
                        }
                    } else {
                        itemsIndexed(
                            items = scanState.accessPoints,
                            key = { index, ap -> "${index}_${ap.bssid}_${ap.frequencyMhz}" },
                        ) { _, ap ->
                            AnalyzerNearbyApCard(
                                ap = ap,
                                isConnectedAp = !wifi.bssid.isNullOrBlank() &&
                                    ap.bssid.equals(wifi.bssid, ignoreCase = true),
                            )
                        }
                    }
                }
            }

            // 7. Wi-Fi Calling Shortcut
            item {
                WifiCallingShortcutCard(
                    wifiCalling = uiState.wifiCalling,
                    onOpenSettings = { viewModel.openWifiCallingSettings(context) },
                )
            }
        }
    }
}
