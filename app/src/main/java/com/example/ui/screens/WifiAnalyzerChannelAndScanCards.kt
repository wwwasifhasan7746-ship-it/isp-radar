package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LocationOff
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.analyzer.BandChannelAnalysis
import com.example.domain.analyzer.WifiChannelAnalyzer
import com.example.domain.model.NearbyWifiAp
import com.example.domain.model.WifiBand
import com.example.domain.model.WifiScanState
import com.example.domain.model.WifiSignalQuality
import com.example.ui.components.LightCard
import com.example.ui.components.MetricKeyValueRow
import com.example.ui.components.PillTone
import com.example.ui.components.StatusPill
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.DividerSubtle
import com.example.ui.theme.LightBgSecondary
import com.example.ui.theme.LightCardBg
import com.example.ui.theme.PrimaryBlue
import com.example.ui.theme.PrimaryBlueBorder
import com.example.ui.theme.PrimaryBlueSoft
import com.example.ui.theme.SecondaryCyan
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LocationDisabledBanner(
    onOpenLocationSettings: () -> Unit,
) {
    LightCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("wifi_location_disabled_card"),
        borderColor = PrimaryBlueBorder,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.LocationOff,
                contentDescription = null,
                tint = PrimaryBlue,
                modifier = Modifier.size(22.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Enable Location to Scan Wi-Fi",
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                )
                Text(
                    text = "Android requires system Location turned on to read SSID/BSSID and scan nearby Wi-Fi networks.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Button(
            onClick = onOpenLocationSettings,
            modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize(),
            colors = ButtonDefaults.buttonColors(
                containerColor = PrimaryBlue,
                contentColor = LightCardBg,
            ),
        ) {
            Icon(Icons.Outlined.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Open Location Settings")
        }
    }
}

