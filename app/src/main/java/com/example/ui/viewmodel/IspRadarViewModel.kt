package com.example.ui.viewmodel

import android.app.Activity
import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppServices
import com.example.data.network.ActiveDiagnosticsService
import com.example.data.network.InputValidators
import com.example.data.network.NetworkSystemService
import com.example.data.network.WifiScanRepository
import com.example.data.preferences.PreferencesRepository
import com.example.domain.model.DeviceInfoSnapshot
import com.example.domain.model.DnsLookupState
import com.example.domain.model.DnsVerificationStatus
import com.example.domain.model.GatewayLatencyResult
import com.example.domain.model.InternetStatus
import com.example.domain.model.IspInfoSnapshot
import com.example.domain.model.IspIssueReportEntry
import com.example.domain.model.LiveConnectivitySnapshot
import com.example.domain.model.LivePingInterval
import com.example.domain.model.LivePingStatus
import com.example.domain.model.LivePingTarget
import com.example.domain.model.NetworkHealthSummary
import com.example.domain.model.PingSessionState
import com.example.domain.model.SavedNetworkReport
import com.example.domain.model.SpeedTestPhase
import com.example.domain.model.SpeedTestServer
import com.example.domain.model.SpeedTestState
import com.example.domain.model.TracerouteState
import com.example.domain.model.TrackerEvent
import com.example.domain.model.UserPreferences
import com.example.domain.model.WifiConnectionSnapshot
import com.example.domain.model.WifiScanState
import com.example.permissions.AndroidPermissionManager
import com.example.permissions.FeaturePermissionStatus
import com.example.permissions.PermissionFeature
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class IspRadarUiState(
    val connectivity: LiveConnectivitySnapshot = LiveConnectivitySnapshot(),
    val wifiConnection: WifiConnectionSnapshot = WifiConnectionSnapshot(),
    val wifiScanState: WifiScanState = WifiScanState.Idle,
    val ispInfo: IspInfoSnapshot = IspInfoSnapshot(),
    val deviceInfo: DeviceInfoSnapshot = DeviceInfoSnapshot(),
    val gatewayLatency: GatewayLatencyResult = GatewayLatencyResult(),
    val networkHealth: NetworkHealthSummary = NetworkHealthSummary(),
    val pingState: PingSessionState = PingSessionState(),
    val dnsState: DnsLookupState = DnsLookupState(),
    val tracerouteState: TracerouteState = TracerouteState(),
    val speedTestState: SpeedTestState,
    val speedServers: List<SpeedTestServer>,
    val trackerEvents: List<TrackerEvent> = emptyList(),
    val isScanningAll: Boolean = false,
    val preferences: UserPreferences = UserPreferences(),
    val latestSavedReport: SavedNetworkReport? = null,
    val localIspReports: List<IspIssueReportEntry> = emptyList(),
    val livePingTargets: List<LivePingTarget> = emptyList(),
    val livePingInterval: LivePingInterval = LivePingInterval.FIVE_SEC,
    val isLivePingRunning: Boolean = false,
    val livePingEditing: Boolean = false,
)

class IspRadarViewModel(application: Application) : AndroidViewModel(application) {

    private val services = AppServices.get(application)
    val permissionManager: AndroidPermissionManager = services.permissionManager
    private val preferencesRepository: PreferencesRepository = services.preferencesRepository
    private val systemService: NetworkSystemService = services.systemService
    private val wifiScanRepository: WifiScanRepository = services.wifiScanRepository
    private val activeDiagnostics: ActiveDiagnosticsService = services.activeDiagnostics

    private val _ispInfo = MutableStateFlow(IspInfoSnapshot())
    private val _deviceInfo = MutableStateFlow(systemService.readDeviceInfo())
    private val _gatewayLatency = MutableStateFlow(GatewayLatencyResult())
    private val _pingState = MutableStateFlow(PingSessionState())
    private val _dnsState = MutableStateFlow(DnsLookupState())
    private val _tracerouteState = MutableStateFlow(TracerouteState())
    private val _speedTestState = MutableStateFlow(
        SpeedTestState(selectedServer = activeDiagnostics.availableSpeedServers.first())
    )
    private val _trackerEvents = MutableStateFlow<List<TrackerEvent>>(emptyList())
    private val _isScanningAll = MutableStateFlow(false)

