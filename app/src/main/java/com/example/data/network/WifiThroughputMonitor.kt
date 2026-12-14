package com.example.data.network

import android.net.TrafficStats
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class TrafficCounterReading(
    val rxBytes: Long,
    val txBytes: Long,
    val elapsedRealtimeMs: Long,
)

enum class ThroughputInterval(val intervalMs: Long, val label: String) {
    ONE_SEC(1_000L, "1s"),
    TWO_SEC(2_000L, "2s"),
    FIVE_SEC(5_000L, "5s"),
}

data class WifiThroughputSample(
    val timestampMs: Long,
    val downloadMbps: Double?,
    val uploadMbps: Double?,
)

data class WifiThroughputMonitorState(
    val isMonitoring: Boolean = false,
    val isSupported: Boolean = true,
    val interval: ThroughputInterval = ThroughputInterval.ONE_SEC,
    val downloadBytesPerSec: Double? = null,
    val uploadBytesPerSec: Double? = null,
    val downloadMbps: Double? = null,
    val uploadMbps: Double? = null,
    val activeInterfaceName: String? = null,
    val transportLabel: String = "Disconnected",
    val history: List<WifiThroughputSample> = emptyList(),
    val statusNote: String = "Tap Start Monitor to measure live OS traffic rates.",
    val scopeDisclosure: String = DEFAULT_SCOPE_DISCLOSURE,
) {
    companion object {
        const val DEFAULT_SCOPE_DISCLOSURE =
            "Measurement scope: Device-wide OS traffic via Android TrafficStats (all active interfaces combined; public APIs do not isolate Wi-Fi-only bytes without special usage-access permission)."
    }
}

fun interface TrafficStatsProvider {
    fun readTotalCounters(): TrafficCounterReading
}

object SystemTrafficStatsProvider : TrafficStatsProvider {
    override fun readTotalCounters(): TrafficCounterReading = TrafficCounterReading(
        rxBytes = TrafficStats.getTotalRxBytes(),
        txBytes = TrafficStats.getTotalTxBytes(),
        elapsedRealtimeMs = SystemClock.elapsedRealtime(),
    )
}