@Composable
fun WifiScanControlCard(
    scanState: WifiScanState,
    isPermissionGranted: Boolean,
    canRequestPermissionAgain: Boolean,
    isLocationEnabled: Boolean,
    onScanClick: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    onOpenAppSettings: () -> Unit,
) {
    val isScanning = scanState is WifiScanState.Scanning

    val (stateLabel, stateTone, stateNote) = when (scanState) {
        WifiScanState.Idle -> when {
            !isPermissionGranted -> Triple(
                "Permission Required",
                PillTone.WARNING,
                "Grant Wi-Fi / Location permission before scanning nearby APs.",
            )
            !isLocationEnabled -> Triple(
                "Location Disabled",
                PillTone.WARNING,
                "Enable Location to Scan Wi-Fi.",
            )
            else -> Triple(
                "Ready to Scan",
                PillTone.NEUTRAL,
                "Tap Scan Nearby Wi-Fi to query Android WifiManager.",
            )
        }
        WifiScanState.PermissionRequired -> Triple(
            "Permission Required",
            PillTone.WARNING,
            "Wi-Fi scan permission is missing.",
        )
        WifiScanState.LocationDisabled -> Triple(
            "Location Disabled",
            PillTone.WARNING,
            "Enable Location to Scan Wi-Fi.",
        )
        WifiScanState.Scanning -> Triple(
            "Scanning",
            PillTone.INFO,
            "Requesting live Wi-Fi scan from Android OS...",
        )
        is WifiScanState.Failed -> Triple(
            "Scan Failed",
            PillTone.ERROR,
            scanState.reason,
        )
        is WifiScanState.Unavailable -> Triple(
            "Scan Failed",
            PillTone.ERROR,
            scanState.reason,
        )
        is WifiScanState.Success -> {
            val timeStr = SimpleDateFormat("HH:mm:ss", Locale.ENGLISH)
                .format(Date(scanState.scannedAtEpochMs))
            when {
                scanState.isThrottled -> Triple(
                    "Scan Throttled",
                    PillTone.WARNING,
                    "Android throttled a fresh scan at $timeStr; displaying cached scan results (${scanState.accessPoints.size} networks).",
                )
                scanState.accessPoints.isEmpty() -> Triple(
                    "No Networks Found",
                    PillTone.NEUTRAL,
                    "Scan completed at $timeStr with 0 access points detected.",
                )
                else -> Triple(
                    "Scan Completed",
                    PillTone.SUCCESS,
                    "Completed at $timeStr • ${scanState.accessPoints.size} networks detected.",
                )
            }
        }
    }

    LightCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("wifi_scan_control_card"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Radar,
                    contentDescription = null,
                    tint = PrimaryBlue,
                )
                Text(
                    text = "Nearby Wi-Fi Scan",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                )
            }
            StatusPill(text = stateLabel, tone = stateTone, showDot = isScanning)
        }

        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stateNote,
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
        )
        Spacer(modifier = Modifier.height(12.dp))

        Button(
            onClick = onScanClick,
            enabled = !isScanning,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("wifi_analyzer_scan_button"),
            shape = MaterialTheme.shapes.medium,
            colors = ButtonDefaults.buttonColors(
                containerColor = PrimaryBlue,
                contentColor = LightCardBg,
            ),
        ) {
            if (isScanning) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = LightCardBg,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Scanning...")
            } else {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = when {
                        !isPermissionGranted && !canRequestPermissionAgain -> "Open App Settings"
                        !isPermissionGranted -> "Grant Permission & Scan"
                        !isLocationEnabled -> "Enable Location to Scan Wi-Fi"
                        else -> "Scan Nearby Wi-Fi"
                    },
                )
            }
        }

        if (scanState is WifiScanState.LocationDisabled) {
            Spacer(modifier = Modifier.height(6.dp))
            TextButton(onClick = onOpenLocationSettings) {
                Text("Go to Location Settings", color = PrimaryBlue)
            }
        } else if (!isPermissionGranted && !canRequestPermissionAgain) {
            Spacer(modifier = Modifier.height(6.dp))
            TextButton(onClick = onOpenAppSettings) {
                Text("Manage Permission in Settings", color = PrimaryBlue)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WifiChannelAnalysisCard(
    selectedBand: WifiBand,
    is6GHzSupported: Boolean,
    analysis: BandChannelAnalysis,
    connectedBssid: String?,
    onSelectBand: (WifiBand) -> Unit,
) {
    val bands = buildList {
        add(WifiBand.BAND_2_4_GHZ)
        add(WifiBand.BAND_5_GHZ)
        if (is6GHzSupported || (selectedBand == WifiBand.BAND_6_GHZ)) {
            add(WifiBand.BAND_6_GHZ)
        }
    }

    LightCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("wifi_channel_analysis_card"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Wi-Fi Channel Analysis",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                )
                Text(
                    text = "Estimated Channel Overlap & RSSI distribution",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
            StatusPill(
                text = "${analysis.accessPoints.size} ON ${selectedBand.label}",
                tone = PillTone.INFO,
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            bands.forEach { band ->
                val selected = selectedBand == band
                FilterChip(
                    selected = selected,
                    onClick = { onSelectBand(band) },
                    label = { Text(band.label) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = PrimaryBlueSoft,
                        selectedLabelColor = PrimaryBlue,
                        containerColor = LightBgSecondary,
                        labelColor = TextSecondary,
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = selected,
                        borderColor = BorderSubtle,
                        selectedBorderColor = PrimaryBlueBorder,
                    ),
                )
            }
            if (!is6GHzSupported) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = LightBgSecondary,
                    border = BorderStroke(1.dp, BorderSubtle),
                ) {
                    Text(
                        text = "6 GHz Unsupported",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextTertiary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        WifiChannelChartCanvas(
            analysis = analysis,
            connectedBssid = connectedBssid,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Estimated Channel Overlap: plotted strictly from detected AP center channels and reported signal strengths (dBm).",
            style = MaterialTheme.typography.labelSmall,
            color = TextTertiary,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChannelCongestionAnalysisCard(
    analysis: BandChannelAnalysis,
    totalDetectedCount: Int,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
) {
    LightCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("wifi_congestion_card"),
        onClick = onToggleExpanded,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Outlined.Analytics, contentDescription = null, tint = SecondaryCyan)
                Column {
                    Text(
                        text = "Channel Congestion Analysis",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                    )
                    Text(
                        text = if (expanded) "Tap to collapse breakdown" else "Tap to expand per-channel overlap details",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusPill(text = analysis.band.label, tone = PillTone.NEUTRAL)
                IconButton(
                    onClick = onToggleExpanded,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("wifi_congestion_expand_button"),
                ) {
                    Icon(
                        imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = if (expanded) "Collapse congestion analysis" else "Expand congestion analysis",
                        tint = PrimaryBlue,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        MetricKeyValueRow("Detected Networks (All Bands)", "$totalDetectedCount")
        HorizontalDivider(color = DividerSubtle)
        MetricKeyValueRow("Networks on ${analysis.band.label}", "${analysis.accessPoints.size}")
        HorizontalDivider(color = DividerSubtle)
        MetricKeyValueRow(
            "Estimated Channel Overlap",
            if (analysis.estimatedOverlapCount > 0) {
                "${analysis.estimatedOverlapCount} APs overlapping"
            } else if (analysis.accessPoints.isEmpty()) {
                "Unavailable"
            } else {
                "None detected"
            },
        )

        AnimatedVisibility(visible = expanded) {
            Column(modifier = Modifier.padding(top = 4.dp)) {
                HorizontalDivider(color = DividerSubtle)
                MetricKeyValueRow(
                    "Strong Competing Signals (≥ -65 dBm)",
                    "${analysis.strongCompetingSignals.size}",
                )

                if (analysis.networksPerChannel.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Networks per Channel",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        analysis.networksPerChannel.forEach { (ch, count) ->
                            StatusPill(
                                text = "Ch $ch: $count",
                                tone = if (count >= 3) PillTone.WARNING else PillTone.INFO,
                            )
                        }
                    }
                }

                if (analysis.estimatedOverlapNotes.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    analysis.estimatedOverlapNotes.forEach { pairNote ->
                        Text(
                            text = "• $pairNote",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.small,
                    color = if (analysis.suggestedChannel != null) PrimaryBlueSoft else LightBgSecondary,
                    border = BorderStroke(
                        1.dp,
                        if (analysis.suggestedChannel != null) PrimaryBlueBorder else BorderSubtle,
                    ),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = if (analysis.suggestedChannel != null) {
                                "Suggested Channel — Based on Nearby Scan Results: Ch ${analysis.suggestedChannel}"
                            } else {
                                "Suggested Channel — Based on Nearby Scan Results: Unavailable"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = if (analysis.suggestedChannel != null) PrimaryBlue else TextPrimary,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = analysis.suggestionReason,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = null,
                        tint = TextTertiary,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = analysis.disclaimer,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextTertiary,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AnalyzerNearbyApCard(
    ap: NearbyWifiAp,
    isConnectedAp: Boolean,
) {
    val quality = WifiChannelAnalyzer.classifySignalQuality(ap.rssiDbm)
    val signalTone = when (quality) {
        WifiSignalQuality.EXCELLENT, WifiSignalQuality.GOOD -> PillTone.SUCCESS
        WifiSignalQuality.FAIR -> PillTone.WARNING
        WifiSignalQuality.WEAK -> PillTone.ERROR
        WifiSignalQuality.UNAVAILABLE -> PillTone.NEUTRAL
    }

    LightCard(
        modifier = Modifier.fillMaxWidth(),
        borderColor = if (isConnectedAp) PrimaryBlueBorder else BorderSubtle,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = ap.ssid,
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (isConnectedAp) {
                        StatusPill(text = "CONNECTED", tone = PillTone.INFO)
                    }
                }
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
                text = "${ap.rssiDbm} dBm • ${quality.label}",
                tone = signalTone,
            )
        }

        Spacer(modifier = Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            StatusPill(text = ap.band.label, tone = PillTone.NEUTRAL)
            StatusPill(text = "${ap.frequencyMhz} MHz", tone = PillTone.NEUTRAL)
            ap.channel?.let { StatusPill(text = "Ch $it", tone = PillTone.INFO) }
            ap.channelWidthMhz?.let { StatusPill(text = "${it} MHz", tone = PillTone.NEUTRAL) }
            StatusPill(text = ap.securityLabel, tone = PillTone.NEUTRAL)
        }
    }
}

@Composable
fun EmptyScanStateCard(
    title: String,
    message: String,
) {
    LightCard(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = TextPrimary,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
        )
    }
}
