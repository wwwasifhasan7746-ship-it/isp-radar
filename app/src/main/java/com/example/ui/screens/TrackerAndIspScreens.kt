package com.example.ui.screens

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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Lan
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Router
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.model.InternetStatus
import com.example.ui.components.LightCard
import com.example.ui.components.LightTabHeader
import com.example.ui.components.LimitationNoticeCard
import com.example.ui.components.MetricKeyValueRow
import com.example.ui.components.PillTone
import com.example.ui.components.StatusPill
import com.example.ui.navigation.IspRadarRoutes
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.DividerSubtle
import com.example.ui.theme.LightBgMain
import com.example.ui.theme.LightCardBg
import com.example.ui.theme.PrimaryBlue
import com.example.ui.theme.StatusError
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.viewmodel.IspRadarUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class TrackerToolEntry(
    val route: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
)

@Composable
fun NetworkTrackerHubScreen(
    uiState: IspRadarUiState,
    onRunScan: () -> Unit,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tools = remember {
        listOf(
            TrackerToolEntry(IspRadarRoutes.NETWORK_ANALYZER, "Network Analyzer", "Connectivity, gateway, DNS & stability", Icons.Outlined.Lan),
            TrackerToolEntry(IspRadarRoutes.SPEED_TEST, "Speed Test", "HTTP download, upload, ping & jitter", Icons.Outlined.Speed),
            TrackerToolEntry(IspRadarRoutes.PING_TEST, "Ping Test", "Live ICMP/TCP RTT & packet loss", Icons.Outlined.NetworkCheck),
            TrackerToolEntry(IspRadarRoutes.DNS_LOOKUP, "DNS Lookup", "Real A, AAAA & CNAME resolution", Icons.Outlined.Dns),
            TrackerToolEntry(IspRadarRoutes.TRACEROUTE, "Traceroute", "TTL hop path probe", Icons.Outlined.Timeline),
            TrackerToolEntry(IspRadarRoutes.ROUTER_TOOLS, "Router Tools", "Gateway detection & local admin portal", Icons.Outlined.Router),
            TrackerToolEntry(IspRadarRoutes.DEVICE_INFO, "This Phone", "Model, OS, RAM & storage", Icons.Outlined.Smartphone),
        )
    }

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
                    title = "Network Tracker",
                    subtitle = "Diagnostic modules & live session activity",
                    badgeText = uiState.connectivity.internetStatus.label.uppercase(),
                    badgeTone = when (uiState.connectivity.internetStatus) {
                        InternetStatus.CONNECTED -> PillTone.SUCCESS
                        InternetStatus.UNVALIDATED -> PillTone.WARNING
                        InternetStatus.OFFLINE -> PillTone.ERROR
                    },
                )
            }

            item {
                OutlinedButton(
                    onClick = onRunScan,
                    enabled = !uiState.isScanningAll,
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("tracker_run_scan"),
                    border = BorderStroke(1.5.dp, PrimaryBlue),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = LightCardBg,
                        contentColor = PrimaryBlue,
                    ),
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (uiState.isScanningAll) "Scanning..." else "Run Network Scan")
                }
            }

            items(tools, key = { it.route }) { entry ->
                LightCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("tracker_nav_${entry.route}"),
                    onClick = { onNavigate(entry.route) },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = entry.icon,
                            contentDescription = null,
                            tint = PrimaryBlue,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = entry.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary,
                            )
                            Text(
                                text = entry.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = null,
                            tint = TextTertiary,
                        )
                    }
                }
            }

            item {
                Text(
                    text = "Session Event Log",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                )
            }

            if (uiState.trackerEvents.isEmpty()) {
                item {
                    LimitationNoticeCard(text = "No diagnostic events recorded yet.")
                }
            } else {
                item {
                    LightCard(modifier = Modifier.fillMaxWidth()) {
                        uiState.trackerEvents.forEachIndexed { idx, event ->
                            val timeText = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
                                .format(Date(event.timestampMs))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "[${event.category}] ${event.summary}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextPrimary,
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = timeText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextTertiary,
                                )
                            }
                            if (idx < uiState.trackerEvents.lastIndex) {
                                HorizontalDivider(color = DividerSubtle)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun IspFinderScreen(
    uiState: IspRadarUiState,
    onRefreshIsp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isp = uiState.ispInfo
    val conn = uiState.connectivity
    val timestampText = isp.detectedAtEpochMs?.let {
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(it))
    } ?: "Not queried yet"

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
                    title = "ISP Finder",
                    subtitle = "Public IP, carrier & ASN lookup (free endpoints)",
                    badgeText = when {
                        isp.isLoading -> "DETECTING"
                        isp.publicIp != null -> "DETECTED"
                        conn.internetStatus == InternetStatus.OFFLINE -> "OFFLINE"
                        else -> "UNAVAILABLE"
                    },
                    badgeTone = when {
                        isp.isLoading -> PillTone.INFO
                        isp.publicIp != null -> PillTone.SUCCESS
                        conn.internetStatus == InternetStatus.OFFLINE -> PillTone.ERROR
                        else -> PillTone.WARNING
                    },
                )
            }

            item {
                OutlinedButton(
                    onClick = onRefreshIsp,
                    enabled = !isp.isLoading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("isp_refresh_button"),
                    border = BorderStroke(1.5.dp, PrimaryBlue),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = LightCardBg,
                        contentColor = PrimaryBlue,
                    ),
                ) {
                    if (isp.isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = PrimaryBlue,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Querying ISP...")
                    } else {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Detect ISP & Public IP")
                    }
                }
            }

            if (!isp.errorMessage.isNullOrBlank()) {
                item {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = LightCardBg,
                        border = BorderStroke(1.dp, BorderSubtle),
                    ) {
                        Text(
                            text = isp.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusError,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
            }

            item {
                LightCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Public,
                            contentDescription = null,
                            tint = PrimaryBlue,
                        )
                        Text(
                            text = "ISP & Connection Details",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    MetricKeyValueRow("ISP Name", isp.ispName ?: "Unavailable")
                    HorizontalDivider(color = DividerSubtle)
                    MetricKeyValueRow("Public IP Address", isp.publicIp ?: "Unavailable")
                    HorizontalDivider(color = DividerSubtle)
                    MetricKeyValueRow("Connection Type", conn.transport.label)
                    HorizontalDivider(color = DividerSubtle)
                    MetricKeyValueRow("ASN", isp.asn ?: "Unavailable")
                    HorizontalDivider(color = DividerSubtle)
                    MetricKeyValueRow("Network Provider / Org", isp.organization ?: "Unavailable")
                    HorizontalDivider(color = DividerSubtle)
                    MetricKeyValueRow(
                        label = "Approx. Network Location",
                        value = isp.approximateLocation ?: "Unavailable",
                        subtitle = "IP-based estimate only (not GPS)",
                    )
                    HorizontalDivider(color = DividerSubtle)
                    MetricKeyValueRow("Detection Timestamp", timestampText)
                }
            }

            item {
                LimitationNoticeCard(
                    text = "ISP Finder uses free public lookup endpoints (ipwho.is / api.ipify.org) only when Internet is connected. No paid API keys are used, and no location permissions are requested for ISP lookup.",
                )
            }
        }
    }
}