class WifiThroughputMonitor(
    private val wifiScanRepository: WifiScanRepository,
    private val statsProvider: TrafficStatsProvider = SystemTrafficStatsProvider,
) {
    private val _state = MutableStateFlow(
        WifiThroughputMonitorState(
            activeInterfaceName = wifiScanRepository.liveConnectivity.value.interfaceName,
            transportLabel = wifiScanRepository.liveConnectivity.value.transport.label,
        )
    )
    val state: StateFlow<WifiThroughputMonitorState> = _state.asStateFlow()

    private var monitorJob: Job? = null

    fun setInterval(interval: ThroughputInterval) {
        val wasRunning = monitorJob?.isActive == true
        _state.value = _state.value.copy(interval = interval)
        if (wasRunning && currentScope != null) {
            stop()
            currentScope?.let { start(it) }
        }
    }

    private var currentScope: CoroutineScope? = null

    fun start(scope: CoroutineScope) {
        if (monitorJob?.isActive == true) return
        currentScope = scope
        val conn = wifiScanRepository.liveConnectivity.value
        _state.value = _state.value.copy(
            isMonitoring = true,
            activeInterfaceName = conn.interfaceName,
            transportLabel = conn.transport.label,
            statusNote = "Establishing TrafficStats baseline (${_state.value.interval.label} interval)...",
        )

        monitorJob = scope.launch {
            try {
                var prev = statsProvider.readTotalCounters()
                if (prev.rxBytes == TrafficStats.UNSUPPORTED.toLong() ||
                    prev.txBytes == TrafficStats.UNSUPPORTED.toLong() ||
                    prev.rxBytes < 0L ||
                    prev.txBytes < 0L
                ) {
                    _state.value = _state.value.copy(
                        isMonitoring = false,
                        isSupported = false,
                        downloadBytesPerSec = null,
                        uploadBytesPerSec = null,
                        downloadMbps = null,
                        uploadMbps = null,
                        statusNote = "Unavailable — Android TrafficStats counters are unsupported on this device/kernel.",
                    )
                    return@launch
                }

                while (isActive) {
                    delay(_state.value.interval.intervalMs)
                    val current = statsProvider.readTotalCounters()
                    val latestConn = wifiScanRepository.liveConnectivity.value

                    if (current.rxBytes == TrafficStats.UNSUPPORTED.toLong() ||
                        current.txBytes == TrafficStats.UNSUPPORTED.toLong() ||
                        current.rxBytes < 0L ||
                        current.txBytes < 0L
                    ) {
                        _state.value = _state.value.copy(
                            isMonitoring = false,
                            isSupported = false,
                            downloadBytesPerSec = null,
                            uploadBytesPerSec = null,
                            downloadMbps = null,
                            uploadMbps = null,
                            activeInterfaceName = latestConn.interfaceName,
                            transportLabel = latestConn.transport.label,
                            statusNote = "Unavailable — Android TrafficStats returned UNSUPPORTED.",
                        )
                        return@launch
                    }

                    val elapsedMs = (current.elapsedRealtimeMs - prev.elapsedRealtimeMs).coerceAtLeast(1L)
                    val rxDelta = current.rxBytes - prev.rxBytes
                    val txDelta = current.txBytes - prev.txBytes
                    prev = current

                    if (rxDelta < 0L || txDelta < 0L) {
                        // Counter wrap/reset: skip invalid delta without fabricating
                        _state.value = _state.value.copy(
                            activeInterfaceName = latestConn.interfaceName,
                            transportLabel = latestConn.transport.label,
                            statusNote = "TrafficStats counter reset detected — waiting for next clean sample...",
                        )
                        continue
                    }

                    val elapsedSec = elapsedMs / 1000.0
                    val rxBps = rxDelta / elapsedSec
                    val txBps = txDelta / elapsedSec
                    val downMbps = (rxBps * 8.0) / 1_000_000.0
                    val upMbps = (txBps * 8.0) / 1_000_000.0

                    val sample = WifiThroughputSample(
                        timestampMs = System.currentTimeMillis(),
                        downloadMbps = downMbps,
                        uploadMbps = upMbps,
                    )
                    val nextHistory = (_state.value.history + sample).takeLast(30)

                    _state.value = _state.value.copy(
                        isMonitoring = true,
                        isSupported = true,
                        downloadBytesPerSec = rxBps,
                        uploadBytesPerSec = txBps,
                        downloadMbps = downMbps,
                        uploadMbps = upMbps,
                        activeInterfaceName = latestConn.interfaceName,
                        transportLabel = latestConn.transport.label,
                        history = nextHistory,
                        statusNote = "Live OS traffic sampled over ${"%.1f".format(elapsedSec)}s (${latestConn.interfaceName ?: latestConn.transport.label}).",
                    )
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
            statusNote = when {
                !current.isSupported -> current.statusNote
                current.history.isEmpty() -> "Tap Start Monitor to measure live OS traffic rates."
                else -> "Throughput monitor paused (${current.history.size} samples recorded)."
            },
        )
    }

    fun clearHistory() {
        val current = _state.value
        _state.value = current.copy(
            history = emptyList(),
            downloadBytesPerSec = if (current.isMonitoring) current.downloadBytesPerSec else null,
            uploadBytesPerSec = if (current.isMonitoring) current.uploadBytesPerSec else null,
            downloadMbps = if (current.isMonitoring) current.downloadMbps else null,
            uploadMbps = if (current.isMonitoring) current.uploadMbps else null,
            statusNote = if (current.isMonitoring) {
                "Throughput graph cleared — sampling live TrafficStats..."
            } else {
                "Tap Start Monitor to measure live OS traffic rates."
            },
        )
    }

    fun refreshConnectivityMetadata() {
        val conn = wifiScanRepository.liveConnectivity.value
        _state.value = _state.value.copy(
            activeInterfaceName = conn.interfaceName,
            transportLabel = conn.transport.label,
        )
    }
}
