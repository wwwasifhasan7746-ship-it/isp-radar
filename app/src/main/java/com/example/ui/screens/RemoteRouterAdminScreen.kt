package com.example.ui.screens

import android.annotation.SuppressLint
import android.webkit.WebView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Router
import androidx.compose.material.icons.outlined.SettingsEthernet
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.domain.model.RemoteAuditLogEntry
import com.example.domain.model.RemoteSessionStatus
import com.example.ui.viewmodel.RemoteRouterUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun RemoteRouterAdminContent(
    uiState: RemoteRouterUiState,
    onAdminNameChanged: (String) -> Unit,
    onGenerateCode: () -> Unit,
    onOpenRouterPanel: () -> Unit,
    onTestRouterConnection: () -> Unit,
    onToggleManualIp: () -> Unit,
    onManualIpChanged: (String) -> Unit,
    onConnectManualIp: () -> Unit,
    onToggleManualWebView: (Boolean) -> Unit,
    onFetchRouterPage: (path: String, userVolatile: String, passVolatile: String) -> Unit,
    onApplyPppoe: (user: String, passVolatile: String, adminUserVolatile: String, adminPassVolatile: String) -> Unit,
    onApplyWifi: (ssid: String, passVolatile: String, adminUserVolatile: String, adminPassVolatile: String) -> Unit,
    onRebootRouter: (adminUserVolatile: String, adminPassVolatile: String) -> Unit,
    onDisconnect: () -> Unit,
) {
    var pathInput by remember(uiState.currentRouterPath) { mutableStateOf(uiState.currentRouterPath) }
    // Volatile in-memory only — NEVER persisted to Firestore, DataStore, or logs
    var routerAuthUser by remember { mutableStateOf("") }
    var routerAuthPass by remember { mutableStateOf("") }

    var showPppoeDialog by remember { mutableStateOf(false) }
    var showWifiDialog by remember { mutableStateOf(false) }
    var showRebootDialog by remember { mutableStateOf(false) }

    val session = uiState.activeSession
    val status = session?.statusEnum()

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Emulator Demo Mode Notice (when gateway is 10.0.2.2)
        if (uiState.isEmulatorDemoMode) {
            Surface(
                color = Color(0xFFFFFBEB),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, Color(0xFFFDE68A)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("remote_demo_mode_banner"),
            ) {
                Text(
                    text = uiState.emulatorDemoMessage ?: stringResource(R.string.remote_demo_mode_notice),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color(0xFF92400E),
                    modifier = Modifier.padding(14.dp),
                )
            }
        }

        // 1. Code Generator Card
        AdminLightCard {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Key,
                    contentDescription = null,
                    tint = RemotePrimaryBlue,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = "Admin Panel — Support Code",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = RemoteTextDark,
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Generate a one-time 6-digit code and read it to the customer. Expires in 10 minutes.",
                fontSize = 13.sp,
                color = RemoteTextMuted,
            )
            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = uiState.adminNameInput,
                onValueChange = onAdminNameChanged,
                label = { Text("Support Agent Name") },
                singleLine = true,
                colors = adminLightTextFieldColors(),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("remote_admin_name_input"),
            )
            Spacer(modifier = Modifier.height(12.dp))

            Button(
                onClick = onGenerateCode,
                enabled = !uiState.isBusy,
                contentPadding = PaddingValues(0.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("remote_generate_code_button"),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .background(RemoteBlueCyanGradient, RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.remote_action_generate_code),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                }
            }

            if (session != null) {
                Spacer(modifier = Modifier.height(14.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(RemoteLightBg, RoundedCornerShape(16.dp))
                        .padding(16.dp),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = "ONE-TIME SESSION CODE",
                            style = MaterialTheme.typography.labelSmall,
                            color = RemoteTextMuted,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = session.code.chunked(3).joinToString("  "),
                            fontSize = 32.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.ExtraBold,
                            color = RemotePrimaryBlue,
                            modifier = Modifier.testTag("remote_generated_code_text"),
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        val countdownLabel = when (status) {
                            RemoteSessionStatus.WAITING ->
                                "Expires in ${formatMinSec(uiState.codeRemainingSeconds)} • Waiting for customer"
                            RemoteSessionStatus.CONNECTED ->
                                "LIVE • Auto-disconnect in ${formatMinSec(uiState.sessionRemainingSeconds)}"
                            RemoteSessionStatus.EXPIRED ->
                                "Expired (10-minute timer elapsed)"
                            RemoteSessionStatus.DISCONNECTED, null ->
                                "Disconnected"
                        }
                        Text(
                            text = countdownLabel,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = when (status) {
                                RemoteSessionStatus.CONNECTED -> RemoteSuccessGreen
                                RemoteSessionStatus.WAITING -> RemotePrimaryBlue
                                else -> RemoteRedBanner
                            },
                            modifier = Modifier.testTag("remote_admin_session_timer"),
                        )
                    }
                }
            }
        }

        // 2. Admin Auto Card (NO manual IP typing needed)
        if (session != null) {
            val customerLabel = session.customerName?.ifBlank { "Customer" } ?: "Waiting for customer..."
            val gwDisplay = session.routerGatewayIp ?: "Detecting..."
            val brandDisplay = session.routerBrand?.ifBlank { "Generic" } ?: "Generic"
            val routerFoundStatus = session.routerFound ?: (uiState.routerConnectionTestResult == true)
            val routerCardLine = if (session.routerGatewayIp != null) {
                "Router: $brandDisplay - $gwDisplay - ${if (routerFoundStatus) "Found ✅" else "Not Found"}"
            } else {
                "Router: Auto-detecting via customer phone..."
            }
            val wifiCardLine = if (!session.wifiSsid.isNullOrBlank()) {
                "WiFi: ${session.wifiSsid} - Connected ✅"
            } else if (status == RemoteSessionStatus.CONNECTED) {
                "WiFi: Connected ✅"
            } else {
                "WiFi: Waiting for customer..."
            }

            AdminLightCard {
                // [Customer Name - Connected Green Dot]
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
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .background(
                                    color = if (status == RemoteSessionStatus.CONNECTED) RemoteSuccessGreen else Color(0xFFF59E0B),
                                    shape = CircleShape,
                                )
                        )
                        Text(
                            text = if (status == RemoteSessionStatus.CONNECTED) {
                                "$customerLabel - Connected"
                            } else {
                                customerLabel
                            },
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = RemoteTextDark,
                        )
                    }
                    if (!session.phoneModel.isNullOrBlank()) {
                        Text(
                            text = session.phoneModel,
                            style = MaterialTheme.typography.labelSmall,
                            color = RemoteTextMuted,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // [Router: TP-Link - 192.168.0.1 - Found ✅]
                Surface(
                    color = RemoteLightBg,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, RemoteBorderColor),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("remote_admin_auto_router_row"),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = routerCardLine,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = RemoteTextDark,
                        )
                        Text(
                            text = wifiCardLine,
                            fontSize = 13.sp,
                            color = RemoteTextMuted,
                        )
                    }
                }

                if (status == RemoteSessionStatus.CONNECTED) {
                    Spacer(modifier = Modifier.height(14.dp))

                    // Primary: [Open Router Panel]
                    Button(
                        onClick = onOpenRouterPanel,
                        enabled = !uiState.isBusy,
                        contentPadding = PaddingValues(0.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("remote_open_router_panel_button"),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .background(RemoteBlueCyanGradient, RoundedCornerShape(16.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Open Router Panel",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Secondary: [Test Router Connection]
                    OutlinedButton(
                        onClick = onTestRouterConnection,
                        enabled = !uiState.isBusy,
                        border = BorderStroke(1.dp, RemotePrimaryBlue),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = RemoteCardWhite,
                            contentColor = RemotePrimaryBlue,
                        ),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("remote_test_connection_button"),
                    ) {
                        Text(
                            text = "Test Router Connection",
                            fontWeight = FontWeight.SemiBold,
                        )
                    }

                    // Green "Router Found" / Red "Router Not Found" result badge
                    uiState.routerConnectionTestResult?.let { found ->
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    color = if (found) Color(0xFFF0FDF4) else Color(0xFFFEF2F2),
                                    shape = RoundedCornerShape(12.dp),
                                )
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .testTag("remote_test_connection_result"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = if (found) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline,
                                contentDescription = null,
                                tint = if (found) RemoteSuccessGreen else RemoteRedBanner,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = if (found) "Router Found" else "Router Not Found",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (found) RemoteSuccessGreen else RemoteRedBanner,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Small link: "IP not correct? Enter manually"
                    Text(
                        text = "IP not correct? Enter manually",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = RemotePrimaryBlue,
                        textDecoration = TextDecoration.Underline,
                        modifier = Modifier
                            .clickable(onClick = onToggleManualIp)
                            .padding(vertical = 4.dp)
                            .testTag("remote_manual_ip_toggle"),
                    )

                    if (uiState.showManualIpInput) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedTextField(
                                value = uiState.manualIpInput,
                                onValueChange = onManualIpChanged,
                                label = { Text("Router IP") },
                                singleLine = true,
                                colors = adminLightTextFieldColors(),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("remote_manual_ip_input"),
                            )
                            Button(
                                onClick = onConnectManualIp,
                                enabled = !uiState.isBusy,
                                colors = ButtonDefaults.buttonColors(containerColor = RemotePrimaryBlue),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .height(52.dp)
                                    .testTag("remote_manual_ip_connect_button"),
                            ) {
                                Text("Connect", color = Color.White, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onDisconnect,
                        border = BorderStroke(1.dp, RemoteRedBanner),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = RemoteCardWhite,
                            contentColor = RemoteRedBanner,
                        ),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("remote_admin_disconnect_button"),
                    ) {
                        Text(
                            text = "End Support Session",
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }

        // 3. Inside Router Panel (Quick Actions + Universal Router Portal + Manual WebView Fallback)
        if (session != null && status == RemoteSessionStatus.CONNECTED && (uiState.isRouterPanelOpen || uiState.tunnelPreview != null)) {
            val gw = session.routerGatewayIp ?: "192.168.0.1"

            // Quick Actions (White cards with Blue icons)
            AdminLightCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Router,
                        contentDescription = null,
                        tint = RemotePrimaryBlue,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = "Quick Actions",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = RemoteTextDark,
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickActionLightButton(
                        label = "Set PPPoE User/Pass",
                        icon = Icons.Outlined.SettingsEthernet,
                        onClick = { showPppoeDialog = true },
                        testTag = "remote_quick_pppoe_button",
                    )
                    QuickActionLightButton(
                        label = "Set WiFi Name & Password",
                        icon = Icons.Outlined.Wifi,
                        onClick = { showWifiDialog = true },
                        testTag = "remote_quick_wifi_button",
                    )
                    QuickActionLightButton(
                        label = "Reboot Router",
                        icon = Icons.Outlined.PowerSettingsNew,
                        onClick = { showRebootDialog = true },
                        testTag = "remote_quick_reboot_button",
                    )
                }
            }

            // Universal Router Admin Viewer + Manual WebView Fallback
            AdminLightCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Language,
                        contentDescription = null,
                        tint = RemotePrimaryBlue,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = "Router Portal ($gw)",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = RemoteTextDark,
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = pathInput,
                        onValueChange = { pathInput = it },
                        label = { Text("Router Path") },
                        singleLine = true,
                        colors = adminLightTextFieldColors(),
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = { onFetchRouterPage(pathInput, routerAuthUser, routerAuthPass) },
                        enabled = !uiState.isBusy,
                        colors = ButtonDefaults.buttonColors(containerColor = RemotePrimaryBlue),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .height(52.dp)
                            .testTag("remote_load_router_page_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "Load router admin page",
                            tint = Color.White,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Router credentials (memory only — never saved or logged):",
                    style = MaterialTheme.typography.labelSmall,
                    color = RemoteTextMuted,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = routerAuthUser,
                        onValueChange = { routerAuthUser = it },
                        label = { Text("Router User") },
                        singleLine = true,
                        colors = adminLightTextFieldColors(),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = routerAuthPass,
                        onValueChange = { routerAuthPass = it },
                        label = { Text("Router Pass") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        colors = adminLightTextFieldColors(),
                        modifier = Modifier.weight(1f),
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                val preview = uiState.tunnelPreview
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(RemoteLightBg, RoundedCornerShape(14.dp))
                        .padding(12.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = preview?.pageTitle ?: "Tap refresh to load http://$gw$pathInput through phone tunnel",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (preview?.success == true) RemoteSuccessGreen else RemotePrimaryBlue,
                        )
                        if (preview != null) {
                            Text(
                                text = "${preview.transportLabel} • HTTP ${preview.httpCode}",
                                style = MaterialTheme.typography.labelSmall,
                                color = RemoteTextMuted,
                            )
                            Text(
                                text = preview.bodyPreview,
                                style = MaterialTheme.typography.bodySmall,
                                color = RemoteTextDark,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                    }
                }

                if (preview != null && preview.rawHtml.isNotBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = { onToggleManualWebView(!uiState.showManualWebViewFallback) },
                        border = BorderStroke(1.dp, RemotePrimaryBlue),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = RemoteCardWhite,
                            contentColor = RemotePrimaryBlue,
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("remote_manual_webview_button"),
                    ) {
                        Text(
                            text = if (uiState.showManualWebViewFallback) "Hide Manual WebView" else "Open Manual WebView Fallback",
                            fontWeight = FontWeight.SemiBold,
                        )
                    }

                    if (uiState.showManualWebViewFallback) {
                        Spacer(modifier = Modifier.height(10.dp))
                        BridgedRouterHtmlWebView(
                            gatewayIp = gw,
                            rawHtml = preview.rawHtml,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(260.dp),
                        )
                    }
                }
            }
        }

        // 4. Redacted Audit Log
        if (uiState.auditLogs.isNotEmpty()) {
            AdminLightCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.History,
                        contentDescription = null,
                        tint = RemotePrimaryBlue,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = "Session Audit Log (Passwords Redacted)",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = RemoteTextDark,
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                uiState.auditLogs.forEachIndexed { idx, entry ->
                    if (idx > 0) {
                        HorizontalDivider(
                            color = RemoteBorderColor,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                    }
                    AuditLogItemRow(entry)
                }
            }
        }
    }

    if (showPppoeDialog) {
        PppoeConfigDialog(
            onDismiss = { showPppoeDialog = false },
            onSubmit = { pppoeUser, pppoePass ->
                showPppoeDialog = false
                onApplyPppoe(pppoeUser, pppoePass, routerAuthUser, routerAuthPass)
            },
        )
    }

    if (showWifiDialog) {
        WifiConfigDialog(
            onDismiss = { showWifiDialog = false },
            onSubmit = { ssid, passphrase ->
                showWifiDialog = false
                onApplyWifi(ssid, passphrase, routerAuthUser, routerAuthPass)
            },
        )
    }

    if (showRebootDialog) {
        AlertDialog(
            onDismissRequest = { showRebootDialog = false },
            containerColor = RemoteCardWhite,
            titleContentColor = RemoteTextDark,
            textContentColor = RemoteTextMuted,
            title = { Text("Reboot Customer Router?") },
            text = {
                Text("This sends a reboot command through the customer's phone tunnel. Wi-Fi will drop briefly while the router restarts.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showRebootDialog = false
                        onRebootRouter(routerAuthUser, routerAuthPass)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RemoteRedBanner),
                ) {
                    Text("Reboot Now", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRebootDialog = false }) {
                    Text("Cancel", color = RemoteTextMuted)
                }
            },
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun BridgedRouterHtmlWebView(
    gatewayIp: String,
    rawHtml: String,
    modifier: Modifier = Modifier,
) {
    AndroidView(
        factory = { ctx ->
            WebView(ctx).apply {
                settings.javaScriptEnabled = false
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                loadDataWithBaseURL("http://$gatewayIp/", rawHtml, "text/html", "UTF-8", null)
            }
        },
        update = { webView ->
            webView.loadDataWithBaseURL("http://$gatewayIp/", rawHtml, "text/html", "UTF-8", null)
        },
        modifier = modifier,
    )
}

@Composable
private fun AdminLightCard(
    content: @Composable () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = RemoteCardWhite),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        border = BorderStroke(1.dp, RemoteBorderColor),
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            content()
        }
    }
}

@Composable
private fun QuickActionLightButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    testTag: String,
) {
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, RemoteBorderColor),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = RemoteCardWhite,
            contentColor = RemoteTextDark,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .testTag(testTag),
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = RemotePrimaryBlue, modifier = Modifier.size(20.dp))
        Spacer(modifier = Modifier.width(10.dp))
        Text(text = label, fontWeight = FontWeight.SemiBold, color = RemoteTextDark)
    }
}