    private val _livePingInterval = MutableStateFlow(LivePingInterval.FIVE_SEC)
    private val _isLivePingRunning = MutableStateFlow(false)
    private val _livePingEditing = MutableStateFlow(false)
    private val removedDefaultTargetIds = MutableStateFlow<Set<String>>(emptySet())
    private val _livePingTargets = MutableStateFlow(
        buildDefaultLivePingTargets(
            connectivity = systemService.liveConnectivity.value,
            ispInfo = _ispInfo.value,
            removedIds = emptySet(),
        )
    )

    private var scanJob: Job? = null
    private var pingJob: Job? = null
    private var tracerouteJob: Job? = null
    private var speedJob: Job? = null
    private var livePingJob: Job? = null
    private var eventCounter = 0L

    private val baseDataFlow = combine(
        systemService.liveConnectivity,
        systemService.wifiConnection,
        wifiScanRepository.wifiScanState,
        _ispInfo,
        _gatewayLatency,
    ) { conn, wifi, scan, isp, gw ->
        BaseSnapshotBundle(conn, wifi, scan, isp, gw)
    }

    private val activeToolsFlow = combine(
        _pingState,
        _dnsState,
        _tracerouteState,
        _speedTestState,
        _trackerEvents,
    ) { ping, dns, trace, speed, events ->
        ActiveToolsBundle(ping, dns, trace, speed, events)
    }

    private val persistenceFlow = combine(
        preferencesRepository.preferences,
        preferencesRepository.latestSavedReport,
        preferencesRepository.localIspReports,
    ) { prefs, savedReport, ispReports ->
        PersistenceBundle(prefs, savedReport, ispReports)
    }

    private val livePingFlow = combine(
        _livePingTargets,
        _livePingInterval,
        _isLivePingRunning,
        _livePingEditing,
    ) { targets, interval, running, editing ->
        LivePingBundle(targets, interval, running, editing)
    }

    private val systemMetaFlow = combine(
        _deviceInfo,
        _isScanningAll,
        persistenceFlow,
        livePingFlow,
    ) { device, scanningAll, persist, livePing ->
        SystemMetaBundle(device, scanningAll, persist, livePing)
    }

