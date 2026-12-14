package com.example.domain.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.net.Inet4Address
import java.net.InetAddress

enum class RemoteSessionStatus {
    WAITING,
    CONNECTED,
    DISCONNECTED,
    EXPIRED;

    companion object {
        fun fromRaw(raw: String?): RemoteSessionStatus =
            entries.firstOrNull { it.name == raw } ?: DISCONNECTED
    }
}

enum class RemotePanelMode {
    CUSTOMER,
    ADMIN,
}

enum class RouterQuickActionType {
    FETCH_PAGE,
    SET_PPPOE,
    SET_WIFI,
    REBOOT,
    CUSTOM_GET;

    companion object {
        fun fromRaw(raw: String?): RouterQuickActionType =
            entries.firstOrNull { it.name == raw } ?: FETCH_PAGE
    }
}

@Keep
@IgnoreExtraProperties
data class RemoteSession(
    @DocumentId val id: String = "",
    val code: String = "",
    val adminUid: String = "",
    val adminName: String = "",
    val status: String = RemoteSessionStatus.WAITING.name,
    val participantUids: List<String> = emptyList(),
    val expiresAtEpochMs: Long = 0L,
    val sessionDeadlineEpochMs: Long = 0L,
    val customerUid: String? = null,
    val customerName: String? = null,
    val customerPhone: String? = null,
    val routerGatewayIp: String? = null,
    val routerBrand: String? = null,
    val routerFound: Boolean? = null,
    val wifiSsid: String? = null,
    val wifiSignalDbm: Int? = null,
    val phoneModel: String? = null,
    val tunnelEndpoint: String? = null,
    val lastActionSummary: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun statusEnum(): RemoteSessionStatus = RemoteSessionStatus.fromRaw(status)
}