@Composable
private fun AuditLogItemRow(entry: RemoteAuditLogEntry) {
    val timeText = remember(entry.createdAt) {
        val ms = entry.createdAt?.toDate()?.time
        if (ms != null) SimpleDateFormat("HH:mm:ss", Locale.ENGLISH).format(Date(ms)) else "Just now"
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = entry.adminName,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = RemotePrimaryBlue,
            )
            Text(
                text = timeText,
                style = MaterialTheme.typography.labelSmall,
                color = RemoteTextMuted,
            )
        }
        Text(
            text = entry.whatChanged,
            style = MaterialTheme.typography.bodySmall,
            color = RemoteTextDark,
        )
    }
}

@Composable
private fun PppoeConfigDialog(
    onDismiss: () -> Unit,
    onSubmit: (username: String, passwordVolatile: String) -> Unit,
) {
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = RemoteCardWhite,
        titleContentColor = RemoteTextDark,
        textContentColor = RemoteTextMuted,
        title = { Text("Set PPPoE User/Pass") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Password stays only in active session memory and is never stored or logged.",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("PPPoE Username") },
                    singleLine = true,
                    colors = adminLightTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("PPPoE Password") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    colors = adminLightTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(username, password) },
                enabled = username.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = RemotePrimaryBlue),
            ) {
                Text("Apply PPPoE", color = Color.White, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = RemoteTextMuted)
            }
        },
    )
}

