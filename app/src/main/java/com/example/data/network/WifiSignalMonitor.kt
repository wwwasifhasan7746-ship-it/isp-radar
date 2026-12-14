package com.example.data.network

import com.example.domain.analyzer.WifiChannelAnalyzer
import com.example.domain.model.WifiSignalQuality
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class WifiSignalSample(
    val timestampMs: Long,
    val rssiDbm: Int?,
)

data class WifiSignalMonitorState(
    val isMonitoring: Boolean = false,
    val currentRssiDbm: Int? = null,
    val quality: WifiSignalQuality = WifiSignalQuality.UNAVAILABLE,
    val history: List<WifiSignalSample> = emptyList(),
    val statusNote: String = "Tap Start Monitor to record live RSSI measurements.",
)

class WifiSignalMonitor(
    private val wifiScanRepository: WifiScanRepository,
) {
    private val _state = MutableStateFlow(WifiSignalMonitorState())
    val state: StateFlow<WifiSignalMonitorState> = _state.asStateFlow()

    private var monitorJob: Job? = null

    fun start(scope: CoroutineScope, intervalMs: Long = 1_500L) {
        if (monitorJob?.isActive == true) return
        _state.value = _state.value.copy(
            isMonitoring = true,
            statusNote = "Sampling connected Wi-Fi RSSI every ${"%.1f".format(intervalMs / 1000.0)}s...",
        )
        monitorJob = scope.launch {
            try {
                while (isActive) {
                    wifiScanRepository.refreshConnectionInfo()
                    val wifi = wifiScanRepository.wifiConnection.value
                    val rssi = if (wifi.isWifiActive) wifi.rssiDbm else null
                    val quality = WifiChannelAnalyzer.classifySignalQuality(rssi)
                    val note = when {
                        !wifi.isWifiActive -> "Wi-Fi is disconnected — RSSI unavailable."
                        rssi == null -> "Connected, but Android did not return a valid RSSI reading."
                        else -> "Live RSSI: $rssi dBm (${quality.label})"
                    }
                    val nextHistory = (_state.value.history + WifiSignalSample(System.currentTimeMillis(), rssi))
                        .takeLast(30)
                    _state.value = WifiSignalMonitorState(
                        isMonitoring = true,
                        currentRssiDbm = rssi,
                        quality = quality,
                        history = nextHistory,
                        statusNote = note,
                    )
                    delay(intervalMs)
                }
            } finally {
                _state.value = _state.value.copy(isMonitoring = false)
            }
        }
    }

    fun stop() {
        monitorJob?.cancel()
        monitorJob = null
        val current = _state.value
        _state.value = current.copy(
            isMonitoring = false,
            statusNote = if (current.history.isEmpty()) {
                "Tap Start Monitor to record live RSSI measurements."
            } else {
                "Signal monitor paused (${current.history.size} real samples recorded)."
            },
        )
    }

    fun clearHistory() {
        val current = _state.value
        _state.value = current.copy(
            history = emptyList(),
            statusNote = if (current.isMonitoring) {
                "History cleared — sampling live RSSI..."
            } else {
                "Tap Start Monitor to record live RSSI measurements."
            },
        )
    }
}
