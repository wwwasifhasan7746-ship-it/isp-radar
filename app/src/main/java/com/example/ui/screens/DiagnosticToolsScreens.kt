package com.example.ui.screens

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.domain.model.InternetStatus
import com.example.ui.components.LightCard
import com.example.ui.components.LightSubScreenTopBar
import com.example.ui.components.LimitationNoticeCard
import com.example.ui.components.MetricKeyValueRow
import com.example.ui.components.PillTone
import com.example.ui.components.StatusPill
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.DividerSubtle
import com.example.ui.theme.LightBgMain
import com.example.ui.theme.LightBgSecondary
import com.example.ui.theme.LightCardBg
import com.example.ui.theme.PrimaryBlue
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.IspRadarUiState
import com.example.ui.viewmodel.IspRadarViewModel

@Composable
fun NetworkAnalyzerScreen(
    uiState: IspRadarUiState,
    onRunScan: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val conn = uiState.connectivity
    val gw = uiState.gatewayLatency
    val isp = uiState.ispInfo
    val health = uiState.networkHealth

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(LightBgMain),
    ) {
        LightSubScreenTopBar(
            title = "Network Analyzer",
            subtitle = "Live OS link & routing inspection",
            badgeText = conn.internetStatus.label.uppercase(),
            badgeTone = when (conn.internetStatus) {
                InternetStatus.CONNECTED -> PillTone.SUCCESS
                InternetStatus.UNVALIDATED -> PillTone.WARNING
                InternetStatus.OFFLINE -> PillTone.ERROR
            },
            onBack = onBack,
        )
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 620.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    OutlinedButton(
                        onClick = onRunScan,
                        enabled = !uiState.isScanningAll,
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("analyzer_scan_button"),
                        border = BorderStroke(1.5.dp, PrimaryBlue),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = LightCardBg,
                            contentColor = PrimaryBlue,
                        ),
                    ) {
                        Text(if (uiState.isScanningAll) "Scanning..." else "Run Network Scan")
                    }
                }

                item {
                    LightCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "Measured Network Diagnostics",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        MetricKeyValueRow("Internet Connectivity", conn.internetStatus.label)
                        HorizontalDivider(color = DividerSubtle)
                        MetricKeyValueRow("Transport Status", conn.transport.label)
                        HorizontalDivider(color = DividerSubtle)
                        MetricKeyValueRow("Local Interface IP", conn.localIp ?: "Unavailable")
                        HorizontalDivider(color = DividerSubtle)
                        MetricKeyValueRow("Gateway IP", conn.gatewayIp ?: "Unavailable")
                        HorizontalDivider(color = DividerSubtle)
                        MetricKeyValueRow(
                            label = "DNS Servers",
                            value = if (conn.dnsServers.isNotEmpty()) conn.dnsServers.joinToString(", ") else "Unavailable",
                        )
                        HorizontalDivider(color = DividerSubtle)
                        MetricKeyValueRow(
                            label = "Gateway Latency",
                            value = gw.latencyMs?.let { "${"%.1f".format(it)} ms (${gw.method})" } ?: gw.statusLabel,
                        )
                        HorizontalDivider(color = DividerSubtle)
                        MetricKeyValueRow("Public IP", isp.publicIp ?: "Unavailable")
                        HorizontalDivider(color = DividerSubtle)
                        MetricKeyValueRow("Connection Stability", health.title)
                    }
                }

                item {
                    LimitationNoticeCard(text = health.detail)
                }
            }
        }
    }
}

@Composable
fun SpeedTestScreen(
    uiState: IspRadarUiState,
    viewModel: IspRadarViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(LightBgMain),
    ) {
        LightSubScreenTopBar(
            title = "Speed Test",
            subtitle = "Real HTTP throughput & latency",
            badgeText = uiState.speedTestState.phase.label.uppercase(),
            onBack = onBack,
        )
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 620.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    SpeedTestDashboardCard(
                        speedState = uiState.speedTestState,
                        servers = uiState.speedServers,
                        isOnline = uiState.connectivity.internetStatus != InternetStatus.OFFLINE,
                        onSelectServer = viewModel::selectSpeedServer,
                        onStart = viewModel::startSpeedTest,
                        onStop = viewModel::stopSpeedTest,
                    )
                }
                item {
                    LimitationNoticeCard(
                        text = "Speed tests measure genuine HTTPS download/upload byte timing against free public edge endpoints. If a network blocks the endpoint or is offline, the test reports Unavailable instead of fabricating values.",
                    )
                }
            }
        }
    }
}