@Keep
@IgnoreExtraProperties
data class RemoteAuditLogEntry(
    @DocumentId val id: String = "",
    val sessionCode: String = "",
    val adminUid: String = "",
    val adminName: String = "",
    val actorUid: String = "",
    val participantUids: List<String> = emptyList(),
    val action: String = "",
    val whatChanged: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class RemoteTunnelFrame(
    @DocumentId val id: String = "",
    val sessionCode: String = "",
    val senderUid: String = "",
    val participantUids: List<String> = emptyList(),
    val direction: String = "ADMIN_TO_PHONE",
    val actionType: String = RouterQuickActionType.FETCH_PAGE.name,
    val targetPath: String = "/",
    val payload: String = "",
    val frameStatus: String = "PENDING",
    val httpCode: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

data class RouterBridgeFetchResult(
    val success: Boolean,
    val httpCode: Int,
    val pageTitle: String,
    val bodyPreview: String,
    val transportLabel: String,
    val errorMessage: String? = null,
    val rawHtml: String = "",
    val serverHeader: String = "",
)

data class RouterDiscoveryResult(
    val gatewayIp: String? = null,
    val routerBrand: String = "Generic",
    val routerFound: Boolean = false,
    val wifiSsid: String? = null,
    val wifiSignalDbm: Int? = null,
    val phoneModel: String = "Android",
    val isEmulatorDemoMode: Boolean = false,
    val probeResult: RouterBridgeFetchResult? = null,
)

object RouterBrandDetector {
    private val ouiBrandPrefixes = mapOf(
        // TP-Link
        "14:CC:20" to "TP-Link", "50:C7:BF" to "TP-Link", "C0:25:E9" to "TP-Link",
        "98:DA:C4" to "TP-Link", "B0:BE:76" to "TP-Link", "E8:DE:27" to "TP-Link",
        "F4:F2:6D" to "TP-Link", "18:A6:F7" to "TP-Link", "AC:84:C6" to "TP-Link",
        // Tenda
        "C8:3A:35" to "Tenda", "CC:2D:21" to "Tenda", "D8:32:14" to "Tenda",
        "04:95:E6" to "Tenda", "B4:0F:3B" to "Tenda", "50:0F:F5" to "Tenda",
        // Xiaomi
        "64:09:80" to "Xiaomi", "28:6C:07" to "Xiaomi", "34:CE:00" to "Xiaomi",
        "8C:BE:BE" to "Xiaomi", "50:64:2B" to "Xiaomi", "04:CF:8C" to "Xiaomi",
        // Huawei
        "00:E0:FC" to "Huawei", "48:46:FB" to "Huawei", "70:72:3C" to "Huawei",
        "88:E3:AB" to "Huawei", "D4:6A:A8" to "Huawei", "C8:D1:5E" to "Huawei",
        // ZTE
        "00:1E:73" to "ZTE", "54:22:F8" to "ZTE", "74:A7:8E" to "ZTE",
        "CC:1A:FA" to "ZTE", "84:74:2A" to "ZTE",
        // Netis
        "04:8D:38" to "Netis", "E4:BE:ED" to "Netis",
        // D-Link
        "1C:7E:E5" to "D-Link", "B8:A3:86" to "D-Link", "00:1B:11" to "D-Link",
        "C8:BE:19" to "D-Link", "90:94:E4" to "D-Link",
        // Cudy
        "94:46:96" to "Cudy", "EC:41:18" to "Cudy",
        // Mercusys
        "38:6B:1C" to "Mercusys", "4C:ED:FB" to "Mercusys", "A8:42:A1" to "Mercusys",
    )

    private val keywordBrands = listOf(
        "TP-Link" to listOf("tp-link", "tplink", "archer", "tl-wr", "deco"),
        "Tenda" to listOf("tenda", "goform/"),
        "Xiaomi" to listOf("xiaomi", "miwifi", "mi router", "redmi router", "xqnetwork"),
        "Huawei" to listOf("huawei", "hg8", "echolife", "hilink"),
        "ZTE" to listOf("zte", "f660", "f670", "zxhn"),
        "Netis" to listOf("netis", "wf2"),
        "D-Link" to listOf("d-link", "dlink", "dir-"),
        "Cudy" to listOf("cudy"),
        "Mercusys" to listOf("mercusys", "mw3"),
    )

    fun detectBrand(
        pageTitle: String? = null,
        htmlOrPreview: String? = null,
        serverHeader: String? = null,
        bssid: String? = null,
    ): String {
        val combinedText = listOfNotNull(pageTitle, serverHeader, htmlOrPreview)
            .joinToString(" ")
            .lowercase()

        if (combinedText.isNotBlank()) {
            for ((brand, keywords) in keywordBrands) {
                if (keywords.any { combinedText.contains(it) }) {
                    return brand
                }
            }
        }

        val normalizedBssid = bssid?.trim()?.uppercase()?.replace("-", ":")
        if (!normalizedBssid.isNullOrBlank() && normalizedBssid.length >= 8) {
            val prefix = normalizedBssid.take(8)
            ouiBrandPrefixes[prefix]?.let { return it }
        }

        return "Generic"
    }
}

object CredentialRedactor {
    private val secretKeyPattern = Regex(
        """(?i)(password|passwd|passphrase|psk|wpa_psk|pppoe_pw|pwd|secret|token|authorization)\s*[:=]\s*([^\s&;,\]"']+)"""
    )

    fun redact(raw: String): String {
        val scrubbed = secretKeyPattern.replace(raw) { match ->
            "${match.groupValues[1]}=[REDACTED]"
        }
        return scrubbed.take(240)
    }

    fun formatPppoeAuditSummary(username: String): String =
        "Applied PPPoE settings for '${username.trim().take(48)}' (password redacted)"

    fun formatWifiAuditSummary(ssid: String): String =
        "Updated Wi-Fi SSID to '${ssid.trim().take(48)}' (passphrase redacted)"

    fun formatRebootAuditSummary(): String =
        "Triggered router reboot via phone bridge"
}

object PrivateRouterAddressValidator {
    val FALLBACK_GATEWAY_IPS = listOf(
        "192.168.0.1",
        "192.168.1.1",
        "192.168.100.1",
        "192.168.31.1",
        "192.168.2.1",
        "192.168.8.1",
        "192.168.0.254",
        "192.168.1.254",
    )

    fun isEmulatorGatewayIp(rawIp: String?): Boolean =
        rawIp?.trim() == "10.0.2.2"

    fun isPrivateGatewayIp(rawIp: String?): Boolean {
        val candidate = rawIp?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        if (candidate == "10.0.2.2") return false
        val addr = try {
            InetAddress.getByName(candidate)
        } catch (_: Exception) {
            return false
        }
        val ipv4 = addr as? Inet4Address ?: return false
        if (ipv4.isLoopbackAddress || ipv4.isLinkLocalAddress || ipv4.isAnyLocalAddress || ipv4.isMulticastAddress) {
            return false
        }
        val bytes = ipv4.address
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        return when {
            b0 == 10 -> true
            b0 == 172 && b1 in 16..31 -> true
            b0 == 192 && b1 == 168 -> true
            else -> false
        }
    }

    fun sanitizeRelativePath(rawPath: String?): String {
        val trimmed = rawPath?.trim().orEmpty()
        if (trimmed.isEmpty()) return "/"
        val clean = if (trimmed.startsWith("/")) trimmed else "/$trimmed"
        return clean.replace(Regex("[\\r\\n]"), "").take(120)
    }
}
