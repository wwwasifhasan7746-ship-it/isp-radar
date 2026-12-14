package com.example.ui.viewmodel

import android.app.Activity
import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppServices
import com.example.data.network.ActiveDiagnosticsService
import com.example.data.network.ThroughputInterval
import com.example.data.network.WifiCallingSupport
import com.example.data.network.WifiCallingSupportState
import com.example.data.network.WifiLatencyMonitor
import com.example.data.network.WifiLatencyMonitorState
import com.example.data.network.WifiScanRepository
import com.example.data.network.WifiSignalMonitor
import com.example.data.network.WifiSignalMonitorState
import com.example.data.network.WifiThroughputMonitor
import com.example.data.network.WifiThroughputMonitorState
import com.example.data.preferences.PreferencesRepository
import com.example.domain.analyzer.BandChannelAnalysis
import com.example.domain.analyzer.WifiChannelAnalyzer
import com.example.domain.model.LiveConnectivitySnapshot
import com.example.domain.model.UserPreferences
import com.example.domain.model.WifiBand
import com.example.domain.model.WifiConnectionSnapshot
import com.example.domain.model.WifiScanState
import com.example.permissions.AndroidPermissionManager
import com.example.permissions.FeaturePermissionStatus
import com.example.permissions.PermissionFeature
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class WifiAnalyzerUiState(
    val connectivity: LiveConnectivitySnapshot = LiveConnectivitySnapshot(),
    val wifiConnection: WifiConnectionSnapshot = WifiConnectionSnapshot(),
    val wifiScanState: WifiScanState = WifiScanState.Idle,
    val selectedBand: WifiBand = WifiBand.BAND_2_4_GHZ,
    val is6GHzSupported: Boolean = false,
    val channelAnalysis: BandChannelAnalysis = WifiChannelAnalyzer.analyzeBand(
        band = WifiBand.BAND_2_4_GHZ,
        allAccessPoints = emptyList(),
        is6GHzSupported = false,
    ),
    val signalMonitor: WifiSignalMonitorState = WifiSignalMonitorState(),
    val throughputMonitor: WifiThroughputMonitorState = WifiThroughputMonitorState(),
    val latencyMonitor: WifiLatencyMonitorState = WifiLatencyMonitorState(),
    val wifiCalling: WifiCallingSupportState = WifiCallingSupportState(),
    val detailsExpanded: Boolean = false,
    val congestionExpanded: Boolean = false,
    val wifiPermissionAsked: Boolean = false,
    val permissionRevision: Int = 0,
)

class WifiAnalyzerViewModel(application: Application) : AndroidViewModel(application) {

    private val services = AppServices.get(application)
    val permissionManager: AndroidPermissionManager = services.permissionManager
    private val preferencesRepository: PreferencesRepository = services.preferencesRepository
    private val wifiScanRepository: WifiScanRepository = services.wifiScanRepository
    private val activeDiagnostics: ActiveDiagnosticsService = services.activeDiagnostics

    private val signalMonitor = WifiSignalMonitor(wifiScanRepository)
    private val throughputMonitor = WifiThroughputMonitor(wifiScanRepository)
    private val latencyMonitor = WifiLatencyMonitor(wifiScanRepository) { host ->
        activeDiagnostics.probeSingleLiveTarget(host)
    }

    private val _selectedBand = MutableStateFlow(WifiBand.BAND_2_4_GHZ)
    private val _detailsExpanded = MutableStateFlow(false)
    private val _congestionExpanded = MutableStateFlow(false)
    private val _wifiCalling = MutableStateFlow(WifiCallingSupport.checkSupport(application))
    private val _permissionRevision = MutableStateFlow(0)
    private var hasUserSelectedBand = false

    private val uiFlagsFlow = combine(
        _selectedBand,
        _detailsExpanded,
        _congestionExpanded,
        preferencesRepository.preferences.onStart { emit(UserPreferences()) },
        _permissionRevision,
    ) { band, detailsExpanded, congestionExpanded, prefs, rev ->
        UiFlagsBundle(
            band = band,
            detailsExpanded = detailsExpanded,
            congestionExpanded = congestionExpanded,
            wifiPermissionAsked = prefs.wifiPermissionAsked,
            permissionRevision = rev,
        )
    }

    private val monitorsFlow = combine(
        signalMonitor.state,
        throughputMonitor.state,
        latencyMonitor.state,
        _wifiCalling,
    ) { signal, throughput, latency, calling ->
        MonitorsBundle(signal, throughput, latency, calling)
    }