@Composable
fun PingTestScreen(
    uiState: IspRadarUiState,
    viewModel: IspRadarViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var hostInput by rememberSaveable { mutableStateOf("1.1.1.1") }
    val ping = uiState.pingState

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(LightBgMain),
    ) {
        LightSubScreenTopBar(
            title = "Ping Test",
            subtitle = "Actual ICMP / TCP RTT measurement",
            badgeText = ping.methodLabel ?: if (ping.isRunning) "RUNNING" else "READY",
            badgeTone = if (ping.isRunning) PillTone.INFO else PillTone.NEUTRAL,
            onBack = onBack,
        )
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 620.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    LightCard(modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = hostInput,
                            onValueChange = { hostInput = it },
                            label = { Text("Hostname or IP Address") },
                            placeholder = { Text("e.g., 1.1.1.1 or example.org") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("ping_host_input"),
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = {
                                if (ping.isRunning) viewModel.stopPing() else viewModel.startPing(hostInput)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("ping_start_stop_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (ping.isRunning) StatusError else PrimaryBlue,
                                contentColor = LightCardBg,
                            ),
                        ) {
                            Text(if (ping.isRunning) "Stop Ping" else "Start Ping (6 probes)")
                        }
                        if (!ping.errorMessage.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = ping.errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = StatusError,
                            )
                        }
                    }
                }

                item {
                    LightCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "Summary Statistics",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        MetricKeyValueRow("Minimum Latency", ping.minLatencyMs?.let { "${"%.1f".format(it)} ms" } ?: "—")
                        HorizontalDivider(color = DividerSubtle)
                        MetricKeyValueRow("Average Latency", ping.avgLatencyMs?.let { "${"%.1f".format(it)} ms" } ?: "—")
                        HorizontalDivider(color = DividerSubtle)
                        MetricKeyValueRow("Maximum Latency", ping.maxLatencyMs?.let { "${"%.1f".format(it)} ms" } ?: "—")
                        HorizontalDivider(color = DividerSubtle)
                        MetricKeyValueRow("Packet Loss", "${ping.packetLossPercent}% (${ping.receivedCount}/${ping.sentCount})")
                    }
                }

                items(ping.samples, key = { it.sequence }) { sample ->
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = LightCardBg,
                        border = BorderStroke(1.dp, BorderSubtle),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Seq #${sample.sequence} • ${sample.method}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary,
                                )
                                Text(
                                    text = sample.detail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                )
                            }
                            StatusPill(
                                text = sample.rttMs?.let { "${"%.1f".format(it)} ms" } ?: "TIMEOUT",
                                tone = if (sample.reached) PillTone.SUCCESS else PillTone.ERROR,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DnsLookupScreen(
    uiState: IspRadarUiState,
    viewModel: IspRadarViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var domainInput by rememberSaveable { mutableStateOf("example.org") }
    val dns = uiState.dnsState

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(LightBgMain),
    ) {
        LightSubScreenTopBar(
            title = "DNS Lookup",
            subtitle = "Live A, AAAA & CNAME resolution",
            badgeText = dns.statusLabel,
            badgeTone = when {
                dns.isLoading -> PillTone.INFO
                dns.records.isNotEmpty() -> PillTone.SUCCESS
                dns.errorMessage != null -> PillTone.ERROR
                else -> PillTone.NEUTRAL
            },
            onBack = onBack,
        )
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 620.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    LightCard(modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = domainInput,
                            onValueChange = { domainInput = it },
                            label = { Text("Domain Name") },
                            placeholder = { Text("e.g., example.org") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("dns_domain_input"),
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = { viewModel.runDnsLookup(domainInput) },
                            enabled = !dns.isLoading,
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("dns_lookup_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = PrimaryBlue,
                                contentColor = LightCardBg,
                            ),
                        ) {
                            Text(if (dns.isLoading) "Resolving..." else "Resolve DNS Records")
                        }
                        if (!dns.errorMessage.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = dns.errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = StatusError,
                            )
                        }
                    }
                }

                item {
                    LightCard(modifier = Modifier.fillMaxWidth()) {
                        MetricKeyValueRow("Lookup Status", dns.statusLabel)
                        HorizontalDivider(color = DividerSubtle)
                        MetricKeyValueRow(
                            label = "Response Time",
                            value = dns.responseTimeMs?.let { "$it ms" } ?: "—",
                        )
                    }
                }

                items(dns.records, key = { "${it.type}_${it.value}" }) { rec ->
                    LightCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            StatusPill(text = rec.type, tone = PillTone.INFO)
                            rec.ttlSeconds?.let {
                                Text(
                                    text = "TTL ${it}s",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary,
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = rec.value,
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun TracerouteScreen(
    uiState: IspRadarUiState,
    viewModel: IspRadarViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var hostInput by rememberSaveable { mutableStateOf("1.1.1.1") }
    val trace = uiState.tracerouteState

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(LightBgMain),
    ) {
        LightSubScreenTopBar(
            title = "Traceroute",
            subtitle = "TTL hop discovery probe",
            badgeText = if (trace.isRunning) "TRACING" else "${trace.hops.size} HOPS",
            badgeTone = if (trace.isRunning) PillTone.INFO else PillTone.NEUTRAL,
            onBack = onBack,
        )
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 620.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    LightCard(modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = hostInput,
                            onValueChange = { hostInput = it },
                            label = { Text("Destination Host or IP") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("traceroute_host_input"),
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = {
                                if (trace.isRunning) viewModel.stopTraceroute() else viewModel.startTraceroute(hostInput)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("traceroute_start_stop_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (trace.isRunning) StatusError else PrimaryBlue,
                                contentColor = LightCardBg,
                            ),
                        ) {
                            Text(if (trace.isRunning) "Stop Traceroute" else "Start Traceroute")
                        }
                        if (!trace.errorMessage.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = trace.errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = StatusError,
                            )
                        }
                    }
                }

                item {
                    LimitationNoticeCard(
                        text = trace.limitationNote
                            ?: "Android non-root environments may restrict ICMP Time-Exceeded replies on some hops, resulting in * timeouts. Hops are never simulated.",
                    )
                }

                items(trace.hops, key = { it.ttl }) { hop ->
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = LightCardBg,
                        border = BorderStroke(1.dp, BorderSubtle),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Hop #${hop.ttl} • ${hop.address ?: "* * *"}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary,
                                )
                                hop.note?.let {
                                    Text(
                                        text = it,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary,
                                    )
                                }
                            }
                            StatusPill(
                                text = hop.rttMs?.let { "${"%.1f".format(it)} ms" } ?: "TIMEOUT",
                                tone = if (hop.timedOut) PillTone.WARNING else PillTone.SUCCESS,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun RouterToolsScreen(
    uiState: IspRadarUiState,
    onProbeGateway: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val conn = uiState.connectivity
    val gw = uiState.gatewayLatency
    val gatewayIp = conn.gatewayIp

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(LightBgMain),
    ) {
        LightSubScreenTopBar(
            title = "Router Tools",
            subtitle = "Gateway detection & local admin portal",
            badgeText = if (gatewayIp != null) "GATEWAY FOUND" else "UNAVAILABLE",
            badgeTone = if (gatewayIp != null) PillTone.SUCCESS else PillTone.NEUTRAL,
            onBack = onBack,
        )
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 620.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    LightCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "Gateway & Local Network Info",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        MetricKeyValueRow(
                            label = "Detected Gateway IP",
                            value = gatewayIp ?: "Unavailable",
                            subtitle = "Read via ConnectivityManager LinkProperties",
                        )
                        HorizontalDivider(color = DividerSubtle)
                        MetricKeyValueRow("Local IP Address", conn.localIp ?: "Unavailable")
                        HorizontalDivider(color = DividerSubtle)
                        MetricKeyValueRow("Active Interface", conn.interfaceName ?: "Unavailable")
                        HorizontalDivider(color = DividerSubtle)
                        MetricKeyValueRow(
                            label = "Router Reachability",
                            value = gw.latencyMs?.let { "${"%.1f".format(it)} ms (${gw.method})" } ?: gw.statusLabel,
                            valueColor = if (gw.latencyMs != null) StatusSuccess else TextSecondary,
                        )
                    }
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = onProbeGateway,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("router_probe_button"),
                            border = BorderStroke(1.dp, PrimaryBlue),
                        ) {
                            Text("Test Gateway", color = PrimaryBlue)
                        }
                        Button(
                            onClick = {
                                if (!gatewayIp.isNullOrBlank()) {
                                    try {
                                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("http://$gatewayIp"))
                                        context.startActivity(intent)
                                    } catch (_: Exception) {
                                        // No browser installed to open local HTTP portal
                                    }
                                }
                            },
                            enabled = !gatewayIp.isNullOrBlank(),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("router_login_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = PrimaryBlue,
                                contentColor = LightCardBg,
                            ),
                        ) {
                            Text("Router Login")
                        }
                    }
                }

                item {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = LightBgSecondary,
                        border = BorderStroke(1.dp, BorderSubtle),
                    ) {
                        Text(
                            text = "Scope & Compatibility: ISP Radar detects the real gateway IP from Android network routes without guessing 192.168.1.1. Router Login opens your local gateway admin page in the browser if reachable. Remote router management is not implemented in Phase 1, and not all routers expose an HTTP portal.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
            }
        }
    }
}
