package com.example.data.network

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.ScanResult
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import com.example.domain.model.DeviceInfoSnapshot
import com.example.domain.model.DnsVerificationStatus
import com.example.domain.model.GatewayLatencyResult
import com.example.domain.model.HealthLevel
import com.example.domain.model.InternetStatus
import com.example.domain.model.LiveConnectivitySnapshot
import com.example.domain.model.NearbyWifiAp
import com.example.domain.model.NetworkHealthSummary
import com.example.domain.model.NetworkTransport
import com.example.domain.model.WifiBand
import com.example.domain.model.WifiConnectionSnapshot
import com.example.domain.model.WifiScanState
import com.example.permissions.AndroidPermissionManager
import com.example.permissions.PermissionFeature
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.RandomAccessFile
import java.net.Inet4Address
import java.net.InetAddress

interface NetworkSystemService {
    val liveConnectivity: StateFlow<LiveConnectivitySnapshot>
    val wifiConnection: StateFlow<WifiConnectionSnapshot>
    fun startMonitoring()
    fun stopMonitoring()
    fun refreshAllLocalState()
    fun setDnsVerificationStatus(status: DnsVerificationStatus)
    fun scanNearbyWifi(): WifiScanState
    fun is6GHzSupported(): Boolean
    fun readDeviceInfo(): DeviceInfoSnapshot
    fun computeNetworkHealth(
        connectivity: LiveConnectivitySnapshot,
        wifi: WifiConnectionSnapshot,
        gatewayLatency: GatewayLatencyResult,
    ): NetworkHealthSummary
}

