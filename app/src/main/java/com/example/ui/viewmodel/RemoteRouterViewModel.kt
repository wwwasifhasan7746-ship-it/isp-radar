package com.example.ui.viewmodel

import android.bluetooth.BluetoothManager
import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Base64
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.AppServices
import com.example.data.network.NetworkSystemService
import com.example.data.remote.LocalRouterWebSocketBridge
import com.example.data.remote.RemoteRouterRepository
import com.example.domain.model.CredentialRedactor
import com.example.domain.model.InternetStatus
import com.example.domain.model.NetworkTransport
import com.example.domain.model.PrivateRouterAddressValidator
import com.example.domain.model.RemoteAuditLogEntry
import com.example.domain.model.RemotePanelMode
import com.example.domain.model.RemoteSession
import com.example.domain.model.RemoteSessionStatus
import com.example.domain.model.RemoteTunnelFrame
import com.example.domain.model.RouterBrandDetector
import com.example.domain.model.RouterBridgeFetchResult
import com.example.domain.model.RouterDiscoveryResult
import com.example.domain.model.RouterQuickActionType
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.InetAddress
import java.net.URLEncoder
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

data class RemoteRouterUiState(
    val panelMode: RemotePanelMode = RemotePanelMode.CUSTOMER,
    val otpDigits: List<String> = List(6) { "" },
    val customerDisplayName: String = "Customer",
    val adminNameInput: String = "ISP Support Admin",
    val isWifiConnected: Boolean = false,
    val wifiSsid: String? = null,
    val wifiBssid: String? = null,
    val wifiSignalDbm: Int? = null,
    val detectedGatewayIp: String? = null,
    val detectedRouterBrand: String = "Generic",
    val isEmulatorDemoMode: Boolean = false,
    val emulatorDemoMessage: String? = null,
    val customerWifiCheckError: Boolean = false,
    val isBluetoothOffNoticeVisible: Boolean = false,
    val bluetoothNoticeDismissed: Boolean = false,
    val isBusy: Boolean = false,
    val errorMessage: String? = null,
    val statusMessage: String? = null,
    val activeSession: RemoteSession? = null,
    val codeRemainingSeconds: Long = 0L,
    val sessionRemainingSeconds: Long = 0L,
    val isBridgeRunning: Boolean = false,
    val isRouterPanelOpen: Boolean = false,
    val showManualIpInput: Boolean = false,
    val manualIpInput: String = "",
    val routerConnectionTestResult: Boolean? = null, // null = untested, true = Found, false = Not Found
    val showManualWebViewFallback: Boolean = false,
    val tunnelPreview: RouterBridgeFetchResult? = null,
    val currentRouterPath: String = "/",
    val auditLogs: List<RemoteAuditLogEntry> = emptyList(),
    val tunnelFrames: List<RemoteTunnelFrame> = emptyList(),
)

