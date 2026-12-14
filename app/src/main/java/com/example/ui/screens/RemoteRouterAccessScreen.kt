package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.BluetoothDisabled
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Monitor
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.domain.model.RemotePanelMode
import com.example.domain.model.RemoteSessionStatus
import com.example.ui.viewmodel.RemoteRouterUiState
import com.example.ui.viewmodel.RemoteRouterViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth

internal val RemoteLightBg = Color(0xFFF8FAFC)
internal val RemoteCardWhite = Color(0xFFFFFFFF)
internal val RemoteBorderColor = Color(0xFFE2E8F0)
internal val RemotePrimaryBlue = Color(0xFF2563EB)
internal val RemoteSecondaryCyan = Color(0xFF06B6D4)
internal val RemoteTextDark = Color(0xFF1E293B)
internal val RemoteTextMuted = Color(0xFF64748B)
internal val RemoteSuccessGreen = Color(0xFF16A34A)
internal val RemoteRedBanner = Color(0xFFDC2626)
internal val RemoteBlueCyanGradient = Brush.horizontalGradient(
    colors = listOf(RemotePrimaryBlue, RemoteSecondaryCyan)
)

@Composable
fun RemoteRouterAccessScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var currentUser by remember {
        mutableStateOf(
            try {
                Firebase.auth.currentUser
            } catch (_: Exception) {
                null
            }
        )
    }
    var authError by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        try {
            Firebase.auth.addAuthStateListener(listener)
        } catch (_: Exception) {
        }
        onDispose {
            try {
                Firebase.auth.removeAuthStateListener(listener)
            } catch (_: Exception) {
            }
        }
    }

    LaunchedEffect(Unit) {
        attemptAutoSignIn(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = { currentUser = Firebase.auth.currentUser },
            onUnauthenticated = { },
            scope = scope,
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(RemoteLightBg)
            .statusBarsPadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        if (currentUser == null) {
            RemoteRouterAuthGateContent(
                authError = authError,
                onBack = onBack,
                onAuthSuccess = {
                    authError = null
                    currentUser = Firebase.auth.currentUser
                },
                onAuthError = { msg -> authError = msg },
            )
        } else {
            val uid = currentUser!!.uid
            val displayName = currentUser?.displayName
            androidx.compose.runtime.key(uid) {
                val vm: RemoteRouterViewModel = viewModel(
                    key = uid,
                    factory = RemoteRouterViewModel.provideFactory(context),
                )
                LaunchedEffect(displayName) {
                    vm.setDefaultIdentity(displayName)
                }
                val uiState by vm.uiState.collectAsStateWithLifecycle()

                RemoteRouterAuthenticatedContent(
                    uiState = uiState,
                    userEmail = currentUser?.email ?: "Signed in",
                    onBack = onBack,
                    onSignOut = {
                        vm.disconnectSession("Signed out of Remote Router Access")
                        signOutRemoteAccess(credentialManager, scope) {
                            currentUser = null
                        }
                    },
                    onSelectMode = vm::selectPanelMode,
                    onDismissBluetoothNotice = vm::dismissBluetoothNotice,
                    onOtpDigitChanged = vm::onOtpDigitChanged,
                    onContinueCustomer = vm::connectAsCustomer,
                    onRetryCustomer = vm::retryCustomerConnection,
                    onCancelCustomer = {
                        vm.clearOtp()
                        onBack()
                    },
                    onDisconnect = { vm.disconnectSession("Disconnected in 1 tap") },
                    onAdminNameChanged = vm::onAdminNameChanged,
                    onGenerateCode = vm::generateSixDigitCode,
                    onOpenRouterPanel = vm::openRouterPanel,
                    onTestRouterConnection = vm::testRouterConnection,
                    onToggleManualIp = { vm.toggleManualIpEntry() },
                    onManualIpChanged = vm::onManualIpChanged,
                    onConnectManualIp = vm::connectManualRouterIp,
                    onToggleManualWebView = vm::setManualWebViewVisible,
                    onFetchRouterPage = vm::fetchRouterAdminPage,
                    onApplyPppoe = vm::applyPppoeSettings,
                    onApplyWifi = vm::applyWifiSettings,
                    onRebootRouter = vm::triggerRouterReboot,
                )
            }
        }
    }
}