@Composable
private fun WifiConfigDialog(
    onDismiss: () -> Unit,
    onSubmit: (ssid: String, passphraseVolatile: String) -> Unit,
) {
    var ssid by remember { mutableStateOf("") }
    var passphrase by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = RemoteCardWhite,
        titleContentColor = RemoteTextDark,
        textContentColor = RemoteTextMuted,
        title = { Text("Set WiFi Name & Password") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Passphrase stays strictly in memory during update and is redacted from audit logs.",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    value = ssid,
                    onValueChange = { ssid = it },
                    label = { Text("Wi-Fi Name (SSID)") },
                    singleLine = true,
                    colors = adminLightTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    label = { Text("Wi-Fi Password (8+ chars)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    colors = adminLightTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(ssid, passphrase) },
                enabled = ssid.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = RemotePrimaryBlue),
            ) {
                Text("Apply Wi-Fi", color = Color.White, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = RemoteTextMuted)
            }
        },
    )
}

@Composable
internal fun adminLightTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = RemoteTextDark,
    unfocusedTextColor = RemoteTextDark,
    focusedBorderColor = RemotePrimaryBlue,
    unfocusedBorderColor = RemoteBorderColor,
    focusedLabelColor = RemotePrimaryBlue,
    unfocusedLabelColor = RemoteTextMuted,
    cursorColor = RemotePrimaryBlue,
)

internal fun formatMinSec(totalSec: Long): String {
    val clamped = totalSec.coerceAtLeast(0L)
    val mins = clamped / 60L
    val secs = clamped % 60L
    return "%02d:%02d".format(mins, secs)
}