class RemoteRouterViewModel(
    private val repository: RemoteRouterRepository,
    private val systemService: NetworkSystemService,
    private val bridge: LocalRouterWebSocketBridge,
    appContext: Context,
) : ViewModel() {

    private val context = appContext.applicationContext

    private val _uiState = MutableStateFlow(RemoteRouterUiState())
    val uiState: StateFlow<RemoteRouterUiState> = _uiState.asStateFlow()

    private var sessionObserverJob: Job? = null
    private var auditObserverJob: Job? = null
    private var framesObserverJob: Job? = null
    private var countdownJob: Job? = null
    private val handledIncomingFrameIds = mutableSetOf<String>()

    init {
        observeLiveNetworkState()
        refreshBluetoothNotice()
        startCountdownTicker()
    }

    private fun observeLiveNetworkState() {
        viewModelScope.launch {
            combine(
                systemService.liveConnectivity,
                systemService.wifiConnection,
            ) { conn, wifi -> conn to wifi }.collect { (conn, wifi) ->
                val dhcpGw = readWifiDhcpGatewayIp()
                val rawGateway = conn.gatewayIp ?: dhcpGw
                val isEmulatorGw = PrivateRouterAddressValidator.isEmulatorGatewayIp(rawGateway)
                val validPrivateGw = rawGateway?.takeIf { PrivateRouterAddressValidator.isPrivateGatewayIp(it) }
                val isWifi = (conn.transport == NetworkTransport.WIFI || wifi.isWifiActive) &&
                    conn.internetStatus != InternetStatus.OFFLINE
                val brandGuess = RouterBrandDetector.detectBrand(bssid = wifi.bssid)

                _uiState.update { state ->
                    state.copy(
                        isWifiConnected = isWifi,
                        wifiSsid = wifi.ssid?.takeIf { it.isNotBlank() && it != "<unknown ssid>" },
                        wifiBssid = wifi.bssid,
                        wifiSignalDbm = wifi.rssiDbm,
                        detectedGatewayIp = validPrivateGw ?: state.detectedGatewayIp,
                        detectedRouterBrand = if (brandGuess != "Generic") brandGuess else state.detectedRouterBrand,
                        isEmulatorDemoMode = isEmulatorGw,
                        emulatorDemoMessage = if (isEmulatorGw) {
                            "Demo Mode: No real router found. Connect phone to real Router WiFi to test."
                        } else {
                            null
                        },
                    )
                }
            }
        }
    }

    fun refreshBluetoothNotice() {
        val isBtEnabled = try {
            val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            btManager?.adapter?.isEnabled == true
        } catch (_: SecurityException) {
            true
        } catch (_: Exception) {
            false
        }
        _uiState.update { state ->
            state.copy(
                isBluetoothOffNoticeVisible = !isBtEnabled && !state.bluetoothNoticeDismissed
            )
        }
    }

    fun dismissBluetoothNotice() {
        _uiState.update {
            it.copy(
                bluetoothNoticeDismissed = true,
                isBluetoothOffNoticeVisible = false,
            )
        }
    }

    fun selectPanelMode(mode: RemotePanelMode) {
        _uiState.update { it.copy(panelMode = mode, errorMessage = null, customerWifiCheckError = false) }
    }

    fun setDefaultIdentity(displayName: String?) {
        if (displayName.isNullOrBlank()) return
        _uiState.update { state ->
            state.copy(
                customerDisplayName = displayName.trim().take(80),
                adminNameInput = if (state.adminNameInput == "ISP Support Admin") displayName.trim().take(80) else state.adminNameInput,
            )
        }
    }

    fun onOtpDigitChanged(index: Int, rawValue: String) {
        if (index !in 0..5) return
        val digitsOnly = rawValue.filter { it.isDigit() }
        _uiState.update { state ->
            val updated = state.otpDigits.toMutableList()
            if (digitsOnly.length > 1) {
                digitsOnly.take(6 - index).forEachIndexed { offset, ch ->
                    updated[index + offset] = ch.toString()
                }
            } else {
                updated[index] = digitsOnly.take(1)
            }
            state.copy(otpDigits = updated, errorMessage = null, customerWifiCheckError = false)
        }
    }

    fun clearOtp() {
        _uiState.update {
            it.copy(
                otpDigits = List(6) { "" },
                errorMessage = null,
                customerWifiCheckError = false,
            )
        }
    }

    fun onAdminNameChanged(name: String) {
        _uiState.update { it.copy(adminNameInput = name.take(80), errorMessage = null) }
    }

    fun toggleManualIpEntry(show: Boolean? = null) {
        _uiState.update { state ->
            val nextShow = show ?: !state.showManualIpInput
            state.copy(
                showManualIpInput = nextShow,
                manualIpInput = if (nextShow && state.manualIpInput.isBlank()) {
                    state.activeSession?.routerGatewayIp ?: "192.168.0.1"
                } else {
                    state.manualIpInput
                },
            )
        }
    }

    fun onManualIpChanged(value: String) {
        _uiState.update { it.copy(manualIpInput = value.take(64), errorMessage = null) }
    }

    fun openRouterPanel() {
        _uiState.update { it.copy(isRouterPanelOpen = true, errorMessage = null) }
        val session = _uiState.value.activeSession
        if (session?.statusEnum() == RemoteSessionStatus.CONNECTED) {
            fetchRouterAdminPage("/")
        }
    }

    fun setManualWebViewVisible(visible: Boolean) {
        _uiState.update { it.copy(showManualWebViewFallback = visible) }
    }

    fun generateSixDigitCode() {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null, statusMessage = null) }
            val result = repository.createAdminSession(_uiState.value.adminNameInput)
            result.fold(
                onSuccess = { session ->
                    attachSessionObservers(session.code)
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            activeSession = session,
                            tunnelPreview = null,
                            isRouterPanelOpen = false,
                            routerConnectionTestResult = null,
                            statusMessage = "6-digit code ${session.code} ready. Expires in 10 minutes.",
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            errorMessage = err.localizedMessage ?: "Failed to generate 6-digit code.",
                        )
                    }
                }
            )
        }
    }

    fun retryCustomerConnection() {
        _uiState.update { it.copy(customerWifiCheckError = false, errorMessage = null) }
        systemService.refreshAllLocalState()
        val otp = _uiState.value.otpDigits.joinToString("")
        if (Regex("^[0-9]{6}$").matches(otp)) {
            connectAsCustomer()
        }
    }

    fun connectAsCustomer() {
        val state = _uiState.value
        val code = state.otpDigits.joinToString("")
        if (!Regex("^[0-9]{6}$").matches(code)) {
            _uiState.update { it.copy(errorMessage = "Enter the complete 6-digit code from your ISP.") }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    errorMessage = null,
                    statusMessage = null,
                    customerWifiCheckError = false,
                )
            }

            systemService.refreshAllLocalState()
            val discovery = discoverRouterAutomatically()

            if (discovery.gatewayIp == null || !PrivateRouterAddressValidator.isPrivateGatewayIp(discovery.gatewayIp)) {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        customerWifiCheckError = true,
                        isEmulatorDemoMode = discovery.isEmulatorDemoMode,
                        emulatorDemoMessage = if (discovery.isEmulatorDemoMode) {
                            "Demo Mode: No real router found. Connect phone to real Router WiFi to test."
                        } else {
                            it.emulatorDemoMessage
                        },
                        errorMessage = null,
                    )
                }
                return@launch
            }

            val gatewayIp = discovery.gatewayIp
            val bridgeResult = bridge.startBridge(gatewayIp)
            if (bridgeResult.isFailure) {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        customerWifiCheckError = true,
                        errorMessage = null,
                    )
                }
                return@launch
            }
            val endpoint = bridgeResult.getOrThrow()

            val customerName = state.customerDisplayName
                .ifBlank { discovery.phoneModel }
                .take(80)

            val joinResult = repository.joinSessionAsCustomer(
                codeInput = code,
                customerNameInput = customerName,
                customerPhoneInput = "",
                gatewayIp = gatewayIp,
                routerBrand = discovery.routerBrand,
                routerFound = discovery.routerFound,
                wifiSsid = discovery.wifiSsid,
                wifiSignalDbm = discovery.wifiSignalDbm,
                phoneModel = discovery.phoneModel,
                tunnelEndpoint = endpoint,
            )

            joinResult.fold(
                onSuccess = { session ->
                    attachSessionObservers(session.code)
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            activeSession = session,
                            isBridgeRunning = bridge.isRunning(),
                            detectedGatewayIp = gatewayIp,
                            detectedRouterBrand = discovery.routerBrand,
                            tunnelPreview = discovery.probeResult,
                            customerWifiCheckError = false,
                            statusMessage = "Support connected successfully.",
                        )
                    }
                },
                onFailure = { err ->
                    bridge.stopBridge()
                    val msg = err.localizedMessage.orEmpty()
                    val userSafeError = when {
                        msg.contains("ENETUNREACH", ignoreCase = true) ||
                            msg.contains("10.0.2.2") ||
                            msg.contains("network", ignoreCase = true) -> null
                        msg.contains("expired", ignoreCase = true) ||
                            msg.contains("not found", ignoreCase = true) ||
                            msg.contains("already been used", ignoreCase = true) -> msg
                        else -> "Unable to connect right now. Check Wi-Fi and code."
                    }
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            isBridgeRunning = false,
                            customerWifiCheckError = userSafeError == null,
                            errorMessage = userSafeError,
                        )
                    }
                }
            )
        }
    }

    /**
     * Auto Router Discovery in ~1s:
     * 1. Reads gateway from ConnectivityManager / WifiManager DHCP info (never 10.0.2.2).
     * 2. Probes detected gateway (1500ms); if unreachable/missing, parallel-scans 8 common IPs.
     * 3. Detects brand from HTTP title/headers + BSSID OUI, plus SSID/signal/phone model.
     */
    private suspend fun discoverRouterAutomatically(): RouterDiscoveryResult = withContext(Dispatchers.IO) {
        val conn = systemService.liveConnectivity.value
        val wifi = systemService.wifiConnection.value
        val rawGateway = conn.gatewayIp ?: readWifiDhcpGatewayIp()
        val isEmulatorGw = PrivateRouterAddressValidator.isEmulatorGatewayIp(rawGateway)
        val phoneModel = Build.MODEL?.takeIf { it.isNotBlank() } ?: "Android Phone"
        val cleanSsid = wifi.ssid?.takeIf { it.isNotBlank() && it != "<unknown ssid>" }

        val candidateGw = rawGateway?.takeIf { PrivateRouterAddressValidator.isPrivateGatewayIp(it) }
        var resolvedGw = candidateGw
        var probeResult = if (candidateGw != null) bridge.probeGateway(candidateGw, timeoutMs = 1500) else null

        // If gateway missing or didn't respond, scan common router IPs in parallel (1500ms)
        if ((probeResult == null || !probeResult.success) && (conn.transport == NetworkTransport.WIFI || wifi.isWifiActive)) {
            val fallbackMatch = bridge.scanFallbackGateways(
                candidates = PrivateRouterAddressValidator.FALLBACK_GATEWAY_IPS,
                timeoutMs = 1500,
            )
            if (fallbackMatch != null) {
                resolvedGw = fallbackMatch.first
                probeResult = fallbackMatch.second
            }
        }

        val brand = RouterBrandDetector.detectBrand(
            pageTitle = probeResult?.pageTitle,
            htmlOrPreview = probeResult?.rawHtml ?: probeResult?.bodyPreview,
            serverHeader = probeResult?.serverHeader,
            bssid = wifi.bssid,
        )

        RouterDiscoveryResult(
            gatewayIp = resolvedGw,
            routerBrand = brand,
            routerFound = probeResult?.success == true,
            wifiSsid = cleanSsid,
            wifiSignalDbm = wifi.rssiDbm,
            phoneModel = phoneModel,
            isEmulatorDemoMode = isEmulatorGw,
            probeResult = probeResult,
        )
    }

    fun testRouterConnection() {
        val session = _uiState.value.activeSession ?: return
        val gw = session.routerGatewayIp ?: _uiState.value.detectedGatewayIp
        if (gw.isNullOrBlank() || !PrivateRouterAddressValidator.isPrivateGatewayIp(gw)) {
            _uiState.update {
                it.copy(
                    routerConnectionTestResult = false,
                    statusMessage = "Router Not Found",
                )
            }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            val result = if (bridge.isRunning() && !session.tunnelEndpoint.isNullOrBlank()) {
                bridge.executeViaWebSocket(session.tunnelEndpoint, "FETCH_PAGE", "/", "GET")
            } else {
                bridge.probeGateway(gw, timeoutMs = 1500)
            }
            val found = result.success
            val brand = RouterBrandDetector.detectBrand(
                pageTitle = result.pageTitle,
                htmlOrPreview = result.rawHtml.ifBlank { result.bodyPreview },
                serverHeader = result.serverHeader,
                bssid = _uiState.value.wifiBssid,
            ).let { detected ->
                if (detected != "Generic") detected else (session.routerBrand ?: "Generic")
            }

            repository.updateRouterGatewayAndBrand(
                session = session,
                gatewayIp = gw,
                routerBrand = brand,
                routerFound = found,
                auditAction = "TEST_CONNECTION",
                summaryText = if (found) {
                    "Router Found ($brand at $gw)"
                } else {
                    "Router Not Found ($gw)"
                },
            )

            _uiState.update {
                it.copy(
                    isBusy = false,
                    routerConnectionTestResult = found,
                    tunnelPreview = result,
                    statusMessage = if (found) "Router Found" else "Router Not Found",
                )
            }
        }
    }

    fun connectManualRouterIp() {
        val session = _uiState.value.activeSession ?: return
        val manualIp = _uiState.value.manualIpInput.trim()
        if (!PrivateRouterAddressValidator.isPrivateGatewayIp(manualIp)) {
            _uiState.update { it.copy(errorMessage = "Enter a valid private router IP (e.g. 192.168.0.1).") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            if (bridge.isRunning()) {
                bridge.startBridge(manualIp)
            }
            val probe = bridge.probeGateway(manualIp, timeoutMs = 1500)
            val brand = RouterBrandDetector.detectBrand(
                pageTitle = probe.pageTitle,
                htmlOrPreview = probe.rawHtml.ifBlank { probe.bodyPreview },
                serverHeader = probe.serverHeader,
                bssid = _uiState.value.wifiBssid,
            )
            repository.updateRouterGatewayAndBrand(
                session = session,
                gatewayIp = manualIp,
                routerBrand = brand,
                routerFound = probe.success,
                auditAction = "MANUAL_GATEWAY",
                summaryText = "Updated router gateway IP to $manualIp ($brand)",
            )
            _uiState.update {
                it.copy(
                    isBusy = false,
                    showManualIpInput = false,
                    detectedGatewayIp = manualIp,
                    detectedRouterBrand = brand,
                    routerConnectionTestResult = probe.success,
                    tunnelPreview = probe,
                    statusMessage = if (probe.success) "Router Found at $manualIp" else "Saved $manualIp (Router Not Found)",
                )
            }
        }
    }

    fun disconnectSession(reason: String = "Disconnected in 1 tap") {
        val currentSession = _uiState.value.activeSession
        bridge.stopBridge()
        handledIncomingFrameIds.clear()

        if (currentSession == null) {
            _uiState.update {
                it.copy(
                    isBridgeRunning = false,
                    isRouterPanelOpen = false,
                    statusMessage = reason,
                )
            }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            if (currentSession.statusEnum() == RemoteSessionStatus.WAITING ||
                currentSession.statusEnum() == RemoteSessionStatus.CONNECTED
            ) {
                repository.disconnectSession(currentSession, reason)
            }
            _uiState.update {
                it.copy(
                    isBusy = false,
                    isBridgeRunning = false,
                    isRouterPanelOpen = false,
                    showManualWebViewFallback = false,
                    activeSession = currentSession.copy(
                        status = RemoteSessionStatus.DISCONNECTED.name,
                        lastActionSummary = CredentialRedactor.redact(reason),
                    ),
                    statusMessage = reason,
                )
            }
        }
    }

    fun fetchRouterAdminPage(
        pathInput: String = _uiState.value.currentRouterPath,
        routerUserVolatile: String = "",
        routerPasswordVolatile: String = "",
    ) {
        val session = _uiState.value.activeSession ?: return
        if (session.statusEnum() != RemoteSessionStatus.CONNECTED) {
            _uiState.update { it.copy(errorMessage = "Customer must connect first.") }
            return
        }
        val safePath = PrivateRouterAddressValidator.sanitizeRelativePath(pathInput)
        val authHeader = buildBasicAuthHeaderOrNull(routerUserVolatile, routerPasswordVolatile)

        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null, currentRouterPath = safePath) }
            val endpoint = session.tunnelEndpoint.orEmpty()

            if (bridge.isRunning() && endpoint.isNotBlank()) {
                val res = bridge.executeViaWebSocket(
                    endpoint = endpoint,
                    action = "FETCH_PAGE",
                    path = safePath,
                    method = "GET",
                    authHeader = authHeader,
                )
                repository.recordRedactedAudit(
                    session = session,
                    action = "FETCH_PAGE",
                    whatChanged = "Loaded router page $safePath via phone tunnel (HTTP ${res.httpCode})",
                )
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        tunnelPreview = res,
                        routerConnectionTestResult = res.success,
                        statusMessage = if (res.success) "Loaded $safePath" else "Router Not Found",
                    )
                }
            } else {
                val sent = repository.sendTunnelFrame(
                    session = session,
                    actionType = RouterQuickActionType.FETCH_PAGE,
                    targetPath = safePath,
                    sanitizedPayload = "GET $safePath",
                    auditActionLabel = "FETCH_PAGE",
                    redactedAuditSummary = "Requested router admin page $safePath via phone tunnel",
                )
                _uiState.update { state ->
                    state.copy(
                        isBusy = false,
                        errorMessage = sent.exceptionOrNull()?.localizedMessage,
                        statusMessage = if (sent.isSuccess) "Requested $safePath from customer phone bridge..." else null,
                    )
                }
            }
        }
    }

    fun applyPppoeSettings(
        pppoeUsername: String,
        pppoePasswordVolatile: String,
        routerAdminUserVolatile: String = "",
        routerAdminPassVolatile: String = "",
    ) {
        val session = _uiState.value.activeSession ?: return
        if (session.statusEnum() != RemoteSessionStatus.CONNECTED) {
            _uiState.update { it.copy(errorMessage = "Wait for customer to connect before configuring PPPoE.") }
            return
        }
        val cleanUser = pppoeUsername.trim()
        if (cleanUser.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Enter a PPPoE username.") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            val summary = CredentialRedactor.formatPppoeAuditSummary(cleanUser)
            val authHeader = buildBasicAuthHeaderOrNull(routerAdminUserVolatile, routerAdminPassVolatile)

            if (bridge.isRunning() && !session.tunnelEndpoint.isNullOrBlank()) {
                val encodedUser = URLEncoder.encode(cleanUser, StandardCharsets.UTF_8.name())
                val encodedPass = URLEncoder.encode(pppoePasswordVolatile, StandardCharsets.UTF_8.name())
                val volatileForm = "wan_proto=pppoe&pppoe_username=$encodedUser&pppoe_passwd=$encodedPass"
                val candidates = bridge.universalActionCandidates(session.routerBrand, "SET_PPPOE")

                var res = bridge.executeViaWebSocket(
                    endpoint = session.tunnelEndpoint,
                    action = "SET_PPPOE",
                    path = candidates.first(),
                    method = "POST",
                    formBody = volatileForm,
                    authHeader = authHeader,
                )
                for (path in candidates.drop(1)) {
                    if (res.success && res.httpCode in 200..399) break
                    res = bridge.executeViaWebSocket(
                        endpoint = session.tunnelEndpoint,
                        action = "SET_PPPOE",
                        path = path,
                        method = "POST",
                        formBody = volatileForm,
                        authHeader = authHeader,
                    )
                }
                repository.recordRedactedAudit(session, "SET_PPPOE", summary)
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        tunnelPreview = res,
                        statusMessage = summary,
                    )
                }
            } else {
                val primaryPath = bridge.universalActionCandidates(session.routerBrand, "SET_PPPOE").first()
                val sent = repository.sendTunnelFrame(
                    session = session,
                    actionType = RouterQuickActionType.SET_PPPOE,
                    targetPath = primaryPath,
                    sanitizedPayload = "PPPoE user=$cleanUser (password omitted from cloud relay)",
                    auditActionLabel = "SET_PPPOE",
                    redactedAuditSummary = summary,
                )
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        errorMessage = sent.exceptionOrNull()?.localizedMessage,
                        statusMessage = if (sent.isSuccess) summary else null,
                    )
                }
            }
        }
    }

    fun applyWifiSettings(
        ssid: String,
        passphraseVolatile: String,
        routerAdminUserVolatile: String = "",
        routerAdminPassVolatile: String = "",
    ) {
        val session = _uiState.value.activeSession ?: return
        if (session.statusEnum() != RemoteSessionStatus.CONNECTED) {
            _uiState.update { it.copy(errorMessage = "Wait for customer to connect before configuring Wi-Fi.") }
            return
        }
        val cleanSsid = ssid.trim()
        if (cleanSsid.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Enter a Wi-Fi network name (SSID).") }
            return
        }
        if (passphraseVolatile.isNotEmpty() && passphraseVolatile.length < 8) {
            _uiState.update { it.copy(errorMessage = "WPA2/WPA3 Wi-Fi password must be at least 8 characters.") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            val summary = CredentialRedactor.formatWifiAuditSummary(cleanSsid)
            val authHeader = buildBasicAuthHeaderOrNull(routerAdminUserVolatile, routerAdminPassVolatile)

            if (bridge.isRunning() && !session.tunnelEndpoint.isNullOrBlank()) {
                val encodedSsid = URLEncoder.encode(cleanSsid, StandardCharsets.UTF_8.name())
                val encodedKey = URLEncoder.encode(passphraseVolatile, StandardCharsets.UTF_8.name())
                val volatileForm = "wl_ssid=$encodedSsid&wl_wpa_psk=$encodedKey"
                val candidates = bridge.universalActionCandidates(session.routerBrand, "SET_WIFI")

                var res = bridge.executeViaWebSocket(
                    endpoint = session.tunnelEndpoint,
                    action = "SET_WIFI",
                    path = candidates.first(),
                    method = "POST",
                    formBody = volatileForm,
                    authHeader = authHeader,
                )
                for (path in candidates.drop(1)) {
                    if (res.success && res.httpCode in 200..399) break
                    res = bridge.executeViaWebSocket(
                        endpoint = session.tunnelEndpoint,
                        action = "SET_WIFI",
                        path = path,
                        method = "POST",
                        formBody = volatileForm,
                        authHeader = authHeader,
                    )
                }
                repository.recordRedactedAudit(session, "SET_WIFI", summary)
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        tunnelPreview = res,
                        statusMessage = summary,
                    )
                }
            } else {
                val primaryPath = bridge.universalActionCandidates(session.routerBrand, "SET_WIFI").first()
                val sent = repository.sendTunnelFrame(
                    session = session,
                    actionType = RouterQuickActionType.SET_WIFI,
                    targetPath = primaryPath,
                    sanitizedPayload = "Wi-Fi SSID=$cleanSsid (passphrase omitted from cloud relay)",
                    auditActionLabel = "SET_WIFI",
                    redactedAuditSummary = summary,
                )
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        errorMessage = sent.exceptionOrNull()?.localizedMessage,
                        statusMessage = if (sent.isSuccess) summary else null,
                    )
                }
            }
        }
    }

    fun triggerRouterReboot(
        routerAdminUserVolatile: String = "",
        routerAdminPassVolatile: String = "",
    ) {
        val session = _uiState.value.activeSession ?: return
        if (session.statusEnum() != RemoteSessionStatus.CONNECTED) {
            _uiState.update { it.copy(errorMessage = "Wait for customer to connect before rebooting router.") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            val summary = CredentialRedactor.formatRebootAuditSummary()
            val authHeader = buildBasicAuthHeaderOrNull(routerAdminUserVolatile, routerAdminPassVolatile)

            if (bridge.isRunning() && !session.tunnelEndpoint.isNullOrBlank()) {
                val candidates = bridge.universalActionCandidates(session.routerBrand, "REBOOT")
                var res = bridge.executeViaWebSocket(
                    endpoint = session.tunnelEndpoint,
                    action = "REBOOT",
                    path = candidates.first(),
                    method = "POST",
                    formBody = "action=reboot",
                    authHeader = authHeader,
                )
                for (path in candidates.drop(1)) {
                    if (res.success && res.httpCode in 200..399) break
                    res = bridge.executeViaWebSocket(
                        endpoint = session.tunnelEndpoint,
                        action = "REBOOT",
                        path = path,
                        method = "POST",
                        formBody = "action=reboot",
                        authHeader = authHeader,
                    )
                }
                repository.recordRedactedAudit(session, "REBOOT", summary)
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        tunnelPreview = res,
                        statusMessage = summary,
                    )
                }
            } else {
                val primaryPath = bridge.universalActionCandidates(session.routerBrand, "REBOOT").first()
                val sent = repository.sendTunnelFrame(
                    session = session,
                    actionType = RouterQuickActionType.REBOOT,
                    targetPath = primaryPath,
                    sanitizedPayload = "POST $primaryPath",
                    auditActionLabel = "REBOOT",
                    redactedAuditSummary = summary,
                )
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        errorMessage = sent.exceptionOrNull()?.localizedMessage,
                        statusMessage = if (sent.isSuccess) summary else null,
                    )
                }
            }
        }
    }

    private fun attachSessionObservers(sessionCode: String) {
        sessionObserverJob?.cancel()
        auditObserverJob?.cancel()
        framesObserverJob?.cancel()
        handledIncomingFrameIds.clear()

        sessionObserverJob = viewModelScope.launch {
            repository.observeSession(sessionCode)
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val root = firestoreError ?: error
                    _uiState.update {
                        it.copy(errorMessage = root.localizedMessage ?: "Lost session sync.")
                    }
                }
                .collect { session ->
                    if (session == null) return@collect
                    val status = session.statusEnum()
                    if (status == RemoteSessionStatus.DISCONNECTED || status == RemoteSessionStatus.EXPIRED) {
                        bridge.stopBridge()
                    }
                    _uiState.update {
                        it.copy(
                            activeSession = session,
                            isBridgeRunning = bridge.isRunning(),
                            routerConnectionTestResult = session.routerFound ?: it.routerConnectionTestResult,
                        )
                    }
                }
        }

        auditObserverJob = viewModelScope.launch {
            repository.observeAuditLogs(sessionCode)
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                }
                .collect { logs ->
                    _uiState.update { it.copy(auditLogs = logs) }
                }
        }

        framesObserverJob = viewModelScope.launch {
            repository.observeTunnelFrames(sessionCode)
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                }
                .collect { frames ->
                    _uiState.update { it.copy(tunnelFrames = frames) }
                    processBridgeFramesIfCustomer(frames)
                }
        }
    }

    private suspend fun processBridgeFramesIfCustomer(frames: List<RemoteTunnelFrame>) {
        val session = _uiState.value.activeSession ?: return
        if (!bridge.isRunning()) return
        val gw = session.routerGatewayIp ?: return

        val latestDone = frames.firstOrNull { it.frameStatus == "DONE" }
        if (latestDone != null && _uiState.value.panelMode == RemotePanelMode.ADMIN) {
            _uiState.update {
                it.copy(
                    tunnelPreview = RouterBridgeFetchResult(
                        success = latestDone.httpCode in 200..499,
                        httpCode = latestDone.httpCode.toInt(),
                        pageTitle = "Router Admin ($gw${latestDone.targetPath})",
                        bodyPreview = latestDone.payload,
                        transportLabel = "Phone WebSocket Bridge ($gw)",
                    )
                )
            }
        }

        val pending = frames.filter {
            it.frameStatus == "PENDING" &&
                it.direction == "ADMIN_TO_PHONE" &&
                handledIncomingFrameIds.add(it.id)
        }
        for (frame in pending) {
            val endpoint = session.tunnelEndpoint.orEmpty()
            val result = if (endpoint.isNotBlank()) {
                bridge.executeViaWebSocket(
                    endpoint = endpoint,
                    action = frame.actionType,
                    path = frame.targetPath,
                    method = if (frame.actionType == RouterQuickActionType.REBOOT.name) "POST" else "GET",
                )
            } else {
                bridge.fetchFromLocalGateway(gw, frame.targetPath)
            }
            val safeBody = CredentialRedactor.redact("${result.pageTitle}\n\n${result.bodyPreview}")
            repository.completeTunnelFrame(
                sessionCode = session.code,
                frameId = frame.id,
                frameStatus = if (result.success) "DONE" else "ERROR",
                httpCode = result.httpCode.toLong(),
                sanitizedResponse = safeBody,
            )
            _uiState.update { it.copy(tunnelPreview = result) }
        }
    }

    private fun startCountdownTicker() {
        countdownJob?.cancel()
        countdownJob = viewModelScope.launch {
            while (isActive) {
                val session = _uiState.value.activeSession
                val now = System.currentTimeMillis()
                if (session != null) {
                    when (session.statusEnum()) {
                        RemoteSessionStatus.WAITING -> {
                            val remSec = ((session.expiresAtEpochMs - now) / 1000L).coerceAtLeast(0L)
                            _uiState.update {
                                it.copy(
                                    codeRemainingSeconds = remSec,
                                    sessionRemainingSeconds = 0L,
                                )
                            }
                            if (remSec == 0L && session.expiresAtEpochMs > 0L) {
                                repository.expireSession(session)
                            }
                        }
                        RemoteSessionStatus.CONNECTED -> {
                            val remSec = ((session.sessionDeadlineEpochMs - now) / 1000L).coerceAtLeast(0L)
                            _uiState.update {
                                it.copy(
                                    codeRemainingSeconds = 0L,
                                    sessionRemainingSeconds = remSec,
                                )
                            }
                            if (remSec == 0L && session.sessionDeadlineEpochMs > 0L) {
                                disconnectSession("Auto-disconnected after 30 minutes")
                            }
                        }
                        RemoteSessionStatus.DISCONNECTED, RemoteSessionStatus.EXPIRED -> {
                            _uiState.update {
                                it.copy(codeRemainingSeconds = 0L, sessionRemainingSeconds = 0L)
                            }
                        }
                    }
                }
                delay(1000L)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun readWifiDhcpGatewayIp(): String? {
        return try {
            val wifiManager = context.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return null
            val rawGw = wifiManager.dhcpInfo?.gateway ?: return null
            if (rawGw == 0) return null
            val ordered = if (ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN) {
                Integer.reverseBytes(rawGw)
            } else {
                rawGw
            }
            val bytes = byteArrayOf(
                ((ordered ushr 24) and 0xFF).toByte(),
                ((ordered ushr 16) and 0xFF).toByte(),
                ((ordered ushr 8) and 0xFF).toByte(),
                (ordered and 0xFF).toByte(),
            )
            (InetAddress.getByAddress(bytes) as? Inet4Address)?.hostAddress
        } catch (_: Exception) {
            null
        }
    }

    private fun buildBasicAuthHeaderOrNull(user: String, pass: String): String? {
        if (user.isBlank() && pass.isBlank()) return null
        val token = Base64.encodeToString(
            "$user:$pass".toByteArray(StandardCharsets.UTF_8),
            Base64.NO_WRAP,
        )
        return "Basic $token"
    }

    override fun onCleared() {
        countdownJob?.cancel()
        sessionObserverJob?.cancel()
        auditObserverJob?.cancel()
        framesObserverJob?.cancel()
        bridge.stopBridge()
        super.onCleared()
    }

    companion object {
        fun provideFactory(context: Context): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    val app = context.applicationContext
                    val services = AppServices.get(app)
                    val db = FirebaseFirestore.getInstance(
                        app.getString(R.string.firestore_database_id)
                    )
                    return RemoteRouterViewModel(
                        repository = RemoteRouterRepository(db),
                        systemService = services.systemService,
                        bridge = LocalRouterWebSocketBridge(),
                        appContext = app,
                    ) as T
                }
            }
    }
}