@Composable
private fun RemoteRouterAuthGateContent(
    authError: String?,
    onBack: () -> Unit,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 560.dp)
            .padding(20.dp),
    ) {
        RemoteTopHeaderRow(
            title = stringResource(R.string.remote_router_access_title),
            onBack = onBack,
            onSignOut = null,
        )
        Spacer(modifier = Modifier.height(24.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = RemoteCardWhite),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            border = BorderStroke(1.dp, RemoteBorderColor),
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .background(Color(0xFFEFF6FF), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Monitor,
                        contentDescription = null,
                        tint = RemotePrimaryBlue,
                        modifier = Modifier.size(26.dp),
                    )
                }
                Text(
                    text = "Sign in to Continue",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = RemoteTextDark,
                )
                Text(
                    text = "Sign in with Google to exchange your 6-digit support code safely with your ISP support engineer.",
                    fontSize = 13.sp,
                    color = RemoteTextMuted,
                )
                if (!authError.isNullOrBlank()) {
                    Text(
                        text = authError,
                        style = MaterialTheme.typography.bodySmall,
                        color = RemoteRedBanner,
                    )
                }
                RemoteGoogleSignInButton(
                    onAuthSuccess = onAuthSuccess,
                    onAuthError = onAuthError,
                )
                OutlinedButton(
                    onClick = onBack,
                    border = BorderStroke(1.dp, RemotePrimaryBlue),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = RemoteCardWhite,
                        contentColor = RemotePrimaryBlue,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp),
                ) {
                    Text("Cancel", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
internal fun RemoteRouterAuthenticatedContent(
    uiState: RemoteRouterUiState,
    userEmail: String,
    onBack: () -> Unit,
    onSignOut: () -> Unit,
    onSelectMode: (RemotePanelMode) -> Unit,
    onDismissBluetoothNotice: () -> Unit,
    onOtpDigitChanged: (Int, String) -> Unit,
    onContinueCustomer: () -> Unit,
    onRetryCustomer: () -> Unit,
    onCancelCustomer: () -> Unit,
    onDisconnect: () -> Unit,
    onAdminNameChanged: (String) -> Unit,
    onGenerateCode: () -> Unit,
    onOpenRouterPanel: () -> Unit,
    onTestRouterConnection: () -> Unit,
    onToggleManualIp: () -> Unit,
    onManualIpChanged: (String) -> Unit,
    onConnectManualIp: () -> Unit,
    onToggleManualWebView: (Boolean) -> Unit,
    onFetchRouterPage: (String, String, String) -> Unit,
    onApplyPppoe: (String, String, String, String) -> Unit,
    onApplyWifi: (String, String, String, String) -> Unit,
    onRebootRouter: (String, String) -> Unit,
) {
    val isConnected = uiState.activeSession?.statusEnum() == RemoteSessionStatus.CONNECTED

    Column(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 580.dp),
    ) {
        // Always-visible 1-tap Red Disconnect Banner during active session
        if (isConnected) {
            Surface(
                color = RemoteRedBanner,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onDisconnect)
                    .testTag("remote_disconnect_banner"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.remote_banner_connected),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = onDisconnect,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White,
                            contentColor = RemoteRedBanner,
                        ),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("remote_disconnect_button"),
                    ) {
                        Text(
                            text = stringResource(R.string.remote_action_disconnect),
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            RemoteTopHeaderRow(
                title = stringResource(R.string.remote_router_access_title),
                onBack = onBack,
                onSignOut = onSignOut,
            )

            Text(
                text = "Signed in as $userEmail",
                fontSize = 12.sp,
                color = RemoteTextMuted,
            )

            // Non-blocking Bluetooth OFF notice ("Not now") — works completely without Bluetooth
            if (uiState.isBluetoothOffNoticeVisible) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = RemoteCardWhite),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                    border = BorderStroke(1.dp, RemoteBorderColor),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.BluetoothDisabled,
                            contentDescription = null,
                            tint = RemotePrimaryBlue,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = stringResource(R.string.remote_bluetooth_notice),
                            style = MaterialTheme.typography.bodySmall,
                            color = RemoteTextDark,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = onDismissBluetoothNotice,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("remote_bluetooth_not_now_button"),
                        ) {
                            Text(
                                text = stringResource(R.string.remote_bluetooth_not_now),
                                color = RemotePrimaryBlue,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }

            // Screen 1 (Customer) vs Screen 2 (Support / Admin) Switcher
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(RemoteCardWhite, RoundedCornerShape(16.dp))
                    .border(1.dp, RemoteBorderColor, RoundedCornerShape(16.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ModeSwitchTab(
                    label = "Customer Login",
                    selected = uiState.panelMode == RemotePanelMode.CUSTOMER,
                    onClick = { onSelectMode(RemotePanelMode.CUSTOMER) },
                    testTag = "remote_mode_customer_tab",
                    modifier = Modifier.weight(1f),
                )
                ModeSwitchTab(
                    label = "Admin Panel",
                    selected = uiState.panelMode == RemotePanelMode.ADMIN,
                    onClick = { onSelectMode(RemotePanelMode.ADMIN) },
                    testTag = "remote_mode_admin_tab",
                    modifier = Modifier.weight(1f),
                )
            }

            // Live status or error banner (on Customer side, never show raw IPs/technical errors)
            val safeError = if (uiState.panelMode == RemotePanelMode.CUSTOMER) {
                uiState.errorMessage?.takeIf {
                    !it.contains("10.0.2.2") &&
                        !it.contains("ENETUNREACH", ignoreCase = true) &&
                        !Regex("""\d{1,3}(\.\d{1,3}){3}""").containsMatchIn(it)
                }
            } else {
                uiState.errorMessage
            }

            if (!safeError.isNullOrBlank()) {
                Surface(
                    color = Color(0xFFFEF2F2),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, Color(0xFFFECACA)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = safeError,
                        style = MaterialTheme.typography.bodySmall,
                        color = RemoteRedBanner,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            } else if (!uiState.statusMessage.isNullOrBlank() && uiState.panelMode == RemotePanelMode.ADMIN) {
                Surface(
                    color = Color(0xFFF0FDF4),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, Color(0xFFBBF7D0)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = uiState.statusMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = RemoteSuccessGreen,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            if (uiState.panelMode == RemotePanelMode.CUSTOMER) {
                CustomerRemoteLoginContent(
                    uiState = uiState,
                    isConnected = isConnected,
                    onOtpDigitChanged = onOtpDigitChanged,
                    onContinue = onContinueCustomer,
                    onRetry = onRetryCustomer,
                    onCancel = onCancelCustomer,
                    onDisconnect = onDisconnect,
                )
            } else {
                RemoteRouterAdminContent(
                    uiState = uiState,
                    onAdminNameChanged = onAdminNameChanged,
                    onGenerateCode = onGenerateCode,
                    onOpenRouterPanel = onOpenRouterPanel,
                    onTestRouterConnection = onTestRouterConnection,
                    onToggleManualIp = onToggleManualIp,
                    onManualIpChanged = onManualIpChanged,
                    onConnectManualIp = onConnectManualIp,
                    onToggleManualWebView = onToggleManualWebView,
                    onFetchRouterPage = onFetchRouterPage,
                    onApplyPppoe = onApplyPppoe,
                    onApplyWifi = onApplyWifi,
                    onRebootRouter = onRebootRouter,
                    onDisconnect = onDisconnect,
                )
            }
        }
    }
}

@Composable
private fun CustomerRemoteLoginContent(
    uiState: RemoteRouterUiState,
    isConnected: Boolean,
    onOtpDigitChanged: (Int, String) -> Unit,
    onContinue: () -> Unit,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
    onDisconnect: () -> Unit,
) {
    val focusRequesters = remember { List(6) { FocusRequester() } }
    val wifiChipText = when {
        uiState.isWifiConnected && !uiState.wifiSsid.isNullOrBlank() ->
            "Connected to WiFi: ${uiState.wifiSsid} ✅"
        uiState.isWifiConnected ->
            "Connected to WiFi ✅"
        else ->
            "WiFi Disconnected"
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = RemoteCardWhite),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        border = BorderStroke(1.dp, RemoteBorderColor),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = stringResource(R.string.remote_customer_title),
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = RemoteTextDark,
            )
            Text(
                text = stringResource(R.string.remote_customer_subtitle),
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = RemoteTextMuted,
            )

            // 6 Numeric OTP Boxes with auto-advance & backspace
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                uiState.otpDigits.forEachIndexed { index, digit ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(56.dp)
                            .background(RemoteLightBg, RoundedCornerShape(14.dp))
                            .border(
                                width = if (digit.isNotEmpty()) 1.5.dp else 1.dp,
                                color = if (digit.isNotEmpty()) RemotePrimaryBlue else RemoteBorderColor,
                                shape = RoundedCornerShape(14.dp),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicTextField(
                            value = digit,
                            onValueChange = { newVal ->
                                onOtpDigitChanged(index, newVal)
                                val numericCount = newVal.count { it.isDigit() }
                                if (numericCount >= 1) {
                                    val nextIdx = (index + numericCount).coerceAtMost(5)
                                    if (nextIdx > index) {
                                        focusRequesters[nextIdx].requestFocus()
                                    }
                                }
                            },
                            enabled = !isConnected && !uiState.isBusy,
                            singleLine = true,
                            cursorBrush = SolidColor(RemotePrimaryBlue),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            textStyle = TextStyle(
                                color = RemoteTextDark,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                textAlign = TextAlign.Center,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focusRequesters[index])
                                .onPreviewKeyEvent { keyEvent ->
                                    if (keyEvent.type == KeyEventType.KeyDown &&
                                        keyEvent.key == Key.Backspace &&
                                        digit.isEmpty() &&
                                        index > 0
                                    ) {
                                        onOtpDigitChanged(index - 1, "")
                                        focusRequesters[index - 1].requestFocus()
                                        true
                                    } else {
                                        false
                                    }
                                }
                                .testTag("remote_otp_box_$index"),
                        )
                    }
                }
            }

            // Simple Wi-Fi connection badge ONLY (no IP, Gateway, Brand, or technical fields)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        color = if (uiState.isWifiConnected) Color(0xFFF0FDF4) else Color(0xFFFEF2F2),
                        shape = RoundedCornerShape(14.dp),
                    )
                    .border(
                        width = 1.dp,
                        color = if (uiState.isWifiConnected) Color(0xFFBBF7D0) else Color(0xFFFECACA),
                        shape = RoundedCornerShape(14.dp),
                    )
                    .padding(horizontal = 14.dp, vertical = 12.dp)
                    .testTag("remote_wifi_status_chip"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = if (uiState.isWifiConnected) Icons.Outlined.Wifi else Icons.Outlined.WifiOff,
                    contentDescription = null,
                    tint = if (uiState.isWifiConnected) RemoteSuccessGreen else RemoteRedBanner,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = wifiChipText,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = RemoteTextDark,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // Simple Wi-Fi check error + Retry button (never exposes raw socket/IP errors)
            if (uiState.customerWifiCheckError) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("remote_customer_wifi_error_card"),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFFEF2F2)),
                    border = BorderStroke(1.dp, Color(0xFFFECACA)),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.remote_customer_wifi_check),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = RemoteRedBanner,
                        )
                        OutlinedButton(
                            onClick = onRetry,
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, RemotePrimaryBlue),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = RemoteCardWhite,
                                contentColor = RemotePrimaryBlue,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("remote_customer_retry_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.remote_action_retry),
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }

            // Hotline security notice
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFFF1F5F9), RoundedCornerShape(14.dp))
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = null,
                    tint = RemotePrimaryBlue,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(R.string.remote_customer_info),
                    style = MaterialTheme.typography.bodySmall,
                    color = RemoteTextMuted,
                )
            }

            if (isConnected) {
                Text(
                    text = "Support session active • Auto-disconnects in ${formatMinSec(uiState.sessionRemainingSeconds)}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = RemoteSuccessGreen,
                    modifier = Modifier.testTag("remote_active_countdown_label"),
                )
                Button(
                    onClick = onDisconnect,
                    colors = ButtonDefaults.buttonColors(containerColor = RemoteRedBanner),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("remote_customer_disconnect_button"),
                ) {
                    Icon(imageVector = Icons.Outlined.Close, contentDescription = null, tint = Color.White)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Disconnect Support Session", color = Color.White, fontWeight = FontWeight.Bold)
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = onCancel,
                        border = BorderStroke(1.dp, RemotePrimaryBlue),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = RemoteCardWhite,
                            contentColor = RemotePrimaryBlue,
                        ),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(54.dp)
                            .testTag("remote_cancel_button"),
                    ) {
                        Text(
                            text = stringResource(R.string.remote_action_cancel),
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Button(
                        onClick = onContinue,
                        enabled = !uiState.isBusy,
                        contentPadding = PaddingValues(0.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                        modifier = Modifier
                            .weight(1.4f)
                            .height(54.dp)
                            .testTag("remote_continue_button"),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .background(RemoteBlueCyanGradient, RoundedCornerShape(16.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (uiState.isBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    color = Color.White,
                                    strokeWidth = 2.5.dp,
                                )
                            } else {
                                Text(
                                    text = stringResource(R.string.remote_action_continue),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RemoteTopHeaderRow(
    title: String,
    onBack: () -> Unit,
    onSignOut: (() -> Unit)?,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("remote_back_button"),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.cd_back),
                tint = RemoteTextDark,
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = RemoteTextDark,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.remote_router_access_subtitle),
                fontSize = 13.sp,
                color = RemoteTextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (onSignOut != null) {
            IconButton(
                onClick = onSignOut,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("remote_sign_out_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.Logout,
                    contentDescription = "Sign out of Remote Router Access",
                    tint = RemoteTextMuted,
                )
            }
        }
    }
}

@Composable
private fun ModeSwitchTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .height(48.dp)
            .background(
                brush = if (selected) RemoteBlueCyanGradient else SolidColor(Color.Transparent),
                shape = RoundedCornerShape(12.dp),
            )
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) Color.White else RemoteTextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
