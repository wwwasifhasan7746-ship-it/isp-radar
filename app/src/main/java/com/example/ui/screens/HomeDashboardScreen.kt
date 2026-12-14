package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Monitor
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Router
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.InternetStatus
import com.example.domain.model.LivePingInterval
import com.example.domain.model.NetworkTransport
import com.example.domain.model.SavedNetworkReport
import com.example.domain.model.SpeedTestServer
import com.example.ui.components.IspRadarLightLogo
import com.example.ui.components.LightCard
import com.example.ui.components.MetricKeyValueRow
import com.example.ui.components.PillTone
import com.example.ui.components.StatusPill
import com.example.ui.navigation.IspRadarRoutes
import com.example.ui.theme.DividerSubtle
import com.example.ui.theme.LightBgMain
import com.example.ui.theme.LightCardBg
import com.example.ui.theme.PrimaryBlue
import com.example.ui.theme.PrimaryBlueBorder
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.viewmodel.IspRadarUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HomeDashboardScreen(
    uiState: IspRadarUiState,
    onRunNetworkScan: () -> Unit,
    onStartSpeedTest: () -> Unit,
    onStopSpeedTest: () -> Unit,
    onSelectSpeedServer: (SpeedTestServer) -> Unit,
    onStartLivePing: () -> Unit,
    onStopLivePing: () -> Unit,
    onSelectLivePingInterval: (LivePingInterval) -> Unit,
    onToggleLivePingEdit: () -> Unit,
    onAddCustomPingTarget: (String, String) -> String?,
    onRemovePingTarget: (String) -> Unit,
    onRestoreDefaultPingTargets: () -> Unit,
    onSubmitLocalIspReport: (String, String, String) -> Unit,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    var showSavedReportModal by remember { mutableStateOf(false) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(LightBgMain),
        contentAlignment = Alignment.TopCenter,
    ) {
        val horizontalPad = if (maxWidth < 360.dp) 12.dp else 16.dp
        val isCompactScreen = maxWidth < 360.dp

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 620.dp)
                .statusBarsPadding(),
            contentPadding = PaddingValues(
                start = horizontalPad,
                end = horizontalPad,
                top = 12.dp,
                bottom = 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // 1. Wi-Fi Connected / Connection Header
            item {
                DashboardHeaderBar(
                    uiState = uiState,
                    onOpenTracker = { onNavigate(IspRadarRoutes.TRACKER) },
                    onOpenSettings = { onNavigate(IspRadarRoutes.SETTINGS) },
                )
            }

            // 2. Network Overview: ISP, Access Point, This Phone
            item {
                NetworkOverviewThreeColumns(
                    uiState = uiState,
                    isCompactScreen = isCompactScreen,
                    onOpenIsp = { onNavigate(IspRadarRoutes.ISP) },
                    onOpenRouter = { onNavigate(IspRadarRoutes.ROUTER_TOOLS) },
                    onOpenPhone = { onNavigate(IspRadarRoutes.DEVICE_INFO) },
                )
            }

            // 3. Run Again Button
            item {
                OutlinedButton(
                    onClick = onRunNetworkScan,
                    enabled = !uiState.isScanningAll,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("run_network_scan_button"),
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.5.dp, PrimaryBlue),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = LightCardBg,
                        contentColor = PrimaryBlue,
                    ),
                ) {
                    if (uiState.isScanningAll) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = PrimaryBlue,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Scanning Network...",
                            style = MaterialTheme.typography.labelLarge,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.action_run_again),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }

            // 4. Saved Network Report
            item {
                SavedNetworkReportCard(
                    report = uiState.latestSavedReport,
                    onViewReport = { showSavedReportModal = true },
                )
            }

            // 4b. Remote Router Access (ONLY added card — opens NEW Remote Router Access module)
            item {
                RemoteRouterAccessDashboardCard(
                    onClick = { onNavigate(IspRadarRoutes.REMOTE_ROUTER_ACCESS) },
                )
            }

            // 5. Network Information Card (2x3 grid)
            item {
                NetworkInformationGridCard(
                    uiState = uiState,
                    isCompactScreen = isCompactScreen,
                )
            }

            // 6. Speed Test Card
            item {
                SpeedTestDashboardCard(
                    speedState = uiState.speedTestState,
                    servers = uiState.speedServers,
                    isOnline = uiState.connectivity.internetStatus != InternetStatus.OFFLINE,
                    onSelectServer = onSelectSpeedServer,
                    onStart = onStartSpeedTest,
                    onStop = onStopSpeedTest,
                )
            }

            // 7. ISP Information Card
            item {
                IspInformationDashboardCard(
                    uiState = uiState,
                    onSubmitLocalIspReport = onSubmitLocalIspReport,
                )
            }

            // 8. Live Ping Monitoring Card
            item {
                LivePingMonitoringCard(
                    uiState = uiState,
                    onStartLivePing = onStartLivePing,
                    onStopLivePing = onStopLivePing,
                    onSelectInterval = onSelectLivePingInterval,
                    onToggleEdit = onToggleLivePingEdit,
                    onAddCustomTarget = onAddCustomPingTarget,
                    onRemoveTarget = onRemovePingTarget,
                    onRestoreDefaults = onRestoreDefaultPingTargets,
                )
            }

            // 10. This Phone Hardware Monitoring Card
            item {
                ThisPhoneHardwareCard(
                    uiState = uiState,
                    onOpenDeviceInfo = { onNavigate(IspRadarRoutes.DEVICE_INFO) },
                )
            }
        }
    }

    val report = uiState.latestSavedReport
    if (showSavedReportModal && report != null) {
        SavedNetworkReportDialog(
            report = report,
            onDismiss = { showSavedReportModal = false },
        )
    }
}

