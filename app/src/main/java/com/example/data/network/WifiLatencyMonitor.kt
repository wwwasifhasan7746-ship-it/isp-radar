package com.example.data.network

import com.example.domain.model.InternetStatus
import com.example.domain.model.LiveConnectivitySnapshot
import com.example.domain.model.PingSample
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class LatencyTargetStatus(val label: String) {
    UNTESTED("Untested"),
    GOOD("Good"),
    ELEVATED("Elevated"),
    HIGH("High"),
    TIMEOUT("Timeout"),
    UNAVAILABLE("Unavailable"),
}

data class WifiLatencyTargetItem(
    val id: String,
    val label: String,
    val hostOrIp: String?,
    val latestRttMs: Double? = null,
    val methodLabel: String? = null,
    val status: LatencyTargetStatus = LatencyTargetStatus.UNTESTED,
    val detail: String = "Not tested",
    val historyMs: List<Double?> = emptyList(),
)

data class WifiLatencyMonitorState(
    val isMonitoring: Boolean = false,
    val intervalMs: Long = 2_000L,
    val targets: List<WifiLatencyTargetItem> = emptyList(),
    val timestampsMs: List<Long> = emptyList(),
    val statusNote: String = "Tap Start Monitor to probe Router Gateway, DNS, Cloudflare & Google.",
)

fun interface LiveTargetProbe {
    suspend fun probe(host: String): PingSample
}

