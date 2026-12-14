package com.example.domain.model

enum class InternetStatus(val label: String) {
    CONNECTED("Connected"),
    UNVALIDATED("Limited / Captive"),
    OFFLINE("Offline"),
}

enum class NetworkTransport(val label: String) {
    WIFI("Wi-Fi"),
    MOBILE_DATA("Mobile Data"),
    ETHERNET("Ethernet"),
    VPN("VPN"),
    OTHER("Other"),
    NONE("Disconnected"),
}

enum class DnsVerificationStatus(val label: String) {
    NOT_CHECKED("Not checked"),
    VERIFIED("Verified"),
    FAILED("Failed"),
}

data class LiveConnectivitySnapshot(
    val internetStatus: InternetStatus = InternetStatus.OFFLINE,
    val transport: NetworkTransport = NetworkTransport.NONE,
    val isMetered: Boolean? = null,
    val localIp: String? = null,
    val gatewayIp: String? = null,
    val dnsServers: List<String> = emptyList(),
    val dnsVerificationStatus: DnsVerificationStatus = DnsVerificationStatus.NOT_CHECKED,
    val interfaceName: String? = null,
    val lastCheckedEpochMs: Long = 0L,
)

enum class WifiBand(val label: String) {
    BAND_2_4_GHZ("2.4 GHz"),
    BAND_5_GHZ("5 GHz"),
    BAND_6_GHZ("6 GHz"),
    UNKNOWN("Unavailable"),
}

enum class WifiSignalQuality(val label: String) {
    EXCELLENT("Excellent"),
    GOOD("Good"),
    FAIR("Fair"),
    WEAK("Weak"),
    UNAVAILABLE("Unavailable"),
}

data class WifiConnectionSnapshot(
    val isWifiActive: Boolean = false,
    val ssid: String? = null,
    val bssid: String? = null,
    val rssiDbm: Int? = null,
    val linkSpeedMbps: Int? = null,
    val frequencyMhz: Int? = null,
    val channel: Int? = null,
    val bandLabel: String? = null,
    val securityType: String? = null,
    val wifiStandardLabel: String? = null,
    val hasLocationPermission: Boolean = false,
    val isLocationEnabled: Boolean = true,
    val statusNote: String = "Unavailable",
)

data class NearbyWifiAp(
    val ssid: String,
    val bssid: String,
    val rssiDbm: Int,
    val frequencyMhz: Int,
    val channel: Int?,
    val capabilities: String,
    val isHidden: Boolean,
    val band: WifiBand = WifiBand.UNKNOWN,
    val channelWidthMhz: Int? = null,
    val securityLabel: String = capabilities,
)

sealed interface WifiScanState {
    data object Idle : WifiScanState
    data object PermissionRequired : WifiScanState
    data object LocationDisabled : WifiScanState
    data object Scanning : WifiScanState
    data class Success(
        val accessPoints: List<NearbyWifiAp>,
        val scannedAtEpochMs: Long,
        val osThrottledNotice: String? = null,
        val isThrottled: Boolean = false,
        val is6GHzSupported: Boolean = false,
    ) : WifiScanState
    data class Failed(val reason: String) : WifiScanState
    data class Unavailable(val reason: String) : WifiScanState
}

data class IspInfoSnapshot(
    val publicIp: String? = null,
    val ispName: String? = null,
    val asn: String? = null,
    val organization: String? = null,
    val approximateLocation: String? = null,
    val responseLatencyMs: Long? = null,
    val isVerified: Boolean = false,
    val connectionType: String = "Disconnected",
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val detectedAtEpochMs: Long? = null,
)

data class DeviceInfoSnapshot(
    val deviceModel: String = "",
    val androidVersion: String = "",
    val sdkInt: Int = 0,
    val totalRamBytes: Long? = null,
    val availableRamBytes: Long? = null,
    val totalStorageBytes: Long? = null,
    val availableStorageBytes: Long? = null,
    val cpuUsagePercent: Int? = null,
    val cpuStatusNote: String = "Unavailable",
    val activeInterface: String? = null,
)

data class GatewayLatencyResult(
    val gatewayIp: String? = null,
    val latencyMs: Double? = null,
    val method: String? = null,
    val statusLabel: String = "Unavailable",
    val measuredAtEpochMs: Long? = null,
)

data class NetworkHealthSummary(
    val isSufficientData: Boolean = false,
    val title: String = "Insufficient network data",
    val detail: String = "Run a network scan or connect to an active link to compute health from real metrics.",
    val measuredMetricsCount: Int = 0,
    val healthLevel: HealthLevel = HealthLevel.INSUFFICIENT,
)