    val uiState: StateFlow<IspRadarUiState> = combine(
        baseDataFlow,
        activeToolsFlow,
        systemMetaFlow,
    ) { base, tools, meta ->
        val health = systemService.computeNetworkHealth(
            connectivity = base.connectivity,
            wifi = base.wifiConnection,
            gatewayLatency = base.gatewayLatency,
        )
        IspRadarUiState(
            connectivity = base.connectivity,
            wifiConnection = base.wifiConnection,
            wifiScanState = base.wifiScanState,
            ispInfo = base.ispInfo,
            deviceInfo = meta.deviceInfo,
            gatewayLatency = base.gatewayLatency,
            networkHealth = health,
            pingState = tools.pingState,
            dnsState = tools.dnsState,
            tracerouteState = tools.tracerouteState,
            speedTestState = tools.speedTestState,
            speedServers = activeDiagnostics.availableSpeedServers,
            trackerEvents = tools.trackerEvents,
            isScanningAll = meta.isScanningAll,
            preferences = meta.persistence.preferences,
            latestSavedReport = meta.persistence.latestSavedReport,
            localIspReports = meta.persistence.localIspReports,
            livePingTargets = meta.livePing.targets,
            livePingInterval = meta.livePing.interval,
            isLivePingRunning = meta.livePing.isRunning,
            livePingEditing = meta.livePing.isEditing,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = IspRadarUiState(
            connectivity = systemService.liveConnectivity.value,
            wifiConnection = systemService.wifiConnection.value,
            deviceInfo = _deviceInfo.value,
            speedTestState = _speedTestState.value,
            speedServers = activeDiagnostics.availableSpeedServers,
            livePingTargets = _livePingTargets.value,
        ),
    )

    init {
        systemService.startMonitoring()
        appendEvent("System", "Connectivity monitor started (${systemService.liveConnectivity.value.transport.label})")

        viewModelScope.launch {
            combine(
                systemService.liveConnectivity,
                _ispInfo,
                removedDefaultTargetIds,
            ) { conn, isp, removed ->
                Triple(conn, isp, removed)
            }.collect { (conn, isp, removed) ->
                syncDynamicLivePingTargets(conn, isp, removed)
            }
        }

        viewModelScope.launch {
            val prefs = preferencesRepository.preferences.first()
            if (prefs.autoScanOnOpen && systemService.liveConnectivity.value.internetStatus != InternetStatus.OFFLINE) {
                runNetworkScan()
            }
        }
    }

    fun runNetworkScan() {
        if (scanJob?.isActive == true) return
        scanJob = viewModelScope.launch {
            _isScanningAll.value = true
            systemService.refreshAllLocalState()
            _deviceInfo.value = systemService.readDeviceInfo()

            val connInitial = systemService.liveConnectivity.value
            appendEvent("Scan", "Link: ${connInitial.internetStatus.label} via ${connInitial.transport.label}")

            // Refresh Wi-Fi nearby scan silently if permission already granted
            if (permissionManager.isFeatureGranted(PermissionFeature.WIFI_SCAN_AND_SSID) &&
                permissionManager.isLocationEnabled()
            ) {
                wifiScanRepository.updateScanState(systemService.scanNearbyWifi())
            }

            // Probe gateway latency if gateway IP is genuinely available
            val gwResult = activeDiagnostics.measureGatewayLatency(connInitial.gatewayIp)
            _gatewayLatency.value = gwResult
            if (gwResult.latencyMs != null) {
                appendEvent("Gateway", "Gateway ${gwResult.gatewayIp} RTT ${"%.1f".format(gwResult.latencyMs)} ms (${gwResult.method})")
            }

            // Refresh ISP & verify DNS if Internet is available
            val ispResult: IspInfoSnapshot
            if (connInitial.internetStatus != InternetStatus.OFFLINE) {
                val dnsStatus = activeDiagnostics.verifyDnsResolution()
                systemService.setDnsVerificationStatus(dnsStatus)

                _ispInfo.value = _ispInfo.value.copy(isLoading = true, errorMessage = null)
                ispResult = activeDiagnostics.lookupIspInfo(connInitial.transport)
                _ispInfo.value = ispResult
                if (ispResult.publicIp != null) {
                    appendEvent("ISP", "Public IP ${ispResult.publicIp}${ispResult.ispName?.let { " • $it" } ?: ""}")
                }
            } else {
                systemService.setDnsVerificationStatus(DnsVerificationStatus.NOT_CHECKED)
                ispResult = IspInfoSnapshot(
                    connectionType = connInitial.transport.label,
                    errorMessage = "Device is offline.",
                    detectedAtEpochMs = System.currentTimeMillis(),
                )
                _ispInfo.value = ispResult
            }

            // Persist a genuine Saved Network Report only upon completing real scan checks
            val finalConn = systemService.liveConnectivity.value
            val finalWifi = systemService.wifiConnection.value
            val reportSummary = when (finalConn.internetStatus) {
                InternetStatus.CONNECTED -> "${finalConn.transport.label} Connected"
                InternetStatus.UNVALIDATED -> "No Internet Connection"
                InternetStatus.OFFLINE -> "Network Disconnected"
            }
            preferencesRepository.saveNetworkReport(
                SavedNetworkReport(
                    savedAtEpochMs = System.currentTimeMillis(),
                    connectionSummary = reportSummary,
                    transportLabel = finalConn.transport.label,
                    ispName = ispResult.ispName,
                    publicIp = ispResult.publicIp,
                    gatewayIp = finalConn.gatewayIp,
                    gatewayLatencyMs = gwResult.latencyMs,
                    dnsServer = finalConn.dnsServers.firstOrNull(),
                    dnsStatus = finalConn.dnsVerificationStatus.label,
                    wifiRssiDbm = finalWifi.rssiDbm,
                    wifiLinkSpeedMbps = finalWifi.linkSpeedMbps,
                )
            )
            appendEvent("Report", "Saved live network snapshot")
            _isScanningAll.value = false
        }
    }

    fun refreshIspInfoOnly() {
        viewModelScope.launch {
            systemService.refreshAllLocalState()
            val conn = systemService.liveConnectivity.value
            _ispInfo.value = _ispInfo.value.copy(isLoading = true, errorMessage = null)
            val result = activeDiagnostics.lookupIspInfo(conn.transport)
            _ispInfo.value = result
            if (result.publicIp != null) {
                appendEvent("ISP", "Refreshed Public IP: ${result.publicIp}")
            }
        }
    }

    fun refreshWifiAndScanNearby() {
        viewModelScope.launch {
            val scanResult = wifiScanRepository.scanNearbyWifi()
            if (scanResult is WifiScanState.Success) {
                appendEvent("Wi-Fi", "Scanned ${scanResult.accessPoints.size} nearby access points")
            }
        }
    }

    fun onPermissionOutcome(feature: PermissionFeature) {
        viewModelScope.launch {
            when (feature) {
                PermissionFeature.WIFI_SCAN_AND_SSID -> {
                    preferencesRepository.markWifiPermissionAsked()
                    systemService.refreshAllLocalState()
                    if (permissionManager.isFeatureGranted(PermissionFeature.WIFI_SCAN_AND_SSID)) {
                        wifiScanRepository.scanNearbyWifi()
                        appendEvent("Permissions", "Wi-Fi & Location permission granted")
                    }
                }
                PermissionFeature.NETWORK_ALERTS -> {
                    preferencesRepository.markNotificationPermissionAsked()
                    val granted = permissionManager.isFeatureGranted(PermissionFeature.NETWORK_ALERTS)
                    preferencesRepository.setEnableNetworkAlerts(granted)
                }
            }
        }
    }

    fun evaluatePermission(feature: PermissionFeature, activity: Activity?): FeaturePermissionStatus {
        val prefs = uiState.value.preferences
        val askedBefore = when (feature) {
            PermissionFeature.WIFI_SCAN_AND_SSID -> prefs.wifiPermissionAsked
            PermissionFeature.NETWORK_ALERTS -> prefs.notificationPermissionAsked
        }
        return permissionManager.evaluateFeature(feature, activity, askedBefore)
    }

    fun openAppSettings(context: Context) {
        permissionManager.openAppSettings(context)
    }

    fun startPing(rawHost: String) {
        pingJob?.cancel()
        _pingState.value = PingSessionState(
            targetHost = rawHost.trim(),
            isRunning = true,
        )
        pingJob = viewModelScope.launch {
            try {
                activeDiagnostics.runPingStream(rawHost).collect { sample ->
                    val current = _pingState.value
                    _pingState.value = current.copy(
                        samples = current.samples + sample,
                        methodLabel = sample.method,
                    )
                }
                _pingState.value = _pingState.value.copy(isRunning = false)
                appendEvent("Ping", "Completed ping to ${rawHost.trim()}")
            } catch (e: Exception) {
                _pingState.value = _pingState.value.copy(
                    isRunning = false,
                    errorMessage = e.message ?: "Unable to ping host.",
                )
            }
        }
    }

    fun stopPing() {
        pingJob?.cancel()
        _pingState.value = _pingState.value.copy(isRunning = false)
    }

    fun startLivePing() {
        if (livePingJob?.isActive == true) return
        _isLivePingRunning.value = true
        appendEvent("Live Ping", "Started live ping (${_livePingInterval.value.label})")
        livePingJob = viewModelScope.launch {
            try {
                while (isActive) {
                    val snapshotTargets = _livePingTargets.value
                    val isOffline = systemService.liveConnectivity.value.internetStatus == InternetStatus.OFFLINE

                    val updates = coroutineScope {
                        snapshotTargets.map { target ->
                            async {
                                val host = target.hostOrIp
                                when {
                                    host.isNullOrBlank() -> target.id to TargetProbeOutcome(
                                        rttMs = null,
                                        methodLabel = null,
                                        status = LivePingStatus.UNAVAILABLE,
                                        detail = "Unavailable",
                                        appendToHistory = false,
                                    )
                                    isOffline && target.id != TARGET_ID_GATEWAY -> target.id to TargetProbeOutcome(
                                        rttMs = null,
                                        methodLabel = null,
                                        status = LivePingStatus.UNAVAILABLE,
                                        detail = "Offline",
                                        appendToHistory = false,
                                    )
                                    else -> {
                                        val sample = activeDiagnostics.probeSingleLiveTarget(host)
                                        val status = classifyLivePingStatus(sample.reached, sample.rttMs)
                                        val detail = if (sample.reached && sample.rttMs != null) {
                                            "${"%.1f".format(sample.rttMs)} ms (${sample.method})"
                                        } else {
                                            sample.detail
                                        }
                                        target.id to TargetProbeOutcome(
                                            rttMs = sample.rttMs,
                                            methodLabel = sample.method,
                                            status = status,
                                            detail = detail,
                                            appendToHistory = true,
                                        )
                                    }
                                }
                            }
                        }.awaitAll().toMap()
                    }

                    _livePingTargets.update { currentList ->
                        currentList.map { target ->
                            val outcome = updates[target.id] ?: return@map target
                            val updatedHistory = if (outcome.appendToHistory) {
                                (target.historyMs + outcome.rttMs).takeLast(16)
                            } else {
                                target.historyMs
                            }
                            target.copy(
                                latestRttMs = outcome.rttMs,
                                methodLabel = outcome.methodLabel,
                                status = outcome.status,
                                statusDetail = outcome.detail,
                                historyMs = updatedHistory,
                            )
                        }
                    }

                    delay(_livePingInterval.value.seconds * 1000L)
                }
            } finally {
                _isLivePingRunning.value = false
            }
        }
    }

    fun stopLivePing() {
        if (livePingJob?.isActive == true) {
            appendEvent("Live Ping", "Paused live ping monitor")
        }
        livePingJob?.cancel()
        livePingJob = null
        _isLivePingRunning.value = false
    }

    fun setLivePingInterval(interval: LivePingInterval) {
        _livePingInterval.value = interval
    }

    fun toggleLivePingEdit() {
        _livePingEditing.update { !it }
    }

    fun addCustomPingTarget(rawName: String, rawHost: String): String? {
        val cleanHost = InputValidators.sanitizeHost(rawHost)
            ?: return "Enter a valid IP address or hostname (e.g., 1.1.1.1 or example.com)."
        val cleanName = rawName.trim().ifBlank { cleanHost }.take(28)
        val duplicate = _livePingTargets.value.any {
            it.hostOrIp.equals(cleanHost, ignoreCase = true)
        }
        if (duplicate) {
            return "Target $cleanHost is already in the monitoring list."
        }
        val newTarget = LivePingTarget(
            id = "custom_${System.currentTimeMillis()}",
            name = cleanName,
            hostOrIp = cleanHost,
            isDynamicSystemTarget = false,
            isCustom = true,
            status = LivePingStatus.UNTESTED,
            statusDetail = "Not tested",
        )
        _livePingTargets.update { it + newTarget }
        appendEvent("Live Ping", "Added target $cleanName ($cleanHost)")
        return null
    }

    fun removePingTarget(targetId: String) {
        if (!targetId.startsWith("custom_")) {
            removedDefaultTargetIds.update { it + targetId }
        }
        _livePingTargets.update { current -> current.filterNot { it.id == targetId } }
    }

    fun restoreDefaultPingTargets() {
        removedDefaultTargetIds.value = emptySet()
        val conn = systemService.liveConnectivity.value
        val isp = _ispInfo.value
        val customs = _livePingTargets.value.filter { it.isCustom }
        val defaults = buildDefaultLivePingTargets(conn, isp, emptySet())
        val existingById = _livePingTargets.value.associateBy { it.id }
        _livePingTargets.value = defaults.map { def ->
            existingById[def.id]?.takeIf { it.hostOrIp == def.hostOrIp } ?: def
        } + customs
    }

    fun submitLocalIspReport(ispName: String, category: String, description: String) {
        val cleanDesc = description.trim()
        if (cleanDesc.isBlank()) return
        val cleanIsp = ispName.trim().ifBlank { "Current ISP" }
        viewModelScope.launch {
            preferencesRepository.addLocalIspIssueReport(
                IspIssueReportEntry(
                    id = System.currentTimeMillis(),
                    ispName = cleanIsp,
                    category = category.trim().ifBlank { "Connectivity Issue" },
                    description = cleanDesc,
                    createdAtEpochMs = System.currentTimeMillis(),
                )
            )
            appendEvent("ISP Report", "Saved local note for $cleanIsp ($category)")
        }
    }

    fun runDnsLookup(rawDomain: String) {
        viewModelScope.launch {
            _dnsState.value = DnsLookupState(
                domain = rawDomain.trim(),
                isLoading = true,
                statusLabel = "Resolving...",
            )
            val result = activeDiagnostics.lookupDns(rawDomain)
            _dnsState.value = result
            appendEvent("DNS", "DNS lookup ${result.domain}: ${result.statusLabel}")
        }
    }

    fun startTraceroute(rawHost: String) {
        tracerouteJob?.cancel()
        _tracerouteState.value = TracerouteState(
            targetHost = rawHost.trim(),
            isRunning = true,
        )
        tracerouteJob = viewModelScope.launch {
            try {
                activeDiagnostics.runTracerouteStream(rawHost).collect { hop ->
                    val current = _tracerouteState.value
                    val note = if (hop.note?.contains("restricted", ignoreCase = true) == true) {
                        "Android kernel/SELinux restricts raw ICMP TTL error packets on non-rooted devices; hops may display as timed out (*)."
                    } else {
                        current.limitationNote
                    }
                    _tracerouteState.value = current.copy(
                        hops = current.hops + hop,
                        limitationNote = note,
                    )
                }
                _tracerouteState.value = _tracerouteState.value.copy(isRunning = false)
                appendEvent("Traceroute", "Finished trace to ${rawHost.trim()}")
            } catch (e: Exception) {
                _tracerouteState.value = _tracerouteState.value.copy(
                    isRunning = false,
                    errorMessage = e.message ?: "Traceroute failed.",
                )
            }
        }
    }

    fun stopTraceroute() {
        tracerouteJob?.cancel()
        _tracerouteState.value = _tracerouteState.value.copy(isRunning = false)
    }

    fun selectSpeedServer(server: SpeedTestServer) {
        if (_speedTestState.value.phase in setOf(
                SpeedTestPhase.LATENCY,
                SpeedTestPhase.DOWNLOAD,
                SpeedTestPhase.UPLOAD,
            )
        ) return
        _speedTestState.value = SpeedTestState(selectedServer = server)
    }

    fun startSpeedTest() {
        speedJob?.cancel()
        val server = _speedTestState.value.selectedServer
        if (systemService.liveConnectivity.value.internetStatus == InternetStatus.OFFLINE) {
            _speedTestState.value = SpeedTestState(
                selectedServer = server,
                phase = SpeedTestPhase.UNAVAILABLE,
                statusMessage = "Speed test unavailable while offline.",
            )
            return
        }
        speedJob = viewModelScope.launch {
            activeDiagnostics.runSpeedTestStream(server).collect { state ->
                _speedTestState.value = state
            }
            val finalState = _speedTestState.value
            if (finalState.downloadMbps != null) {
                appendEvent(
                    "Speed Test",
                    "Down ${"%.1f".format(finalState.downloadMbps)} Mbps • Ping ${finalState.pingMs?.let { "%.0f ms".format(it) } ?: "—"}",
                )
            }
        }
    }

    fun stopSpeedTest() {
        speedJob?.cancel()
        val server = _speedTestState.value.selectedServer
        _speedTestState.value = SpeedTestState(
            selectedServer = server,
            statusMessage = "Speed test stopped.",
        )
    }

    fun probeGateway() {
        viewModelScope.launch {
            systemService.refreshAllLocalState()
            val gwIp = systemService.liveConnectivity.value.gatewayIp
            val result = activeDiagnostics.measureGatewayLatency(gwIp)
            _gatewayLatency.value = result
        }
    }

    fun setAutoScanOnOpen(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setAutoScanOnOpen(enabled) }
    }