/**
 * Section 1: Wi-Fi Connected / Live Status Header
 */
@Composable
private fun DashboardHeaderBar(
    uiState: IspRadarUiState,
    onOpenTracker: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val conn = uiState.connectivity
    val (statusLabel, pillTone) = when (conn.internetStatus) {
        InternetStatus.CONNECTED -> when (conn.transport) {
            NetworkTransport.WIFI -> stringResource(R.string.status_wifi_connected) to PillTone.SUCCESS
            NetworkTransport.MOBILE_DATA -> stringResource(R.string.status_mobile_connected) to PillTone.SUCCESS
            NetworkTransport.ETHERNET -> "Ethernet Connected" to PillTone.SUCCESS
            NetworkTransport.VPN -> "VPN Connected" to PillTone.SUCCESS
            NetworkTransport.OTHER -> "Internet Connected" to PillTone.SUCCESS
            NetworkTransport.NONE -> stringResource(R.string.status_network_disconnected) to PillTone.ERROR
        }
        InternetStatus.UNVALIDATED -> stringResource(R.string.status_no_internet) to PillTone.WARNING
        InternetStatus.OFFLINE -> stringResource(R.string.status_network_disconnected) to PillTone.ERROR
    }

    LightCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("dashboard_header_card"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IspRadarLightLogo(size = 42.dp)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.app_tagline),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(
                onClick = onOpenTracker,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("header_notifications_button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Notifications,
                    contentDescription = stringResource(R.string.cd_notifications),
                    tint = TextPrimary,
                    modifier = Modifier.size(22.dp),
                )
            }
            IconButton(
                onClick = onOpenSettings,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("header_settings_button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Settings,
                    contentDescription = stringResource(R.string.cd_settings),
                    tint = TextPrimary,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(color = DividerSubtle)
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = statusLabel,
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(8.dp))
            StatusPill(
                text = when (conn.internetStatus) {
                    InternetStatus.CONNECTED -> "ONLINE"
                    InternetStatus.UNVALIDATED -> "NO INTERNET"
                    InternetStatus.OFFLINE -> "OFFLINE"
                },
                tone = pillTone,
                showDot = true,
            )
        }
    }
}

/**
 * Section 2: Network Overview (3 horizontal columns: ISP, Access Point, This Phone)
 */