enum class HealthLevel {
    GOOD,
    FAIR,
    POOR,
    INSUFFICIENT,
}

data class SavedNetworkReport(
    val savedAtEpochMs: Long,
    val connectionSummary: String,
    val transportLabel: String,
    val ispName: String?,
    val publicIp: String?,
    val gatewayIp: String?,
    val gatewayLatencyMs: Double?,
    val dnsServer: String?,
    val dnsStatus: String,
    val wifiRssiDbm: Int?,
    val wifiLinkSpeedMbps: Int?,
)

enum class LivePingInterval(val seconds: Int, val label: String) {
    ONE_SEC(1, "1 second"),
    FIVE_SEC(5, "5 seconds"),
    TEN_SEC(10, "10 seconds"),
    THIRTY_SEC(30, "30 seconds"),
}

enum class LivePingStatus {
    UNTESTED,
    UNAVAILABLE,
    GOOD,
    ELEVATED,
    HIGH_OR_LOSS,
}

data class LivePingTarget(
    val id: String,
    val name: String,
    val hostOrIp: String?,
    val isDynamicSystemTarget: Boolean = false,
    val isCustom: Boolean = false,
    val latestRttMs: Double? = null,
    val methodLabel: String? = null,
    val status: LivePingStatus = LivePingStatus.UNTESTED,
    val statusDetail: String = "Not tested",
    val historyMs: List<Double?> = emptyList(),
)

data class IspIssueReportEntry(
    val id: Long,
    val ispName: String,
    val category: String,
    val description: String,
    val createdAtEpochMs: Long,
)

data class PingSample(
    val sequence: Int,
    val rttMs: Double?,
    val method: String,
    val reached: Boolean,
    val detail: String,
)

data class PingSessionState(
    val targetHost: String = "",
    val isRunning: Boolean = false,
    val samples: List<PingSample> = emptyList(),
    val methodLabel: String? = null,
    val errorMessage: String? = null,
) {
    val sentCount: Int get() = samples.size
    val receivedCount: Int get() = samples.count { it.reached }
    val packetLossPercent: Int
        get() = if (samples.isEmpty()) 0 else (((sentCount - receivedCount) * 100.0) / sentCount).toInt()
    val minLatencyMs: Double? get() = samples.mapNotNull { it.rttMs }.minOrNull()
    val maxLatencyMs: Double? get() = samples.mapNotNull { it.rttMs }.maxOrNull()
    val avgLatencyMs: Double?
        get() {
            val valid = samples.mapNotNull { it.rttMs }
            return if (valid.isEmpty()) null else valid.average()
        }
}

data class DnsRecordItem(
    val type: String,
    val value: String,
    val ttlSeconds: Long? = null,
)

data class DnsLookupState(
    val domain: String = "",
    val isLoading: Boolean = false,
    val statusLabel: String = "Ready",
    val responseTimeMs: Long? = null,
    val records: List<DnsRecordItem> = emptyList(),
    val errorMessage: String? = null,
)

data class TracerouteHop(
    val ttl: Int,
    val address: String?,
    val rttMs: Double?,
    val timedOut: Boolean,
    val note: String? = null,
)

data class TracerouteState(
    val targetHost: String = "",
    val isRunning: Boolean = false,
    val hops: List<TracerouteHop> = emptyList(),
    val limitationNote: String? = null,
    val errorMessage: String? = null,
)

data class SpeedTestServer(
    val id: String,
    val label: String,
    val hostHint: String,
    val downloadUrl: String,
    val uploadUrl: String?,
)

enum class SpeedTestPhase(val label: String) {
    IDLE("Ready"),
    LATENCY("Measuring Latency"),
    DOWNLOAD("Testing Download"),
    UPLOAD("Testing Upload"),
    COMPLETED("Completed"),
    UNAVAILABLE("Unavailable"),
}

data class SpeedTestState(
    val selectedServer: SpeedTestServer,
    val phase: SpeedTestPhase = SpeedTestPhase.IDLE,
    val downloadMbps: Double? = null,
    val uploadMbps: Double? = null,
    val pingMs: Double? = null,
    val jitterMs: Double? = null,
    val bytesTransferred: Long = 0L,
    val progress: Float = 0f,
    val statusMessage: String = "Tap Start Speed Test to measure live throughput.",
)

data class TrackerEvent(
    val id: Long,
    val timestampMs: Long,
    val category: String,
    val summary: String,
)

data class UserPreferences(
    val autoScanOnOpen: Boolean = true,
    val enableNetworkAlerts: Boolean = false,
    val showDiagnosticNotes: Boolean = true,
    val wifiPermissionAsked: Boolean = false,
    val notificationPermissionAsked: Boolean = false,
)