class WifiLatencyMonitor(
    private val wifiScanRepository: WifiScanRepository,
    private val probeFn: LiveTargetProbe,
) {
    private val _state = MutableStateFlow(
        WifiLatencyMonitorState(
            targets = buildInitialTargets(wifiScanRepository.liveConnectivity.value),
        )
    )
    val state: StateFlow<WifiLatencyMonitorState> = _state.asStateFlow()

    private var monitorJob: Job? = null

    fun syncTargetsWithConnectivity(connectivity: LiveConnectivitySnapshot) {
        val currentById = _state.value.targets.associateBy { it.id }
        val updated = buildInitialTargets(connectivity).map { fresh ->
            val prev = currentById[fresh.id]
            when {
                prev == null -> fresh
                prev.hostOrIp == fresh.hostOrIp -> prev
                else -> fresh.copy(historyMs = emptyList())
            }
        }
        _state.value = _state.value.copy(targets = updated)
    }

    fun start(scope: CoroutineScope, intervalMs: Long = 2_000L) {
        if (monitorJob?.isActive == true) return
        _state.value = _state.value.copy(
            isMonitoring = true,
            intervalMs = intervalMs,
            statusNote = "Probing latency targets every ${"%.0f".format(intervalMs / 1000.0)}s (ICMP preferred, TCP fallback)...",
        )

        monitorJob = scope.launch {
            try {
                while (isActive) {
                    wifiScanRepository.refreshConnectionInfo()
                    val conn = wifiScanRepository.liveConnectivity.value
                    syncTargetsWithConnectivity(conn)

                    val isOffline = conn.internetStatus == InternetStatus.OFFLINE
                    val currentTargets = _state.value.targets

                    val outcomes = coroutineScope {
                        currentTargets.map { target ->
                            async {
                                val host = target.hostOrIp
                                when {
                                    host.isNullOrBlank() -> target.id to ProbeOutcome(
                                        rttMs = null,
                                        methodLabel = null,
                                        status = LatencyTargetStatus.UNAVAILABLE,
                                        detail = "Unavailable",
                                        appendHistory = true,
                                    )
                                    isOffline && target.id != ID_GATEWAY -> target.id to ProbeOutcome(
                                        rttMs = null,
                                        methodLabel = null,
                                        status = LatencyTargetStatus.UNAVAILABLE,
                                        detail = "Offline (Unavailable)",
                                        appendHistory = true,
                                    )
                                    else -> {
                                        val sample = probeFn.probe(host)
                                        val status = classifyLatency(sample)
                                        val detail = if (sample.reached && sample.rttMs != null) {
                                            "${"%.1f".format(sample.rttMs)} ms • ${sample.method}"
                                        } else {
                                            "Timeout • ${sample.method}"
                                        }
                                        target.id to ProbeOutcome(
                                            rttMs = sample.rttMs,
                                            methodLabel = sample.method,
                                            status = status,
                                            detail = detail,
                                            appendHistory = true,
                                        )
                                    }
                                }
                            }
                        }.awaitAll().toMap()
                    }

                    val now = System.currentTimeMillis()
                    val nextTimestamps = (_state.value.timestampsMs + now).takeLast(20)
                    val nextTargets = currentTargets.map { target ->
                        val outcome = outcomes[target.id] ?: return@map target
                        val nextHistory = if (outcome.appendHistory) {
                            (target.historyMs + outcome.rttMs).takeLast(20)
                        } else {
                            target.historyMs
                        }
                        target.copy(
                            latestRttMs = outcome.rttMs,
                            methodLabel = outcome.methodLabel,
                            status = outcome.status,
                            detail = outcome.detail,
                            historyMs = nextHistory,
                        )
                    }

                    val reachableCount = nextTargets.count { it.latestRttMs != null }
                    _state.value = _state.value.copy(
                        isMonitoring = true,
                        targets = nextTargets,
                        timestampsMs = nextTimestamps,
                        statusNote = if (isOffline && reachableCount == 0) {
                            "Device offline — external targets unavailable."
                        } else {
                            "Last probe: $reachableCount/${nextTargets.size} targets reachable."
                        },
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
            statusNote = if (current.timestampsMs.isEmpty()) {
                "Tap Start Monitor to probe Router Gateway, DNS, Cloudflare & Google."
            } else {
                "Latency monitor paused (${current.timestampsMs.size} rounds recorded)."
            },
        )
    }

    fun clearHistory() {
        val current = _state.value
        _state.value = current.copy(
            timestampsMs = emptyList(),
            targets = current.targets.map { target ->
                target.copy(
                    latestRttMs = if (current.isMonitoring) target.latestRttMs else null,
                    methodLabel = if (current.isMonitoring) target.methodLabel else null,
                    status = if (target.hostOrIp.isNullOrBlank()) LatencyTargetStatus.UNAVAILABLE else LatencyTargetStatus.UNTESTED,
                    detail = if (target.hostOrIp.isNullOrBlank()) "Unavailable" else "Not tested",
                    historyMs = emptyList(),
                )
            },
            statusNote = if (current.isMonitoring) {
                "Latency history cleared — probing targets..."
            } else {
                "Tap Start Monitor to probe Router Gateway, DNS, Cloudflare & Google."
            },
        )
    }

    private data class ProbeOutcome(
        val rttMs: Double?,
        val methodLabel: String?,
        val status: LatencyTargetStatus,
        val detail: String,
        val appendHistory: Boolean,
    )

    companion object {
        const val ID_GATEWAY = "wifi_lat_gateway"
        const val ID_DNS = "wifi_lat_dns"
        const val ID_CLOUDFLARE = "wifi_lat_cloudflare"
        const val ID_GOOGLE = "wifi_lat_google"

        fun classifyLatency(sample: PingSample): LatencyTargetStatus = when {
            !sample.reached || sample.rttMs == null -> LatencyTargetStatus.TIMEOUT
            sample.rttMs <= 60.0 -> LatencyTargetStatus.GOOD
            sample.rttMs <= 150.0 -> LatencyTargetStatus.ELEVATED
            else -> LatencyTargetStatus.HIGH
        }

        fun buildInitialTargets(connectivity: LiveConnectivitySnapshot): List<WifiLatencyTargetItem> {
            val gwIp = connectivity.gatewayIp?.takeIf { it.isNotBlank() }
            val dnsIp = connectivity.dnsServers.firstOrNull()?.takeIf { it.isNotBlank() }

            return listOf(
                WifiLatencyTargetItem(
                    id = ID_GATEWAY,
                    label = "Router Gateway",
                    hostOrIp = gwIp,
                    status = if (gwIp == null) LatencyTargetStatus.UNAVAILABLE else LatencyTargetStatus.UNTESTED,
                    detail = if (gwIp == null) "Unavailable" else "Not tested",
                ),
                WifiLatencyTargetItem(
                    id = ID_DNS,
                    label = "DNS Server",
                    hostOrIp = dnsIp,
                    status = if (dnsIp == null) LatencyTargetStatus.UNAVAILABLE else LatencyTargetStatus.UNTESTED,
                    detail = if (dnsIp == null) "Unavailable" else "Not tested",
                ),
                WifiLatencyTargetItem(
                    id = ID_CLOUDFLARE,
                    label = "Cloudflare",
                    hostOrIp = "1.1.1.1",
                ),
                WifiLatencyTargetItem(
                    id = ID_GOOGLE,
                    label = "Google",
                    hostOrIp = "google.com",
                ),
            )
        }
    }
}