@Composable
private fun NetworkOverviewThreeColumns(
    uiState: IspRadarUiState,
    isCompactScreen: Boolean,
    onOpenIsp: () -> Unit,
    onOpenRouter: () -> Unit,
    onOpenPhone: () -> Unit,
) {
    val isp = uiState.ispInfo
    val conn = uiState.connectivity
    val wifi = uiState.wifiConnection
    val dev = uiState.deviceInfo

    val ispTitle = isp.ispName ?: if (isp.isLoading) "Detecting..." else "Unavailable"
    val ispSub = isp.publicIp ?: if (conn.internetStatus == InternetStatus.OFFLINE) "Offline" else "Unavailable"
    val ispFooter = isp.responseLatencyMs?.let { "$it ms • Details" } ?: "ISP Details"

    val apPrimary = conn.gatewayIp ?: "Unavailable"
    val apSub = when {
        conn.gatewayIp != null && uiState.gatewayLatency.latencyMs != null ->
            "Online • ${"%.0f".format(uiState.gatewayLatency.latencyMs)} ms"
        conn.gatewayIp != null -> "Router online"
        else -> "No gateway"
    }
    val apFooter = "Devices: Unavailable"

    val phonePrimary = dev.deviceModel.ifBlank { "Android Device" }
    val phoneSub = when {
        !wifi.isWifiActive -> conn.transport.label
        wifi.rssiDbm != null -> "${wifi.rssiDbm} dBm"
        !wifi.hasLocationPermission -> "Permission Req."
        else -> "Unavailable"
    }
    val phoneFooter = wifi.ssid ?: "This Phone"

    if (isCompactScreen) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OverviewColumnCard(
                title = "ISP",
                primaryValue = ispTitle,
                secondaryValue = ispSub,
                footerText = ispFooter,
                icon = Icons.Outlined.Public,
                onClick = onOpenIsp,
                testTag = "overview_isp_card",
                modifier = Modifier
                    .width(136.dp)
                    .fillMaxHeight(),
            )
            OverviewColumnCard(
                title = "Access Point",
                primaryValue = apPrimary,
                secondaryValue = apSub,
                footerText = apFooter,
                icon = Icons.Outlined.Router,
                onClick = onOpenRouter,
                testTag = "overview_gateway_card",
                modifier = Modifier
                    .width(136.dp)
                    .fillMaxHeight(),
            )
            OverviewColumnCard(
                title = "This Phone",
                primaryValue = phonePrimary,
                secondaryValue = phoneSub,
                footerText = phoneFooter,
                icon = Icons.Outlined.Smartphone,
                onClick = onOpenPhone,
                testTag = "overview_phone_card",
                modifier = Modifier
                    .width(136.dp)
                    .fillMaxHeight(),
            )
        }
    } else {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OverviewColumnCard(
                title = "ISP",
                primaryValue = ispTitle,
                secondaryValue = ispSub,
                footerText = ispFooter,
                icon = Icons.Outlined.Public,
                onClick = onOpenIsp,
                testTag = "overview_isp_card",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
            OverviewColumnCard(
                title = "Access Point",
                primaryValue = apPrimary,
                secondaryValue = apSub,
                footerText = apFooter,
                icon = Icons.Outlined.Router,
                onClick = onOpenRouter,
                testTag = "overview_gateway_card",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
            OverviewColumnCard(
                title = "This Phone",
                primaryValue = phonePrimary,
                secondaryValue = phoneSub,
                footerText = phoneFooter,
                icon = Icons.Outlined.Smartphone,
                onClick = onOpenPhone,
                testTag = "overview_phone_card",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun OverviewColumnCard(
    title: String,
    primaryValue: String,
    secondaryValue: String,
    footerText: String,
    icon: ImageVector,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    LightCard(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .testTag(testTag),
        onClick = onClick,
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
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = primaryValue,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = secondaryValue,
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = footerText,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = PrimaryBlue,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Section 4: Saved Network Report
 */
@Composable
private fun SavedNetworkReportCard(
    report: SavedNetworkReport?,
    onViewReport: () -> Unit,
) {
    val formattedTime = remember(report?.savedAtEpochMs) {
        report?.savedAtEpochMs?.let { ts ->
            SimpleDateFormat("MMM dd, yyyy • HH:mm:ss", Locale.ENGLISH).format(Date(ts))
        }
    }

    LightCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("saved_network_report_card"),
        borderColor = if (report != null) PrimaryBlueBorder else DividerSubtle,
        onClick = if (report != null) onViewReport else null,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Description,
                    contentDescription = null,
                    tint = if (report != null) PrimaryBlue else TextTertiary,
                    modifier = Modifier.size(20.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (report != null) {
                            stringResource(R.string.action_view_saved_report)
                        } else {
                            "Saved Network Report"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = formattedTime ?: stringResource(R.string.empty_saved_reports),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (report != null) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = "Open saved network report",
                    tint = PrimaryBlue,
                )
            }
        }
    }
}

@Composable
private fun SavedNetworkReportDialog(
    report: SavedNetworkReport,
    onDismiss: () -> Unit,
) {
    val timestamp = remember(report.savedAtEpochMs) {
        SimpleDateFormat("MMM dd, yyyy • HH:mm:ss", Locale.ENGLISH).format(Date(report.savedAtEpochMs))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LightCardBg,
        title = {
            Column {
                Text(
                    text = "Saved Network Report",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                )
                Text(
                    text = timestamp,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
        },
        text = {
            Column {
                MetricKeyValueRow("Connection", report.connectionSummary)
                HorizontalDivider(color = DividerSubtle)
                MetricKeyValueRow("ISP", report.ispName ?: "Unavailable")
                HorizontalDivider(color = DividerSubtle)
                MetricKeyValueRow("Public IP", report.publicIp ?: "Unavailable")
                HorizontalDivider(color = DividerSubtle)
                MetricKeyValueRow("Gateway IP", report.gatewayIp ?: "Unavailable")
                HorizontalDivider(color = DividerSubtle)
                MetricKeyValueRow(
                    "Gateway Latency",
                    report.gatewayLatencyMs?.let { "${"%.1f".format(it)} ms" } ?: "Unavailable",
                )
                HorizontalDivider(color = DividerSubtle)
                MetricKeyValueRow(
                    "DNS",
                    report.dnsServer?.let { "$it (${report.dnsStatus})" } ?: "Unavailable",
                )
                HorizontalDivider(color = DividerSubtle)
                MetricKeyValueRow(
                    "Wi-Fi Signal",
                    report.wifiRssiDbm?.let { "$it dBm" } ?: "Unavailable",
                )
                HorizontalDivider(color = DividerSubtle)
                MetricKeyValueRow(
                    "Link Speed",
                    report.wifiLinkSpeedMbps?.let { "$it Mbps" } ?: "Unavailable",
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = PrimaryBlue)
            }
        },
    )
}

@Composable
private fun RemoteRouterAccessDashboardCard(
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .testTag("remote_router_dashboard_card"),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFFFFFFF)),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.Monitor,
                contentDescription = stringResource(R.string.remote_router_access_title),
                tint = Color(0xFF2563EB),
                modifier = Modifier.size(24.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.remote_router_access_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF1E293B),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.remote_router_access_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF64748B),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = Color(0xFF2563EB),
            )
        }
    }
}