class AndroidNetworkSystemService(
    context: Context,
    private val permissionManager: AndroidPermissionManager,
) : NetworkSystemService {

    private val appContext = context.applicationContext
    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    private val wifiManager =
        appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private val activityManager =
        appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager

    private val _liveConnectivity = MutableStateFlow(readConnectivitySnapshot())
    override val liveConnectivity: StateFlow<LiveConnectivitySnapshot> = _liveConnectivity.asStateFlow()

    private val _wifiConnection = MutableStateFlow(readWifiSnapshot(_liveConnectivity.value))
    override val wifiConnection: StateFlow<WifiConnectionSnapshot> = _wifiConnection.asStateFlow()

    private var callbackRegistered = false

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = refreshAllLocalState()
        override fun onLost(network: Network) = refreshAllLocalState()
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = refreshAllLocalState()
        override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) = refreshAllLocalState()
    }

    override fun startMonitoring() {
        val manager = connectivityManager ?: return
        if (!callbackRegistered) {
            try {
                manager.registerDefaultNetworkCallback(networkCallback)
                callbackRegistered = true
            } catch (_: SecurityException) {
            } catch (_: RuntimeException) {
            }
        }
        refreshAllLocalState()
    }

    override fun stopMonitoring() {
        val manager = connectivityManager ?: return
        if (!callbackRegistered) return
        try {
            manager.unregisterNetworkCallback(networkCallback)
        } catch (_: IllegalArgumentException) {
        } finally {
            callbackRegistered = false
        }
    }

    override fun refreshAllLocalState() {
        val previousDnsStatus = _liveConnectivity.value.dnsVerificationStatus
        val conn = readConnectivitySnapshot().let { updated ->
            if (updated.internetStatus == InternetStatus.OFFLINE) {
                updated.copy(dnsVerificationStatus = DnsVerificationStatus.NOT_CHECKED)
            } else {
                updated.copy(dnsVerificationStatus = previousDnsStatus)
            }
        }
        _liveConnectivity.value = conn
        _wifiConnection.value = readWifiSnapshot(conn)
    }

    override fun setDnsVerificationStatus(status: DnsVerificationStatus) {
        _liveConnectivity.value = _liveConnectivity.value.copy(dnsVerificationStatus = status)
    }

    private fun readConnectivitySnapshot(): LiveConnectivitySnapshot {
        val manager = connectivityManager ?: return LiveConnectivitySnapshot(
            lastCheckedEpochMs = System.currentTimeMillis(),
        )
        return try {
            val network = manager.activeNetwork
            val caps = network?.let { manager.getNetworkCapabilities(it) }
            val linkProps = network?.let { manager.getLinkProperties(it) }

            if (caps == null) {
                LiveConnectivitySnapshot(
                    internetStatus = InternetStatus.OFFLINE,
                    transport = NetworkTransport.NONE,
                    lastCheckedEpochMs = System.currentTimeMillis(),
                )
            } else {
                val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                val validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                val status = when {
                    hasInternet && validated -> InternetStatus.CONNECTED
                    hasInternet -> InternetStatus.UNVALIDATED
                    else -> InternetStatus.OFFLINE
                }
                val transport = when {
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> NetworkTransport.VPN
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkTransport.WIFI
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkTransport.MOBILE_DATA
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetworkTransport.ETHERNET
                    else -> NetworkTransport.OTHER
                }
                val isMetered = !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)

                val localIp = linkProps?.linkAddresses
                    ?.firstOrNull { it.address is Inet4Address }
                    ?.address?.hostAddress
                    ?: linkProps?.linkAddresses?.firstOrNull()?.address?.hostAddress

                val gatewayIp = extractGatewayIp(linkProps, transport)
                val dnsServers = linkProps?.dnsServers?.mapNotNull { it.hostAddress }.orEmpty()

                LiveConnectivitySnapshot(
                    internetStatus = status,
                    transport = transport,
                    isMetered = isMetered,
                    localIp = localIp,
                    gatewayIp = gatewayIp,
                    dnsServers = dnsServers,
                    interfaceName = linkProps?.interfaceName,
                    lastCheckedEpochMs = System.currentTimeMillis(),
                )
            }
        } catch (_: SecurityException) {
            LiveConnectivitySnapshot(lastCheckedEpochMs = System.currentTimeMillis())
        }
    }

    @Suppress("DEPRECATION")
    private fun extractGatewayIp(
        linkProperties: LinkProperties?,
        transport: NetworkTransport,
    ): String? {
        val routeGateway = linkProperties?.routes
            ?.filter { route ->
                val hasGw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    route.hasGateway()
                } else {
                    true
                }
                route.isDefaultRoute && hasGw && route.gateway != null && !route.gateway!!.isAnyLocalAddress
            }
            ?.sortedByDescending { it.gateway is Inet4Address }
            ?.firstOrNull()
            ?.gateway
            ?.hostAddress
        if (!routeGateway.isNullOrBlank()) return routeGateway

        if (transport == NetworkTransport.WIFI) {
            val dhcpGatewayInt = try {
                wifiManager?.dhcpInfo?.gateway ?: 0
            } catch (_: SecurityException) {
                0
            }
            if (dhcpGatewayInt != 0) {
                return intToIpv4(dhcpGatewayInt)
            }
        }
        return null
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private fun readWifiSnapshot(connectivity: LiveConnectivitySnapshot): WifiConnectionSnapshot {
        val isWifi = connectivity.transport == NetworkTransport.WIFI
        val hasPerm = permissionManager.isFeatureGranted(PermissionFeature.WIFI_SCAN_AND_SSID)
        val locationOn = permissionManager.isLocationEnabled()
        if (!isWifi) {
            return WifiConnectionSnapshot(
                isWifiActive = false,
                hasLocationPermission = hasPerm,
                isLocationEnabled = locationOn,
                statusNote = if (connectivity.internetStatus == InternetStatus.OFFLINE) {
                    "Wi-Fi disconnected"
                } else {
                    "Active link is ${connectivity.transport.label}"
                },
            )
        }

        val manager = connectivityManager
        val wifiInfo: WifiInfo? = try {
            val caps = manager?.activeNetwork?.let { manager.getNetworkCapabilities(it) }
            val transportInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                caps?.transportInfo as? WifiInfo
            } else {
                null
            }
            transportInfo ?: wifiManager?.connectionInfo
        } catch (_: SecurityException) {
            null
        }

        if (wifiInfo == null) {
            return WifiConnectionSnapshot(
                isWifiActive = true,
                hasLocationPermission = hasPerm,
                isLocationEnabled = locationOn,
                statusNote = "Unavailable on this Android version",
            )
        }

        val rawSsid = wifiInfo.ssid?.trim('"')
        val cleanSsid = when {
            !hasPerm || !locationOn -> null
            rawSsid.isNullOrBlank() || rawSsid.equals("<unknown ssid>", ignoreCase = true) -> null
            else -> rawSsid
        }
        val rawBssid = wifiInfo.bssid
        val cleanBssid = when {
            !hasPerm || !locationOn -> null
            rawBssid.isNullOrBlank() || rawBssid == "02:00:00:00:00:00" -> null
            else -> rawBssid
        }

        val rssi = wifiInfo.rssi.takeIf { it in -120..-1 }
        val linkSpeed = wifiInfo.linkSpeed.takeIf { it > 0 }
        val freq = wifiInfo.frequency.takeIf { it > 1000 }
        val channel = freq?.let(::frequencyToChannel)
        val band = freq?.let(::frequencyToBand)?.takeIf { it != com.example.domain.model.WifiBand.UNKNOWN }?.label
        val securityType = resolveCurrentSecurityType(wifiInfo, cleanBssid, hasPerm && locationOn)
        val standardLabel = resolveWifiStandardLabel(wifiInfo)

        val note = when {
            !hasPerm -> "Permission Required for SSID/BSSID and Wi-Fi scanning"
            !locationOn -> "Enable Location to access SSID/BSSID and scan results"
            cleanSsid != null -> "Connected to $cleanSsid"
            else -> "Connected (SSID hidden or OS restricted)"
        }

        return WifiConnectionSnapshot(
            isWifiActive = true,
            ssid = cleanSsid,
            bssid = cleanBssid,
            rssiDbm = rssi,
            linkSpeedMbps = linkSpeed,
            frequencyMhz = freq,
            channel = channel,
            bandLabel = band,
            securityType = securityType,
            wifiStandardLabel = standardLabel,
            hasLocationPermission = hasPerm,
            isLocationEnabled = locationOn,
            statusNote = note,
        )
    }

    override fun is6GHzSupported(): Boolean {
        val wm = wifiManager ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                wm.is6GHzBandSupported
            } catch (_: Exception) {
                false
            }
        } else {
            false
        }
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    override fun scanNearbyWifi(): WifiScanState {
        if (!permissionManager.isFeatureGranted(PermissionFeature.WIFI_SCAN_AND_SSID)) {
            return WifiScanState.PermissionRequired
        }
        if (!permissionManager.isLocationEnabled()) {
            return WifiScanState.LocationDisabled
        }
        val wm = wifiManager ?: return WifiScanState.Unavailable("Wi-Fi hardware service unavailable on this device.")
        if (!wm.isWifiEnabled) {
            return WifiScanState.Unavailable("Wi-Fi radio is currently turned off.")
        }

        return try {
            val scanTriggered = wm.startScan()
            val results = wm.scanResults.orEmpty()
                .sortedByDescending { it.level }
                .map { sr ->
                    val ssidName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        sr.wifiSsid?.toString()?.trim('"').orEmpty()
                    } else {
                        sr.SSID.orEmpty()
                    }
                    val hidden = ssidName.isBlank()
                    val caps = sr.capabilities.orEmpty().ifBlank { "Open" }
                    val band = frequencyToBand(sr.frequency)
                    val widthMhz = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        scanResultChannelWidthMhz(sr.channelWidth)
                    } else {
                        20
                    }
                    NearbyWifiAp(
                        ssid = if (hidden) "Hidden Network" else ssidName,
                        bssid = sr.BSSID.orEmpty().ifBlank { "Unavailable" },
                        rssiDbm = sr.level,
                        frequencyMhz = sr.frequency,
                        channel = frequencyToChannel(sr.frequency),
                        capabilities = caps,
                        isHidden = hidden,
                        band = band,
                        channelWidthMhz = widthMhz,
                        securityLabel = parseSecurityCapabilities(caps),
                    )
                }

            val notice = if (!scanTriggered) {
                "Android throttled a fresh Wi-Fi scan; displaying latest cached OS scan results."
            } else {
                null
            }

            WifiScanState.Success(
                accessPoints = results,
                scannedAtEpochMs = System.currentTimeMillis(),
                osThrottledNotice = notice,
                isThrottled = !scanTriggered,
                is6GHzSupported = is6GHzSupported(),
            )
        } catch (_: SecurityException) {
            WifiScanState.PermissionRequired
        } catch (e: RuntimeException) {
            WifiScanState.Failed(e.message ?: "Unable to read Wi-Fi scan results.")
        }
    }

    override fun readDeviceInfo(): DeviceInfoSnapshot {
        val manufacturer = Build.MANUFACTURER?.trim().orEmpty()
        val model = Build.MODEL?.trim().orEmpty()
        val fullModel = if (model.startsWith(manufacturer, ignoreCase = true) || manufacturer.isBlank()) {
            model.ifBlank { "Android Device" }
        } else {
            "$manufacturer $model"
        }

        val memInfo = ActivityManager.MemoryInfo()
        val hasRam = try {
            activityManager?.getMemoryInfo(memInfo)
            memInfo.totalMem > 0L
        } catch (_: RuntimeException) {
            false
        }

        val storagePair = try {
            val stat = StatFs(Environment.getDataDirectory().path)
            stat.totalBytes to stat.availableBytes
        } catch (_: RuntimeException) {
            null
        }

        val (cpuPct, cpuNote) = readCpuUtilizationOrUnavailable()

        return DeviceInfoSnapshot(
            deviceModel = fullModel,
            androidVersion = "Android ${Build.VERSION.RELEASE ?: "?"} (API ${Build.VERSION.SDK_INT})",
            sdkInt = Build.VERSION.SDK_INT,
            totalRamBytes = if (hasRam) memInfo.totalMem else null,
            availableRamBytes = if (hasRam) memInfo.availMem else null,
            totalStorageBytes = storagePair?.first,
            availableStorageBytes = storagePair?.second,
            cpuUsagePercent = cpuPct,
            cpuStatusNote = cpuNote,
            activeInterface = _liveConnectivity.value.interfaceName,
        )
    }

    private fun readCpuUtilizationOrUnavailable(): Pair<Int?, String> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            // Android 8.0+ blocks /proc/stat access for non-system apps via SELinux
            return null to "Unavailable (OS restricted)"
        }
        return try {
            val first = readProcStatTotals() ?: return null to "Unavailable"
            Thread.sleep(150)
            val second = readProcStatTotals() ?: return null to "Unavailable"
            val totalDelta = (second.first - first.first).coerceAtLeast(1L)
            val idleDelta = (second.second - first.second).coerceAtLeast(0L)
            val usage = (((totalDelta - idleDelta) * 100.0) / totalDelta).toInt().coerceIn(0, 100)
            usage to "Live /proc/stat"
        } catch (_: Exception) {
            null to "Unavailable"
        }
    }

    private fun readProcStatTotals(): Pair<Long, Long>? {
        return try {
            RandomAccessFile("/proc/stat", "r").use { raf ->
                val line = raf.readLine() ?: return null
                val parts = line.trim().split(Regex("\\s+"))
                if (parts.size < 5 || parts[0] != "cpu") return null
                val values = parts.drop(1).mapNotNull { it.toLongOrNull() }
                val idle = values.getOrElse(3) { 0L } + values.getOrElse(4) { 0L }
                val total = values.sum()
                total to idle
            }
        } catch (_: Exception) {
            null
        }
    }

    override fun computeNetworkHealth(
        connectivity: LiveConnectivitySnapshot,
        wifi: WifiConnectionSnapshot,
        gatewayLatency: GatewayLatencyResult,
    ): NetworkHealthSummary {
        if (connectivity.internetStatus == InternetStatus.OFFLINE) {
            return NetworkHealthSummary(
                isSufficientData = false,
                title = "Insufficient network data",
                detail = "Device is offline. Connect to Wi-Fi or Mobile Data and run a scan.",
                measuredMetricsCount = 0,
                healthLevel = HealthLevel.INSUFFICIENT,
            )
        }

        var measuredCount = 0
        var points = 0
        var maxPoints = 0

        // 1. Internet validation check
        measuredCount++
        maxPoints += 40
        points += if (connectivity.internetStatus == InternetStatus.CONNECTED) 40 else 15

        // 2. DNS presence check
        if (connectivity.dnsServers.isNotEmpty()) {
            measuredCount++
            maxPoints += 20
            points += 20
        }

        // 3. Wi-Fi RSSI check if on Wi-Fi and measurable
        if (wifi.isWifiActive && wifi.rssiDbm != null) {
            measuredCount++
            maxPoints += 20
            points += when {
                wifi.rssiDbm >= -60 -> 20
                wifi.rssiDbm >= -72 -> 14
                wifi.rssiDbm >= -82 -> 8
                else -> 3
            }
        }

        // 4. Gateway RTT check if measured
        val gwMs = gatewayLatency.latencyMs
        if (gwMs != null) {
            measuredCount++
            maxPoints += 20
            points += when {
                gwMs <= 15.0 -> 20
                gwMs <= 45.0 -> 14
                gwMs <= 100.0 -> 8
                else -> 3
            }
        }

        if (measuredCount < 2 || maxPoints == 0) {
            return NetworkHealthSummary(
                isSufficientData = false,
                title = "Insufficient network data",
                detail = "Tap Run Network Scan to measure DNS, signal, or gateway latency before scoring.",
                measuredMetricsCount = measuredCount,
                healthLevel = HealthLevel.INSUFFICIENT,
            )
        }

        val pct = ((points * 100.0) / maxPoints).toInt().coerceIn(0, 100)
        val level = when {
            pct >= 75 -> HealthLevel.GOOD
            pct >= 45 -> HealthLevel.FAIR
            else -> HealthLevel.POOR
        }
        val title = when (level) {
            HealthLevel.GOOD -> "Healthy ($pct%)"
            HealthLevel.FAIR -> "Moderate ($pct%)"
            HealthLevel.POOR -> "Degraded ($pct%)"
            HealthLevel.INSUFFICIENT -> "Insufficient network data"
        }
        return NetworkHealthSummary(
            isSufficientData = true,
            title = title,
            detail = "Computed strictly from $measuredCount live OS & probe metrics (validation, DNS${if (wifi.rssiDbm != null) ", RSSI" else ""}${if (gwMs != null) ", gateway RTT" else ""}).",
            measuredMetricsCount = measuredCount,
            healthLevel = level,
        )
    }

    private fun intToIpv4(ip: Int): String =
        InetAddress.getByAddress(
            byteArrayOf(
                (ip and 0xff).toByte(),
                (ip shr 8 and 0xff).toByte(),
                (ip shr 16 and 0xff).toByte(),
                (ip shr 24 and 0xff).toByte(),
            )
        ).hostAddress ?: ""

    private fun frequencyToChannel(freqMhz: Int): Int? = when {
        freqMhz == 2484 -> 14
        freqMhz in 2412..2472 -> (freqMhz - 2412) / 5 + 1
        freqMhz in 5170..5825 -> (freqMhz - 5170) / 5 + 34
        freqMhz in 5955..7115 -> (freqMhz - 5955) / 5 + 1
        else -> null
    }

    private fun frequencyToBand(freqMhz: Int): WifiBand = when (freqMhz) {
        in 2400..2500 -> WifiBand.BAND_2_4_GHZ
        in 4900..5900 -> WifiBand.BAND_5_GHZ
        in 5925..7125 -> WifiBand.BAND_6_GHZ
        else -> WifiBand.UNKNOWN
    }

    private fun scanResultChannelWidthMhz(widthEnum: Int): Int? = when {
        widthEnum == ScanResult.CHANNEL_WIDTH_20MHZ -> 20
        widthEnum == ScanResult.CHANNEL_WIDTH_40MHZ -> 40
        widthEnum == ScanResult.CHANNEL_WIDTH_80MHZ -> 80
        widthEnum == ScanResult.CHANNEL_WIDTH_160MHZ -> 160
        widthEnum == ScanResult.CHANNEL_WIDTH_80MHZ_PLUS_MHZ -> 160
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            widthEnum == ScanResult.CHANNEL_WIDTH_320MHZ -> 320
        else -> null
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private fun resolveCurrentSecurityType(
        wifiInfo: WifiInfo,
        connectedBssid: String?,
        canReadScanResults: Boolean,
    ): String? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val mapped = when (wifiInfo.currentSecurityType) {
                WifiInfo.SECURITY_TYPE_OPEN -> "Open"
                WifiInfo.SECURITY_TYPE_WEP -> "WEP"
                WifiInfo.SECURITY_TYPE_PSK -> "WPA2 / WPA-PSK"
                WifiInfo.SECURITY_TYPE_EAP -> "WPA2-Enterprise"
                WifiInfo.SECURITY_TYPE_SAE -> "WPA3-SAE"
                WifiInfo.SECURITY_TYPE_OWE -> "Enhanced Open (OWE)"
                WifiInfo.SECURITY_TYPE_EAP_WPA3_ENTERPRISE,
                WifiInfo.SECURITY_TYPE_EAP_WPA3_ENTERPRISE_192_BIT -> "WPA3-Enterprise"
                WifiInfo.SECURITY_TYPE_WAPI_PSK -> "WAPI-PSK"
                WifiInfo.SECURITY_TYPE_WAPI_CERT -> "WAPI-Cert"
                WifiInfo.SECURITY_TYPE_PASSPOINT_R1_R2,
                WifiInfo.SECURITY_TYPE_PASSPOINT_R3 -> "Passpoint"
                else -> null
            }
            if (mapped != null) return mapped
        }

        if (canReadScanResults && !connectedBssid.isNullOrBlank()) {
            val match = try {
                wifiManager?.scanResults?.firstOrNull {
                    it.BSSID.equals(connectedBssid, ignoreCase = true)
                }
            } catch (_: Exception) {
                null
            }
            if (match != null && !match.capabilities.isNullOrBlank()) {
                return parseSecurityCapabilities(match.capabilities)
            }
        }
        return null
    }

    private fun resolveWifiStandardLabel(wifiInfo: WifiInfo): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return when (wifiInfo.wifiStandard) {
            ScanResult.WIFI_STANDARD_LEGACY -> "Wi-Fi (Legacy a/b/g)"
            ScanResult.WIFI_STANDARD_11N -> "Wi-Fi 4 (802.11n)"
            ScanResult.WIFI_STANDARD_11AC -> "Wi-Fi 5 (802.11ac)"
            ScanResult.WIFI_STANDARD_11AX -> "Wi-Fi 6 (802.11ax)"
            ScanResult.WIFI_STANDARD_11AD -> "WiGig (802.11ad)"
            else -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                wifiInfo.wifiStandard == ScanResult.WIFI_STANDARD_11BE
            ) {
                "Wi-Fi 7 (802.11be)"
            } else {
                null
            }
        }
    }

    private fun parseSecurityCapabilities(capabilities: String): String {
        val upper = capabilities.uppercase()
        val hasWpa3 = upper.contains("SAE") || upper.contains("WPA3")
        val hasWpa2 = upper.contains("WPA2") || upper.contains("RSN")
        val hasWpa = Regex("\\bWPA\\b").containsMatchIn(upper)
        val hasWep = upper.contains("WEP")
        val hasOwe = upper.contains("OWE")
        return when {
            hasWpa3 && hasWpa2 -> "WPA2 / WPA3"
            hasWpa3 -> "WPA3"
            hasWpa2 && hasWpa -> "WPA / WPA2"
            hasWpa2 -> "WPA2"
            hasWpa -> "WPA"
            hasWep -> "WEP"
            hasOwe -> "Enhanced Open (OWE)"
            upper.contains("ESS") -> "Open"
            else -> capabilities.take(24)
        }
    }
}