    fun setEnableNetworkAlerts(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setEnableNetworkAlerts(enabled) }
    }

    fun setShowDiagnosticNotes(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setShowDiagnosticNotes(enabled) }
    }

    private fun syncDynamicLivePingTargets(
        connectivity: LiveConnectivitySnapshot,
        ispInfo: IspInfoSnapshot,
        removedIds: Set<String>,
    ) {
        _livePingTargets.update { current ->
            val currentById = current.associateBy { it.id }
            val defaults = buildDefaultLivePingTargets(connectivity, ispInfo, removedIds).map { fresh ->
                val existing = currentById[fresh.id]
                when {
                    existing == null -> fresh
                    existing.hostOrIp == fresh.hostOrIp -> existing
                    else -> fresh
                }
            }
            val customs = current.filter { it.isCustom }
            defaults + customs
        }
    }

    private fun appendEvent(category: String, summary: String) {
        eventCounter++
        val item = TrackerEvent(
            id = eventCounter,
            timestampMs = System.currentTimeMillis(),
            category = category,
            summary = summary,
        )
        _trackerEvents.value = (listOf(item) + _trackerEvents.value).take(25)
    }

    override fun onCleared() {
        super.onCleared()
        stopLivePing()
        systemService.stopMonitoring()
    }

    private data class TargetProbeOutcome(
        val rttMs: Double?,
        val methodLabel: String?,
        val status: LivePingStatus,
        val detail: String,
        val appendToHistory: Boolean,
    )

    private data class BaseSnapshotBundle(
        val connectivity: LiveConnectivitySnapshot,
        val wifiConnection: WifiConnectionSnapshot,
        val wifiScanState: WifiScanState,
        val ispInfo: IspInfoSnapshot,
        val gatewayLatency: GatewayLatencyResult,
    )

    private data class ActiveToolsBundle(
        val pingState: PingSessionState,
        val dnsState: DnsLookupState,
        val tracerouteState: TracerouteState,
        val speedTestState: SpeedTestState,
        val trackerEvents: List<TrackerEvent>,
    )

    private data class PersistenceBundle(
        val preferences: UserPreferences,
        val latestSavedReport: SavedNetworkReport?,
        val localIspReports: List<IspIssueReportEntry>,
    )

    private data class LivePingBundle(
        val targets: List<LivePingTarget>,
        val interval: LivePingInterval,
        val isRunning: Boolean,
        val isEditing: Boolean,
    )

    private data class SystemMetaBundle(
        val deviceInfo: DeviceInfoSnapshot,
        val isScanningAll: Boolean,
        val persistence: PersistenceBundle,
        val livePing: LivePingBundle,
    )

    companion object {
        const val TARGET_ID_GATEWAY = "default_gateway"
        const val TARGET_ID_DNS = "default_dns"
        const val TARGET_ID_PUBLIC_IP = "default_public_ip"

        fun classifyLivePingStatus(reached: Boolean, rttMs: Double?): LivePingStatus = when {
            !reached || rttMs == null -> LivePingStatus.HIGH_OR_LOSS
            rttMs <= 60.0 -> LivePingStatus.GOOD
            rttMs <= 150.0 -> LivePingStatus.ELEVATED
            else -> LivePingStatus.HIGH_OR_LOSS
        }

        fun buildDefaultLivePingTargets(
            connectivity: LiveConnectivitySnapshot,
            ispInfo: IspInfoSnapshot,
            removedIds: Set<String>,
        ): List<LivePingTarget> {
            val gwIp = connectivity.gatewayIp
            val dnsIp = connectivity.dnsServers.firstOrNull()
            val pubIp = ispInfo.publicIp

            fun dynamicTarget(id: String, name: String, ip: String?): LivePingTarget = LivePingTarget(
                id = id,
                name = name,
                hostOrIp = ip,
                isDynamicSystemTarget = true,
                status = if (ip.isNullOrBlank()) LivePingStatus.UNAVAILABLE else LivePingStatus.UNTESTED,
                statusDetail = if (ip.isNullOrBlank()) "Unavailable" else "Not tested",
            )

            fun staticTarget(id: String, name: String, host: String): LivePingTarget = LivePingTarget(
                id = id,
                name = name,
                hostOrIp = host,
                isDynamicSystemTarget = false,
                status = LivePingStatus.UNTESTED,
                statusDetail = "Not tested",
            )

            return listOf(
                dynamicTarget(TARGET_ID_GATEWAY, "Router Gateway", gwIp),
                dynamicTarget(TARGET_ID_DNS, "DNS Server", dnsIp),
                staticTarget("default_cloudflare", "Cloudflare", "1.1.1.1"),
                staticTarget("default_google", "Google", "google.com"),
                staticTarget("default_youtube", "YouTube", "youtube.com"),
                staticTarget("default_imo", "imo", "imo.im"),
                staticTarget("default_tiktok", "TikTok", "tiktok.com"),
                staticTarget("default_facebook", "Facebook", "facebook.com"),
                staticTarget("default_google_dns", "Google DNS", "8.8.8.8"),
                dynamicTarget(TARGET_ID_PUBLIC_IP, "Public IP", pubIp),
            ).filterNot { it.id in removedIds }
        }
    }
}
