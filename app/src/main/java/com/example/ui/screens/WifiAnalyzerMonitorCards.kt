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
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.PhoneInTalk
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SignalCellularAlt
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.network.LatencyTargetStatus
import com.example.data.network.ThroughputInterval
import com.example.data.network.WifiCallingSupportState
import com.example.data.network.WifiLatencyTargetItem
import com.example.domain.analyzer.WifiChannelAnalyzer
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
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.viewmodel.WifiAnalyzerUiState
import java.util.Locale

@Composable
fun MyLinkWifiCard(
    uiState: WifiAnalyzerUiState,
    isPermissionGranted: Boolean,
    onToggleDetailsExpanded: () -> Unit,
) {
    val wifi = uiState.wifiConnection
    val conn = uiState.connectivity
    val quality = if (wifi.isWifiActive) {
        WifiChannelAnalyzer.classifySignalQuality(wifi.rssiDbm)
    } else {
        WifiSignalQuality.UNAVAILABLE
    }

    val missingCredLabel = when {
        !wifi.isWifiActive -> "Unavailable"
        !isPermissionGranted -> "Permission Required"
        !wifi.isLocationEnabled -> "Location Disabled"
        else -> "Unavailable"
    }

    LightCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("wifi_current_connection_card"),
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
                Icon(
                    imageVector = Icons.Outlined.Wifi,
                    contentDescription = null,
                    tint = PrimaryBlue,
                )
                Column {
                    Text(
                        text = "My Link",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                    )
                    Text(
                        text = wifi.statusNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            StatusPill(
                text = if (wifi.isWifiActive) "CONNECTED" else "INACTIVE",
                tone = if (wifi.isWifiActive) PillTone.SUCCESS else PillTone.NEUTRAL,
                showDot = wifi.isWifiActive,
            )
        }

        Spacer(modifier = Modifier.height(12.dp))
        RssiStrengthBar(
            rssiDbm = if (wifi.isWifiActive) wifi.rssiDbm else null,
            quality = quality,
        )
        Spacer(modifier = Modifier.height(10.dp))

        MetricKeyValueRow("SSID", wifi.ssid ?: missingCredLabel)
        HorizontalDivider(color = DividerSubtle)
        MetricKeyValueRow("BSSID", wifi.bssid ?: missingCredLabel)
        HorizontalDivider(color = DividerSubtle)
        MetricKeyValueRow(
            "Link Speed",
            if (wifi.isWifiActive && wifi.linkSpeedMbps != null) "${wifi.linkSpeedMbps} Mbps" else "Unavailable",
        )
        HorizontalDivider(color = DividerSubtle)
        MetricKeyValueRow(
            "Frequency & Channel",
            if (wifi.isWifiActive && wifi.frequencyMhz != null) {
                "${wifi.frequencyMhz} MHz${wifi.channel?.let { " (Ch $it)" } ?: ""}"
            } else {
                "Unavailable"
            },
        )
        HorizontalDivider(color = DividerSubtle)
        MetricKeyValueRow("Wi-Fi Band", wifi.bandLabel ?: "Unavailable")
        HorizontalDivider(color = DividerSubtle)
        MetricKeyValueRow("Security Type", wifi.securityType ?: "Unavailable")
        if (!wifi.wifiStandardLabel.isNullOrBlank()) {
            HorizontalDivider(color = DividerSubtle)
            MetricKeyValueRow("Wi-Fi Standard", wifi.wifiStandardLabel)
        }

        Spacer(modifier = Modifier.height(8.dp))
        Surface(
            onClick = onToggleDetailsExpanded,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("wifi_details_card"),
            shape = MaterialTheme.shapes.small,
            color = LightBgSecondary,
            border = BorderStroke(1.dp, BorderSubtle),
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "IP, Gateway & DNS Details",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary,
                        )
                        Text(
                            text = if (uiState.detailsExpanded) "Tap to collapse" else "Tap to view gateway, DNS & local IP",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                    }
                    IconButton(
                        onClick = onToggleDetailsExpanded,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("wifi_details_expand_button"),
                    ) {
                        Icon(
                            imageVector = if (uiState.detailsExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                            contentDescription = if (uiState.detailsExpanded) "Collapse My Link details" else "Expand My Link details",
                            tint = PrimaryBlue,
                        )
                    }
                }

                AnimatedVisibility(visible = uiState.detailsExpanded) {
                    Column(modifier = Modifier.padding(top = 4.dp)) {
                        HorizontalDivider(color = DividerSubtle)
                        MetricKeyValueRow("Gateway IP", conn.gatewayIp ?: "Unavailable")
                        HorizontalDivider(color = DividerSubtle)
                        MetricKeyValueRow(
                            "DNS Servers",
                            if (conn.dnsServers.isNotEmpty()) conn.dnsServers.joinToString(", ") else "Unavailable",
                        )
                        HorizontalDivider(color = DividerSubtle)
                        MetricKeyValueRow("Local IP", conn.localIp ?: "Unavailable")
                        HorizontalDivider(color = DividerSubtle)
                        MetricKeyValueRow("Interface", conn.interfaceName ?: "Unavailable")
                    }
                }
            }
        }
    }
}

