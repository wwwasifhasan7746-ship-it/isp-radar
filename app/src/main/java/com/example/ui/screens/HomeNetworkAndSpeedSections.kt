package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.text.format.Formatter
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.NetworkPing
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Router
import androidx.compose.material.icons.outlined.SignalCellularAlt
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.model.DnsVerificationStatus
import com.example.domain.model.InternetStatus
import com.example.domain.model.SpeedTestPhase
import com.example.domain.model.SpeedTestServer
import com.example.domain.model.SpeedTestState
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
import com.example.ui.theme.SecondaryCyanSoft
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.IspRadarUiState
import kotlin.math.min

/**
 * Section 5: Network Information Card (2-row x 3-column grid)
 */
@Composable
fun NetworkInformationGridCard(
    uiState: IspRadarUiState,
    isCompactScreen: Boolean,
) {
    val context = LocalContext.current
    val wifi = uiState.wifiConnection
    val conn = uiState.connectivity
    val gw = uiState.gatewayLatency
    val dev = uiState.deviceInfo

    val signalVal = when {
        !wifi.isWifiActive -> "Unavailable"
        wifi.rssiDbm != null -> "${wifi.rssiDbm}"
        !wifi.hasLocationPermission -> "Permission Req."
        else -> "Unavailable"
    }
    val signalUnit = if (wifi.isWifiActive && wifi.rssiDbm != null) "dBm" else ""
    val signalStatus = when {
        !wifi.isWifiActive -> "Not on Wi-Fi"
        wifi.rssiDbm != null && wifi.rssiDbm >= -60 -> "Strong"
        wifi.rssiDbm != null && wifi.rssiDbm >= -75 -> "Fair"
        wifi.rssiDbm != null -> "Weak"
        !wifi.hasLocationPermission -> "Grant in Wi-Fi"
        else -> "No reading"
    }

    val linkSpeedVal = if (wifi.isWifiActive && wifi.linkSpeedMbps != null) "${wifi.linkSpeedMbps}" else "Unavailable"
    val linkSpeedUnit = if (wifi.isWifiActive && wifi.linkSpeedMbps != null) "Mbps" else ""
    val linkSpeedStatus = if (wifi.isWifiActive) "Link PHY" else "Not on Wi-Fi"

    val freqVal = if (wifi.isWifiActive && wifi.frequencyMhz != null) "${wifi.frequencyMhz}" else "Unavailable"
    val freqUnit = if (wifi.isWifiActive && wifi.frequencyMhz != null) "MHz" else ""
    val freqStatus = wifi.channel?.let { "Ch $it" } ?: if (wifi.isWifiActive) "Channel N/A" else "Not on Wi-Fi"

    val gwVal = conn.gatewayIp ?: "Unavailable"
    val gwStatus = when {
        conn.gatewayIp == null -> "No gateway"
        gw.latencyMs != null -> "${"%.1f".format(gw.latencyMs)} ms (${gw.method ?: "RTT"})"
        else -> gw.statusLabel
    }

    val dnsVal = conn.dnsServers.firstOrNull() ?: "Unavailable"
    val dnsStatus = when {
        conn.dnsServers.isEmpty() -> "No DNS"
        conn.dnsVerificationStatus == DnsVerificationStatus.VERIFIED -> "Verified"
        conn.dnsVerificationStatus == DnsVerificationStatus.FAILED -> "Failed"
        else -> "${conn.dnsServers.size} server(s)"
    }

    val ramUsedPct = if (dev.totalRamBytes != null && dev.totalRamBytes > 0L && dev.availableRamBytes != null) {
        (((dev.totalRamBytes - dev.availableRamBytes) * 100.0) / dev.totalRamBytes).toInt().coerceIn(0, 100)
    } else null
    val phoneMetricVal = ramUsedPct?.let { "$it%" } ?: "Unavailable"
    val phoneMetricStatus = dev.availableRamBytes?.let {
        "Free ${Formatter.formatShortFileSize(context, it)}"
    } ?: "RAM N/A"

    val (badgeText, badgeTone) = when {
        uiState.isScanningAll -> "SCANNING" to PillTone.INFO
        conn.internetStatus == InternetStatus.OFFLINE -> "OFFLINE" to PillTone.ERROR
        conn.internetStatus == InternetStatus.CONNECTED -> "ACTIVE LINK" to PillTone.SUCCESS
        else -> "NO INTERNET" to PillTone.WARNING
    }

    val cellGap = if (isCompactScreen) 6.dp else 8.dp

    LightCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("network_information_card"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Network Information",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                )
                Text(
                    text = "Live radio, gateway, DNS & phone telemetry",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            StatusPill(
                text = badgeText,
                tone = badgeTone,
                showDot = true,
            )
        }
        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(cellGap),
        ) {
            NetworkMetricCell(
                icon = Icons.Outlined.SignalCellularAlt,
                label = "Signal",
                value = signalVal,
                unit = signalUnit,
                status = signalStatus,
                compact = isCompactScreen,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
            NetworkMetricCell(
                icon = Icons.Outlined.Speed,
                label = "Link Speed",
                value = linkSpeedVal,
                unit = linkSpeedUnit,
                status = linkSpeedStatus,
                compact = isCompactScreen,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
            NetworkMetricCell(
                icon = Icons.Outlined.Wifi,
                label = "Frequency",
                value = freqVal,
                unit = freqUnit,
                status = freqStatus,
                compact = isCompactScreen,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
        }

        Spacer(modifier = Modifier.height(cellGap))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(cellGap),
        ) {
            NetworkMetricCell(
                icon = Icons.Outlined.NetworkPing,
                label = "Gateway",
                value = gwVal,
                unit = "",
                status = gwStatus,
                compact = isCompactScreen,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
            NetworkMetricCell(
                icon = Icons.Outlined.Dns,
                label = "DNS",
                value = dnsVal,
                unit = "",
                status = dnsStatus,
                compact = isCompactScreen,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
            NetworkMetricCell(
                icon = Icons.Outlined.Memory,
                label = "This Phone",
                value = phoneMetricVal,
                unit = "",
                status = phoneMetricStatus,
                compact = isCompactScreen,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun NetworkMetricCell(
    icon: ImageVector,
    label: String,
    value: String,
    unit: String,
    status: String,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    val isMissingValue = value == "Unavailable" || value == "Permission Req."
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = LightBgSecondary,
        border = BorderStroke(1.dp, BorderSubtle),
    ) {
        Column(
            modifier = Modifier.padding(
                horizontal = if (compact) 7.dp else 10.dp,
                vertical = 10.dp,
            ),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = PrimaryBlue,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Column {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = value,
                        style = if (isMissingValue) {
                            MaterialTheme.typography.bodySmall.copy(
                                fontWeight = FontWeight.SemiBold,
                            )
                        } else {
                            MaterialTheme.typography.titleSmall.copy(
                                fontSize = if (compact) 13.sp else 14.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        },
                        color = if (isMissingValue) TextSecondary else TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (unit.isNotEmpty()) {
                        Text(
                            text = unit,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            maxLines = 1,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = status,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Section 6: Speed Test Card (also reused by SpeedTestScreen)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SpeedTestDashboardCard(
    speedState: SpeedTestState,
    servers: List<SpeedTestServer>,
    isOnline: Boolean,
    onSelectServer: (SpeedTestServer) -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
) {
    val context = LocalContext.current
    val isRunning = speedState.phase in setOf(
        SpeedTestPhase.LATENCY,
        SpeedTestPhase.DOWNLOAD,
        SpeedTestPhase.UPLOAD,
    )

    val displayedMbps = when (speedState.phase) {
        SpeedTestPhase.UPLOAD -> speedState.uploadMbps ?: speedState.downloadMbps
        else -> speedState.downloadMbps
    }

    val activePhaseBadge = when (speedState.phase) {
        SpeedTestPhase.IDLE -> "READY" to PillTone.NEUTRAL
        SpeedTestPhase.LATENCY -> "PINGING" to PillTone.INFO
        SpeedTestPhase.DOWNLOAD -> "DOWNLOADING" to PillTone.INFO
        SpeedTestPhase.UPLOAD -> "UPLOADING" to PillTone.INFO
        SpeedTestPhase.COMPLETED -> "COMPLETED" to PillTone.SUCCESS
        SpeedTestPhase.UNAVAILABLE -> "UNAVAILABLE" to PillTone.ERROR
    }

    val dataUsedText = if (speedState.bytesTransferred > 0L) {
        Formatter.formatShortFileSize(context, speedState.bytesTransferred)
    } else {
        "0 B"
    }

    LightCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("speed_test_dashboard_card"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Speed Test",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                )
                Text(
                    text = speedState.selectedServer.label,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            StatusPill(
                text = activePhaseBadge.first,
                tone = activePhaseBadge.second,
                showDot = isRunning || speedState.phase == SpeedTestPhase.COMPLETED,
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            servers.forEach { srv ->
                val selected = speedState.selectedServer.id == srv.id
                FilterChip(
                    selected = selected,
                    onClick = { onSelectServer(srv) },
                    enabled = !isRunning,
                    label = {
                        Text(
                            text = srv.label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    },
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

        Spacer(modifier = Modifier.height(10.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(126.dp),
            contentAlignment = Alignment.BottomCenter,
        ) {
            val gaugeRatio = displayedMbps?.let { min(1f, (it / 200.0).toFloat()).coerceAtLeast(0.04f) } ?: 0f
            Canvas(
                modifier = Modifier
                    .width(210.dp)
                    .height(122.dp),
            ) {
                val stroke = 14.dp.toPx()
                val diameter = size.width - stroke
                val topLeft = Offset(stroke / 2f, stroke / 2f + 4.dp.toPx())
                val arcSize = Size(diameter, diameter)
                drawArc(
                    color = BorderSubtle,
                    startAngle = 170f,
                    sweepAngle = 200f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
                if (gaugeRatio > 0f) {
                    drawArc(
                        brush = Brush.horizontalGradient(listOf(PrimaryBlue, SecondaryCyan)),
                        startAngle = 170f,
                        sweepAngle = 200f * gaugeRatio,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = stroke, cap = StrokeCap.Round),
                    )
                }
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(bottom = 12.dp),
            ) {
                Text(
                    text = displayedMbps?.let { "%.1f".format(it) } ?: "—",
                    style = MaterialTheme.typography.displaySmall,
                    color = TextPrimary,
                )
                Text(
                    text = when {
                        speedState.phase == SpeedTestPhase.UPLOAD -> "Mbps Upload"
                        displayedMbps != null -> "Mbps Download"
                        !isOnline -> "Unavailable Offline"
                        else -> "Mbps • Ready"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary,
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SpeedPrimaryTile(
                label = "Download",
                value = speedState.downloadMbps?.let { "${"%.1f".format(it)} Mbps" } ?: "—",
                icon = Icons.Outlined.ArrowDownward,
                accentColor = PrimaryBlue,
                accentBg = PrimaryBlueSoft,
                modifier = Modifier.weight(1f),
            )
            SpeedPrimaryTile(
                label = "Upload",
                value = speedState.uploadMbps?.let { "${"%.1f".format(it)} Mbps" } ?: "—",
                icon = Icons.Outlined.ArrowUpward,
                accentColor = SecondaryCyan,
                accentBg = SecondaryCyanSoft,
                modifier = Modifier.weight(1f),
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SpeedSecondaryChip(
                label = "Ping",
                value = speedState.pingMs?.let { "${"%.0f".format(it)} ms" } ?: "—",
                modifier = Modifier.weight(1f),
            )
            SpeedSecondaryChip(
                label = "Jitter",
                value = speedState.jitterMs?.let { "${"%.1f".format(it)} ms" } ?: "—",
                modifier = Modifier.weight(1f),
            )
            SpeedSecondaryChip(
                label = "Data",
                value = dataUsedText,
                modifier = Modifier.weight(1f),
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = if (!isOnline) "Speed test unavailable while device is offline." else speedState.statusMessage,
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
        )

        Spacer(modifier = Modifier.height(12.dp))

        Button(
            onClick = if (isRunning) onStop else onStart,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("start_speed_test_button"),
            shape = MaterialTheme.shapes.medium,
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isRunning) StatusError else PrimaryBlue,
                contentColor = LightCardBg,
            ),
        ) {
            Icon(
                imageVector = if (isRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (isRunning) "Stop Speed Test" else stringResource(R.string.action_start_speed_test),
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

@Composable
private fun SpeedPrimaryTile(
    label: String,
    value: String,
    icon: ImageVector,
    accentColor: Color,
    accentBg: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = LightBgSecondary,
        border = BorderStroke(1.dp, BorderSubtle),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .background(accentBg, RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(16.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    maxLines = 1,
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SpeedSecondaryChip(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = LightCardBg,
        border = BorderStroke(1.dp, BorderSubtle),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.Start,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                maxLines = 1,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall.copy(fontSize = 13.sp),
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Section 7: ISP Information Card (+ Report ISP local modal & Router Login browser launch)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IspInformationDashboardCard(
    uiState: IspRadarUiState,
    onSubmitLocalIspReport: (String, String, String) -> Unit,
) {
    val context = LocalContext.current
    val isp = uiState.ispInfo
    val conn = uiState.connectivity

    var showReportDialog by remember { mutableStateOf(false) }
    var routerFeedback by remember { mutableStateOf<String?>(null) }

    val (badgeText, badgeTone) = when {
        isp.isLoading -> "DETECTING" to PillTone.INFO
        isp.isVerified -> "ASN VERIFIED" to PillTone.SUCCESS
        conn.internetStatus == InternetStatus.OFFLINE -> "OFFLINE" to PillTone.ERROR
        isp.publicIp != null -> "UNVERIFIED" to PillTone.NEUTRAL
        else -> "UNAVAILABLE" to PillTone.NEUTRAL
    }

    LightCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("isp_information_card"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Public,
                    contentDescription = null,
                    tint = PrimaryBlue,
                    modifier = Modifier.size(20.dp),
                )
                Column {
                    Text(
                        text = "ISP Information",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                    )
                    Text(
                        text = "Public IP & autonomous system metadata",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            StatusPill(text = badgeText, tone = badgeTone)
        }

        Spacer(modifier = Modifier.height(10.dp))
        MetricKeyValueRow("ISP Name", isp.ispName ?: "Unavailable")
        HorizontalDivider(color = DividerSubtle)
        MetricKeyValueRow("Public IP", isp.publicIp ?: "Unavailable")
        HorizontalDivider(color = DividerSubtle)
        MetricKeyValueRow(
            "ASN / Organization",
            listOfNotNull(isp.asn, isp.organization).joinToString(" • ").ifBlank { "Unavailable" },
        )
        HorizontalDivider(color = DividerSubtle)
        MetricKeyValueRow("Approximate Location", isp.approximateLocation ?: "Unavailable")

        if (uiState.localIspReports.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Local ISP notes saved on device: ${uiState.localIspReports.size}",
                style = MaterialTheme.typography.labelSmall,
                color = PrimaryBlue,
            )
        }

        if (!routerFeedback.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = routerFeedback!!,
                style = MaterialTheme.typography.bodySmall,
                color = StatusError,
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = { showReportDialog = true },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("report_isp_button"),
                border = BorderStroke(1.dp, BorderSubtle),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Flag,
                    contentDescription = null,
                    tint = PrimaryBlue,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.action_report_isp), color = TextPrimary)
            }

            OutlinedButton(
                onClick = {
                    val gw = conn.gatewayIp
                    if (gw.isNullOrBlank()) {
                        routerFeedback = "No gateway IP detected on this connection."
                    } else {
                        routerFeedback = null
                        try {
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("http://$gw")).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(intent)
                        } catch (_: Exception) {
                            routerFeedback = "No browser found to open http://$gw"
                        }
                    }
                },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("router_login_button"),
                border = BorderStroke(1.dp, PrimaryBlueBorder),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Router,
                    contentDescription = null,
                    tint = PrimaryBlue,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.action_router_login), color = PrimaryBlue)
            }
        }
    }

    if (showReportDialog) {
        LocalIspReportDialog(
            defaultIspName = isp.ispName ?: "",
            onDismiss = { showReportDialog = false },
            onSave = { name, category, note ->
                onSubmitLocalIspReport(name, category, note)
                showReportDialog = false
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LocalIspReportDialog(
    defaultIspName: String,
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit,
) {
    var ispName by remember { mutableStateOf(defaultIspName) }
    var selectedCategory by remember { mutableStateOf("Slow Speed") }
    var description by remember { mutableStateOf("") }
    var validationError by remember { mutableStateOf<String?>(null) }

    val categories = listOf("Slow Speed", "High Latency", "Packet Loss", "Service Outage")

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LightCardBg,
        title = {
            Text(
                text = "Report ISP Issue",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = LightBgSecondary,
                    border = BorderStroke(1.dp, BorderSubtle),
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = null,
                            tint = PrimaryBlue,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "No remote ISP reporting backend is connected yet. Reports are saved locally on this device for your personal log.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                    }
                }

                OutlinedTextField(
                    value = ispName,
                    onValueChange = { ispName = it },
                    label = { Text("ISP Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    categories.forEach { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat, style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                }

                OutlinedTextField(
                    value = description,
                    onValueChange = {
                        description = it
                        validationError = null
                    },
                    label = { Text("Describe issue or symptom") },
                    minLines = 2,
                    maxLines = 4,
                    isError = validationError != null,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (validationError != null) {
                    Text(
                        text = validationError!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = StatusError,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (description.isBlank()) {
                        validationError = "Please enter a brief issue note before saving."
                    } else {
                        onSave(ispName, selectedCategory, description)
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = PrimaryBlue,
                    contentColor = LightCardBg,
                ),
            ) {
                Text("Save Local Note")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = TextSecondary)
            }
        },
    )
}