    val uiState: StateFlow<WifiAnalyzerUiState> = combine(
        wifiScanRepository.liveConnectivity,
        wifiScanRepository.wifiConnection,
        wifiScanRepository.wifiScanState,
        monitorsFlow,
        uiFlagsFlow,
    ) { conn, wifi, scanState, monitors, flags ->
        val is6Ghz = wifiScanRepository.is6GHzSupported() ||
            (scanState is WifiScanState.Success && scanState.is6GHzSupported)

        val effectiveBand = if (!hasUserSelectedBand && wifi.isWifiActive && wifi.frequencyMhz != null) {
            when (wifi.frequencyMhz) {
                in 2400..2500 -> WifiBand.BAND_2_4_GHZ
                in 4900..5900 -> WifiBand.BAND_5_GHZ
                in 5925..7125 -> if (is6Ghz) WifiBand.BAND_6_GHZ else WifiBand.BAND_5_GHZ
                else -> flags.band
            }
        } else {
            flags.band
        }

        val scanAps = (scanState as? WifiScanState.Success)?.accessPoints.orEmpty()
        val analysis = WifiChannelAnalyzer.analyzeBand(
            band = effectiveBand,
            allAccessPoints = scanAps,
            is6GHzSupported = is6Ghz,
            connectedBssid = wifi.bssid,
        )

        WifiAnalyzerUiState(
            connectivity = conn,
            wifiConnection = wifi,
            wifiScanState = scanState,
            selectedBand = effectiveBand,
            is6GHzSupported = is6Ghz,
            channelAnalysis = analysis,
            signalMonitor = monitors.signal,
            throughputMonitor = monitors.throughput,
            latencyMonitor = monitors.latency,
            wifiCalling = monitors.wifiCalling,
            detailsExpanded = flags.detailsExpanded,
            congestionExpanded = flags.congestionExpanded,
            wifiPermissionAsked = flags.wifiPermissionAsked,
            permissionRevision = flags.permissionRevision,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = WifiAnalyzerUiState(
            connectivity = wifiScanRepository.liveConnectivity.value,
            wifiConnection = wifiScanRepository.wifiConnection.value,
            wifiScanState = wifiScanRepository.wifiScanState.value,
            is6GHzSupported = wifiScanRepository.is6GHzSupported(),
            throughputMonitor = throughputMonitor.state.value,
            latencyMonitor = latencyMonitor.state.value,
            wifiCalling = _wifiCalling.value,
        ),
    )

    fun refreshLocalState() {
        wifiScanRepository.refreshConnectionInfo()
        throughputMonitor.refreshConnectivityMetadata()
        latencyMonitor.syncTargetsWithConnectivity(wifiScanRepository.liveConnectivity.value)
        _wifiCalling.value = WifiCallingSupport.checkSupport(getApplication())
        _permissionRevision.update { it + 1 }

        if (permissionManager.isFeatureGranted(PermissionFeature.WIFI_SCAN_AND_SSID)) {
            viewModelScope.launch {
                preferencesRepository.setWifiPermissionAsked(false)
            }
        }
    }

    fun scanNearbyWifi() {
        viewModelScope.launch {
            wifiScanRepository.scanNearbyWifi()
        }
    }

    fun selectBand(band: WifiBand) {
        hasUserSelectedBand = true
        _selectedBand.value = band
    }

    fun toggleDetailsExpanded() {
        _detailsExpanded.update { !it }
    }

    fun toggleCongestionExpanded() {
        _congestionExpanded.update { !it }
    }

    fun startSignalMonitor() {
        signalMonitor.start(viewModelScope)
    }

    fun stopSignalMonitor() {
        signalMonitor.stop()
    }

    fun clearSignalHistory() {
        signalMonitor.clearHistory()
    }

    fun startThroughputMonitor() {
        throughputMonitor.start(viewModelScope)
    }

    fun stopThroughputMonitor() {
        throughputMonitor.stop()
    }

    fun clearThroughputHistory() {
        throughputMonitor.clearHistory()
    }

    fun setThroughputInterval(interval: ThroughputInterval) {
        throughputMonitor.setInterval(interval)
    }

    fun startLatencyMonitor() {
        latencyMonitor.start(viewModelScope)
    }

    fun stopLatencyMonitor() {
        latencyMonitor.stop()
    }

    fun clearLatencyHistory() {
        latencyMonitor.clearHistory()
    }

    fun stopAllMonitors() {
        signalMonitor.stop()
        throughputMonitor.stop()
        latencyMonitor.stop()
    }

    fun openWifiCallingSettings(context: Context): Boolean {
        val current = WifiCallingSupport.checkSupport(context)
        _wifiCalling.value = current
        return WifiCallingSupport.openWifiCallingSettings(context, current)
    }

    fun evaluatePermission(activity: Activity?): FeaturePermissionStatus =
        permissionManager.evaluateFeature(
            feature = PermissionFeature.WIFI_SCAN_AND_SSID,
            activity = activity,
            alreadyAskedBefore = uiState.value.wifiPermissionAsked,
        )

    fun onPermissionOutcome() {
        viewModelScope.launch {
            val granted = permissionManager.isFeatureGranted(PermissionFeature.WIFI_SCAN_AND_SSID)
            preferencesRepository.setWifiPermissionAsked(!granted)
            wifiScanRepository.refreshConnectionInfo()
            _permissionRevision.update { it + 1 }
            if (granted) {
                wifiScanRepository.scanNearbyWifi()
            }
        }
    }

    fun openAppSettings(context: Context) {
        permissionManager.openAppSettings(context)
    }

    fun openLocationSettings(context: Context) {
        permissionManager.openLocationSettings(context)
    }

    override fun onCleared() {
        super.onCleared()
        stopAllMonitors()
    }

    private data class UiFlagsBundle(
        val band: WifiBand,
        val detailsExpanded: Boolean,
        val congestionExpanded: Boolean,
        val wifiPermissionAsked: Boolean,
        val permissionRevision: Int,
    )

    private data class MonitorsBundle(
        val signal: WifiSignalMonitorState,
        val throughput: WifiThroughputMonitorState,
        val latency: WifiLatencyMonitorState,
        val wifiCalling: WifiCallingSupportState,
    )
}