@Composable
fun SignalStrengthMonitorCard(
    uiState: WifiAnalyzerUiState,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onClear: () -> Unit,
) {
    val monitor = uiState.signalMonitor
    val running = monitor.isMonitoring

    LightCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("wifi_signal_monitor_card"),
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
                Icon(Icons.Outlined.SignalCellularAlt, contentDescription = null, tint = PrimaryBlue)
                Column {
                    Text(
                        text = "Signal Strength Monitor",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                    )
                    Text(
                        text = monitor.statusNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            StatusPill(
                text = if (running) "ACTIVE" else "STOPPED",
                tone = if (running) PillTone.SUCCESS else PillTone.NEUTRAL,
                showDot = running,
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = monitor.currentRssiDbm?.let { "$it dBm" }
                    ?: uiState.wifiConnection.rssiDbm?.let { "$it dBm" }
                    ?: "Unavailable",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
            )
            val displayQuality = if (monitor.currentRssiDbm != null) {
                monitor.quality
            } else if (uiState.wifiConnection.isWifiActive) {
                WifiChannelAnalyzer.classifySignalQuality(uiState.wifiConnection.rssiDbm)
            } else {
                WifiSignalQuality.UNAVAILABLE
            }
            StatusPill(
                text = displayQuality.label,
                tone = when (displayQuality) {
                    WifiSignalQuality.EXCELLENT, WifiSignalQuality.GOOD -> PillTone.SUCCESS
                    WifiSignalQuality.FAIR -> PillTone.WARNING
                    WifiSignalQuality.WEAK -> PillTone.ERROR
                    WifiSignalQuality.UNAVAILABLE -> PillTone.NEUTRAL
                },
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
        WifiSignalHistoryGraph(samples = monitor.history)
        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = "Actual Android WifiInfo.rssi measurements • Excellent ≥ -55 dBm • Good -56 to -67 • Fair -68 to -78 • Weak < -78",
            style = MaterialTheme.typography.labelSmall,
            color = TextTertiary,
        )

        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = if (running) onStop else onStart,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("wifi_signal_monitor_toggle"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (running) StatusError else PrimaryBlue,
                    contentColor = LightCardBg,
                ),
            ) {
                Icon(
                    imageVector = if (running) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (running) "Stop Signal Monitor" else "Start Signal Monitor")
            }

            if (monitor.history.isNotEmpty()) {
                OutlinedButton(
                    onClick = onClear,
                    modifier = Modifier.height(48.dp),
                    border = BorderStroke(1.dp, BorderSubtle),
                ) {
                    Text("Clear", color = TextSecondary)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ThroughputMonitorCard(
    uiState: WifiAnalyzerUiState,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onClear: () -> Unit,
    onSelectInterval: (ThroughputInterval) -> Unit,
) {
    val throughput = uiState.throughputMonitor
    val running = throughput.isMonitoring

    LightCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("wifi_throughput_monitor_card"),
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
                Icon(Icons.Outlined.Speed, contentDescription = null, tint = PrimaryBlue)
                Column {
                    Text(
                        text = "Throughput Monitor",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                    )
                    Text(
                        text = throughput.statusNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            StatusPill(
                text = when {
                    !throughput.isSupported -> "UNAVAILABLE"
                    running -> "ACTIVE"
                    else -> "STOPPED"
                },
                tone = when {
                    !throughput.isSupported -> PillTone.ERROR
                    running -> PillTone.SUCCESS
                    else -> PillTone.NEUTRAL
                },
                showDot = running,
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ThroughputStatTile(
                label = "Download",
                value = if (throughput.isSupported) formatThroughputRate(throughput.downloadMbps) else "Unavailable",
                accentColor = PrimaryBlue,
                modifier = Modifier.weight(1f),
            )
            ThroughputStatTile(
                label = "Upload",
                value = if (throughput.isSupported) formatThroughputRate(throughput.uploadMbps) else "Unavailable",
                accentColor = SecondaryCyan,
                modifier = Modifier.weight(1f),
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
        WifiThroughputHistoryGraph(
            samples = throughput.history,
            isSupported = throughput.isSupported,
        )

        Spacer(modifier = Modifier.height(8.dp))
        MetricKeyValueRow(
            label = "Current Interface",
            value = throughput.activeInterfaceName ?: "Unavailable",
            subtitle = "Transport: ${throughput.transportLabel}",
        )
        HorizontalDivider(color = DividerSubtle)
        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Measurement Interval",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ThroughputInterval.entries.forEach { interval ->
                    val selected = throughput.interval == interval
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectInterval(interval) },
                        label = { Text(interval.label) },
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
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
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
                text = throughput.scopeDisclosure,
                style = MaterialTheme.typography.labelSmall,
                color = TextTertiary,
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = if (running) onStop else onStart,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("wifi_throughput_monitor_toggle"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (running) StatusError else PrimaryBlue,
                    contentColor = LightCardBg,
                ),
            ) {
                Icon(
                    imageVector = if (running) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (running) "Stop Throughput" else "Start Throughput")
            }

            if (throughput.history.isNotEmpty()) {
                OutlinedButton(
                    onClick = onClear,
                    modifier = Modifier.height(48.dp),
                    border = BorderStroke(1.dp, BorderSubtle),
                ) {
                    Text("Clear", color = TextSecondary)
                }
            }
        }
    }
}

@Composable
private fun ThroughputStatTile(
    label: String,
    value: String,
    accentColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = LightBgSecondary,
        border = BorderStroke(1.dp, BorderSubtle),
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = if (value == "Unavailable") TextSecondary else accentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun LatencyMonitorCard(
    uiState: WifiAnalyzerUiState,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onClear: () -> Unit,
) {
    val latency = uiState.latencyMonitor
    val running = latency.isMonitoring

    LightCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("wifi_latency_monitor_card"),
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
                Icon(Icons.Outlined.NetworkCheck, contentDescription = null, tint = PrimaryBlue)
                Column {
                    Text(
                        text = "Latency Monitor",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                    )
                    Text(
                        text = latency.statusNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            StatusPill(
                text = if (running) "ACTIVE" else "STOPPED",
                tone = if (running) PillTone.SUCCESS else PillTone.NEUTRAL,
                showDot = running,
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
        latency.targets.forEachIndexed { idx, target ->
            LatencyTargetRow(target = target)
            if (idx < latency.targets.lastIndex) {
                HorizontalDivider(color = DividerSubtle)
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        WifiLatencyHistoryGraph(
            targets = latency.targets,
            timestampsMs = latency.timestampsMs,
        )

        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Method: ICMP ping preferred when OS allows, with live TCP :443 / :80 connect RTT fallback.",
            style = MaterialTheme.typography.labelSmall,
            color = TextTertiary,
        )

        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = if (running) onStop else onStart,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("wifi_latency_monitor_toggle"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (running) StatusError else PrimaryBlue,
                    contentColor = LightCardBg,
                ),
            ) {
                Icon(
                    imageVector = if (running) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (running) "Stop Latency" else "Start Latency")
            }

            if (latency.timestampsMs.isNotEmpty()) {
                OutlinedButton(
                    onClick = onClear,
                    modifier = Modifier.height(48.dp),
                    border = BorderStroke(1.dp, BorderSubtle),
                ) {
                    Text("Clear", color = TextSecondary)
                }
            }
        }
    }
}

@Composable
private fun LatencyTargetRow(target: WifiLatencyTargetItem) {
    val pillTone = when (target.status) {
        LatencyTargetStatus.GOOD -> PillTone.SUCCESS
        LatencyTargetStatus.ELEVATED -> PillTone.WARNING
        LatencyTargetStatus.HIGH, LatencyTargetStatus.TIMEOUT -> PillTone.ERROR
        LatencyTargetStatus.UNAVAILABLE, LatencyTargetStatus.UNTESTED -> PillTone.NEUTRAL
    }
    val valueText = when {
        target.status == LatencyTargetStatus.UNAVAILABLE -> "Unavailable"
        target.status == LatencyTargetStatus.TIMEOUT -> "Timeout"
        target.latestRttMs != null -> "${"%.1f".format(Locale.ENGLISH, target.latestRttMs)} ms"
        else -> "Not tested"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = target.label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = TextPrimary,
            )
            Text(
                text = buildString {
                    append(target.hostOrIp ?: "Unavailable")
                    if (!target.methodLabel.isNullOrBlank()) {
                        append(" • ")
                        append(target.methodLabel)
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = valueText,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = when (target.status) {
                    LatencyTargetStatus.GOOD -> StatusSuccess
                    LatencyTargetStatus.ELEVATED -> StatusWarning
                    LatencyTargetStatus.HIGH, LatencyTargetStatus.TIMEOUT -> StatusError
                    else -> TextSecondary
                },
            )
            Spacer(modifier = Modifier.height(2.dp))
            StatusPill(text = target.status.label, tone = pillTone)
        }
    }
}

@Composable
fun WifiCallingShortcutCard(
    wifiCalling: WifiCallingSupportState,
    onOpenSettings: () -> Boolean,
) {
    var launchFailed by remember { mutableStateOf(false) }

    LightCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("wifi_calling_card"),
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
                Icon(Icons.Outlined.PhoneInTalk, contentDescription = null, tint = PrimaryBlue)
                Column {
                    Text(
                        text = "Wi-Fi Calling",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                    )
                    Text(
                        text = "System settings availability check",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            StatusPill(
                text = wifiCalling.statusLabel,
                tone = if (wifiCalling.isSupported) PillTone.INFO else PillTone.NEUTRAL,
            )
        }

        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = wifiCalling.detailNote,
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
        )

        if (launchFailed) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Unable to open Android Wi-Fi Calling settings on this device.",
                style = MaterialTheme.typography.labelSmall,
                color = StatusError,
            )
        }

        if (wifiCalling.isSupported) {
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedButton(
                onClick = {
                    launchFailed = !onOpenSettings()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("wifi_calling_settings_button"),
                border = BorderStroke(1.dp, PrimaryBlueBorder),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Settings,
                    contentDescription = null,
                    tint = PrimaryBlue,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Open Wi-Fi Calling Settings", color = PrimaryBlue)
            }
        }
    }
}

private fun formatThroughputRate(mbps: Double?): String {
    if (mbps == null || mbps < 0.0) return "Unavailable"
    val kbps = mbps * 1000.0
    return when {
        mbps >= 1.0 -> "${"%.2f".format(Locale.ENGLISH, mbps)} Mbps"
        else -> "${"%.1f".format(Locale.ENGLISH, kbps)} Kbps"
    }
}
