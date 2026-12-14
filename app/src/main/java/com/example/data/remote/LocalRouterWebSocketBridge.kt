package com.example.data.remote

import com.example.domain.model.PrivateRouterAddressValidator
import com.example.domain.model.RouterBridgeFetchResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/**
 * Customer-phone WebSocket-to-LAN router bridge.
 * Accepts WebSocket commands and forwards HTTP requests strictly to the active
 * private RFC1918 router gateway IP on the customer's Wi-Fi network.
 */
class LocalRouterWebSocketBridge {

    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private var bridgeScope: CoroutineScope? = null

    @Volatile
    private var boundPort: Int = 0

    @Volatile
    private var activeGatewayIp: String? = null

    @Volatile
    private var sessionToken: String = ""

    private val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .writeTimeout(4, TimeUnit.SECONDS)
            .build()
    }

    fun isRunning(): Boolean = serverSocket?.let { !it.isClosed } == true && boundPort > 0

    fun currentSessionToken(): String = sessionToken

    fun startBridge(gatewayIp: String): Result<String> {
        if (!PrivateRouterAddressValidator.isPrivateGatewayIp(gatewayIp)) {
            return Result.failure(
                IllegalArgumentException("Router gateway '$gatewayIp' is not a valid private Wi-Fi gateway IP.")
            )
        }
        stopBridge()

        return try {
            val tokenBytes = ByteArray(16)
            SecureRandom().nextBytes(tokenBytes)
            sessionToken = tokenBytes.joinToString("") { "%02x".format(it) }
            activeGatewayIp = gatewayIp.trim()

            val socket = ServerSocket(0)
            socket.reuseAddress = true
            serverSocket = socket
            boundPort = socket.localPort

            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            bridgeScope = scope
            acceptJob = scope.launch {
                while (isActive && !socket.isClosed) {
                    val client = try {
                        socket.accept()
                    } catch (_: Exception) {
                        break
                    }
                    launch { handleWebSocketClient(client) }
                }
            }

            val advertiseIp = detectLanIpv4() ?: "127.0.0.1"
            Result.success("ws://$advertiseIp:$boundPort")
        } catch (e: Exception) {
            stopBridge()
            Result.failure(e)
        }
    }

    fun stopBridge() {
        activeGatewayIp = null
        boundPort = 0
        sessionToken = ""
        acceptJob?.cancel()
        acceptJob = null
        bridgeScope?.cancel()
        bridgeScope = null
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
    }

    /**
     * Fast HTTP probe against a private router gateway IP (default 1500ms timeout).
     */
    suspend fun probeGateway(
        gatewayIp: String,
        timeoutMs: Int = 1500,
    ): RouterBridgeFetchResult = withContext(Dispatchers.IO) {
        if (!PrivateRouterAddressValidator.isPrivateGatewayIp(gatewayIp)) {
            return@withContext RouterBridgeFetchResult(
                success = false,
                httpCode = 0,
                pageTitle = "Invalid Gateway",
                bodyPreview = "Refused non-private gateway IP.",
                transportLabel = "Router Probe",
                errorMessage = "Only private RFC1918 router IPs can be probed.",
            )
        }
        for (port in listOf(80, 8080)) {
            val res = executeRawHttpOverSocket(
                gatewayIp = gatewayIp.trim(),
                port = port,
                method = "GET",
                path = "/",
                formBody = "",
                authHeader = null,
                connectTimeoutMs = timeoutMs,
                readTimeoutMs = timeoutMs + 500,
            )
            if (res.success) return@withContext res
        }
        RouterBridgeFetchResult(
            success = false,
            httpCode = 0,
            pageTitle = "Router Not Found ($gatewayIp)",
            bodyPreview = "No router web admin responded on $gatewayIp (port 80/8080).",
            transportLabel = "LAN Probe ($gatewayIp)",
            errorMessage = "Router Not Found",
        )
    }

    /**
     * Parallel scan across common router gateway IPs (1500ms timeout),
     * returning the first responding gateway IP and its initial page response.
     */
    suspend fun scanFallbackGateways(
        candidates: List<String> = PrivateRouterAddressValidator.FALLBACK_GATEWAY_IPS,
        timeoutMs: Int = 1500,
    ): Pair<String, RouterBridgeFetchResult>? = withContext(Dispatchers.IO) {
        val validCandidates = candidates.filter { PrivateRouterAddressValidator.isPrivateGatewayIp(it) }
        if (validCandidates.isEmpty()) return@withContext null

        coroutineScope {
            val channel = Channel<Pair<String, RouterBridgeFetchResult>?>(validCandidates.size)
            val jobs = validCandidates.map { ip ->
                async {
                    val res = probeGateway(ip, timeoutMs)
                    if (res.success) {
                        channel.trySend(ip to res)
                    } else {
                        channel.trySend(null)
                    }
                }
            }
            var winner: Pair<String, RouterBridgeFetchResult>? = null
            repeat(validCandidates.size) {
                val item = channel.receive()
                if (item != null && winner == null) {
                    winner = item
                    jobs.forEach { it.cancel() }
                    return@coroutineScope winner
                }
            }
            winner
        }
    }

    /**
     * Universal vendor path resolver for TP-Link, Tenda, Xiaomi, Huawei, and Generic routers.
     */
    fun universalActionCandidates(brand: String?, action: String): List<String> {
        val normalized = brand?.lowercase().orEmpty()
        return when (action) {
            "SET_PPPOE" -> when {
                normalized.contains("tp-link") -> listOf(
                    "/userRpm/PPPoECfgRpm.htm",
                    "/cgi?2",
                    "/apply.cgi",
                )
                normalized.contains("tenda") -> listOf(
                    "/goform/SetNetControl",
                    "/goform/AdvSetWan",
                    "/apply.cgi",
                )
                normalized.contains("xiaomi") -> listOf(
                    "/cgi-bin/luci/api/xqnetwork/set_wan",
                    "/apply.cgi",
                )
                normalized.contains("huawei") -> listOf(
                    "/api/ntwk/wan",
                    "/html/bbsp/wan/wan.asp",
                    "/apply.cgi",
                )
                else -> listOf(
                    "/apply.cgi",
                    "/userRpm/PPPoECfgRpm.htm",
                    "/goform/SetNetControl",
                    "/cgi-bin/luci/api/xqnetwork/set_wan",
                    "/api/ntwk/wan",
                )
            }
            "SET_WIFI" -> when {
                normalized.contains("tp-link") -> listOf(
                    "/userRpm/WlanNetworkRpm.htm",
                    "/cgi?2",
                    "/apply.cgi",
                )
                normalized.contains("tenda") -> listOf(
                    "/goform/WifiBasicSet",
                    "/goform/setWifi",
                    "/apply.cgi",
                )
                normalized.contains("xiaomi") -> listOf(
                    "/cgi-bin/luci/api/xqnetwork/set_wifi",
                    "/apply.cgi",
                )
                normalized.contains("huawei") -> listOf(
                    "/api/ntwk/wlan",
                    "/html/bbsp/wlan/wlan.asp",
                    "/apply.cgi",
                )
                else -> listOf(
                    "/apply.cgi",
                    "/userRpm/WlanNetworkRpm.htm",
                    "/goform/WifiBasicSet",
                    "/cgi-bin/luci/api/xqnetwork/set_wifi",
                    "/api/ntwk/wlan",
                )
            }
            "REBOOT" -> when {
                normalized.contains("tp-link") -> listOf(
                    "/userRpm/SysRebootRpm.htm?Reboot=Reboot",
                    "/reboot.cgi",
                )
                normalized.contains("tenda") -> listOf(
                    "/goform/SysToolReboot",
                    "/reboot.cgi",
                )
                normalized.contains("xiaomi") -> listOf(
                    "/cgi-bin/luci/api/xqsystem/reboot",
                    "/reboot.cgi",
                )
                normalized.contains("huawei") -> listOf(
                    "/api/service/reboot.cgi",
                    "/reboot.cgi",
                )
                else -> listOf(
                    "/reboot.cgi",
                    "/goform/SysToolReboot",
                    "/userRpm/SysRebootRpm.htm?Reboot=Reboot",
                    "/cgi-bin/luci/api/xqsystem/reboot",
                    "/api/service/reboot.cgi",
                )
            }
            else -> listOf("/")
        }
    }

    /**
     * Executes an HTTP request through the local OkHttp WebSocket client to the bridge server
     * whenever the bridge is active on this device/LAN, returning the proxied router response.
     */
    suspend fun executeViaWebSocket(
        endpoint: String,
        action: String,
        path: String,
        method: String = "GET",
        formBody: String = "",
        authHeader: String? = null,
    ): RouterBridgeFetchResult = withContext(Dispatchers.IO) {
        val localEndpoint = if (isRunning()) "ws://127.0.0.1:$boundPort" else endpoint
        val wsUrl = localEndpoint.replace("https://", "wss://").replace("http://", "ws://")
        val payloadJson = JSONObject().apply {
            put("token", sessionToken)
            put("action", action)
            put("method", method)
            put("path", PrivateRouterAddressValidator.sanitizeRelativePath(path))
            if (formBody.isNotEmpty()) put("body", formBody)
            if (!authHeader.isNullOrBlank()) put("auth", authHeader)
        }.toString()

        suspendCancellableCoroutine { cont ->
            val request = Request.Builder()
                .url(wsUrl)
                .build()

            val ws = okHttpClient.newWebSocket(
                request,
                object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        webSocket.send(payloadJson)
                    }

                    override fun onMessage(webSocket: WebSocket, text: String) {
                        webSocket.close(1000, "Done")
                        val parsed = parseBridgeResponseJson(text, "WebSocket Bridge ($wsUrl)")
                        if (cont.isActive) cont.resume(parsed)
                    }

                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                        if (cont.isActive) {
                            cont.resume(
                                RouterBridgeFetchResult(
                                    success = false,
                                    httpCode = 0,
                                    pageTitle = "Tunnel Unavailable",
                                    bodyPreview = t.message ?: "WebSocket connection failed.",
                                    transportLabel = "WebSocket Bridge",
                                    errorMessage = t.message ?: "WebSocket connection failed.",
                                )
                            )
                        }
                    }
                }
            )
            cont.invokeOnCancellation { ws.cancel() }
        }
    }

    /**
     * Direct local LAN gateway HTTP probe used by the Customer Phone bridge
     * (strictly restricted to the active RFC1918 router gateway IP).
     */
    suspend fun fetchFromLocalGateway(
        gatewayIp: String,
        path: String,
        method: String = "GET",
        formBody: String = "",
        authHeader: String? = null,
    ): RouterBridgeFetchResult = withContext(Dispatchers.IO) {
        if (!PrivateRouterAddressValidator.isPrivateGatewayIp(gatewayIp)) {
            return@withContext RouterBridgeFetchResult(
                success = false,
                httpCode = 0,
                pageTitle = "Blocked Address",
                bodyPreview = "Refused non-private target '$gatewayIp'.",
                transportLabel = "LAN Bridge Guard",
                errorMessage = "Only private RFC1918 router gateway IPs are permitted.",
            )
        }

        val safePath = PrivateRouterAddressValidator.sanitizeRelativePath(path)
        val candidatePorts = listOf(80, 8080)
        var lastError: String? = null

        for (port in candidatePorts) {
            val attempt = executeRawHttpOverSocket(
                gatewayIp = gatewayIp,
                port = port,
                method = method,
                path = safePath,
                formBody = formBody,
                authHeader = authHeader,
            )
            if (attempt.success) return@withContext attempt
            lastError = attempt.errorMessage
        }

        RouterBridgeFetchResult(
            success = false,
            httpCode = 0,
            pageTitle = "Router Not Found ($gatewayIp)",
            bodyPreview = lastError ?: "Could not reach http://$gatewayIp on local Wi-Fi.",
            transportLabel = "LAN Bridge ($gatewayIp)",
            errorMessage = lastError ?: "Router HTTP portal did not respond on port 80 or 8080.",
        )
    }

    private fun handleWebSocketClient(socket: Socket) {
        socket.use { client ->
            client.soTimeout = 6_000
            val input = BufferedInputStream(client.getInputStream())
            val output = client.getOutputStream()

            val headers = readHttpHeaders(input) ?: return
            val wsKey = headers["sec-websocket-key"] ?: return
            val acceptKey = computeWebSocketAccept(wsKey)

            val handshakeResponse = buildString {
                append("HTTP/1.1 101 Switching Protocols\r\n")
                append("Upgrade: websocket\r\n")
                append("Connection: Upgrade\r\n")
                append("Sec-WebSocket-Accept: $acceptKey\r\n\r\n")
            }
            output.write(handshakeResponse.toByteArray(StandardCharsets.US_ASCII))
            output.flush()

            val textFrame = readTextFrame(input) ?: return
            val responseJson = try {
                val req = JSONObject(textFrame)
                val token = req.optString("token")
                val gw = activeGatewayIp
                if (token.isBlank() || token != sessionToken || gw == null) {
                    JSONObject().apply {
                        put("success", false)
                        put("httpCode", 403)
                        put("pageTitle", "Unauthorized Tunnel Frame")
                        put("bodyPreview", "Invalid or expired WebSocket tunnel token.")
                        put("errorMessage", "Unauthorized tunnel token")
                    }.toString()
                } else {
                    val method = req.optString("method", "GET")
                    val path = req.optString("path", "/")
                    val body = req.optString("body", "")
                    val auth = req.optString("auth", "").takeIf { it.isNotBlank() }
                    val res = executeRawHttpOverSocket(gw, 80, method, path, body, auth).let { first ->
                        if (first.success) first else executeRawHttpOverSocket(gw, 8080, method, path, body, auth)
                    }
                    JSONObject().apply {
                        put("success", res.success)
                        put("httpCode", res.httpCode)
                        put("pageTitle", res.pageTitle)
                        put("bodyPreview", res.bodyPreview)
                        put("rawHtml", res.rawHtml.take(12_000))
                        put("serverHeader", res.serverHeader)
                        put("errorMessage", res.errorMessage ?: "")
                    }.toString()
                }
            } catch (e: Exception) {
                JSONObject().apply {
                    put("success", false)
                    put("httpCode", 400)
                    put("pageTitle", "Invalid Bridge Frame")
                    put("bodyPreview", e.message ?: "Malformed JSON command")
                    put("errorMessage", e.message ?: "Malformed command")
                }.toString()
            }

            writeTextFrame(output, responseJson)
            output.flush()
        }
    }

    private fun executeRawHttpOverSocket(
        gatewayIp: String,
        port: Int,
        method: String,
        path: String,
        formBody: String,
        authHeader: String?,
        connectTimeoutMs: Int = 1800,
        readTimeoutMs: Int = 2500,
    ): RouterBridgeFetchResult {
        return try {
            Socket().use { sock ->
                sock.connect(InetSocketAddress(gatewayIp, port), connectTimeoutMs)
                sock.soTimeout = readTimeoutMs
                val normalizedMethod = if (method.equals("POST", ignoreCase = true)) "POST" else "GET"
                val safePath = PrivateRouterAddressValidator.sanitizeRelativePath(path)
                val bodyBytes = formBody.toByteArray(StandardCharsets.UTF_8)

                val requestText = buildString {
                    append("$normalizedMethod $safePath HTTP/1.1\r\n")
                    append("Host: $gatewayIp:$port\r\n")
                    append("User-Agent: ISPRadar-PhoneBridge/1.0\r\n")
                    append("Accept: text/html,application/json,*/*\r\n")
                    if (!authHeader.isNullOrBlank()) {
                        append("Authorization: $authHeader\r\n")
                    }
                    if (normalizedMethod == "POST") {
                        append("Content-Type: application/x-www-form-urlencoded\r\n")
                        append("Content-Length: ${bodyBytes.size}\r\n")
                    }
                    append("Connection: close\r\n\r\n")
                }

                val out = sock.getOutputStream()
                out.write(requestText.toByteArray(StandardCharsets.US_ASCII))
                if (normalizedMethod == "POST" && bodyBytes.isNotEmpty()) {
                    out.write(bodyBytes)
                }
                out.flush()

                val rawBytes = readBoundedBytes(sock.getInputStream(), 20 * 1024)
                val rawText = String(rawBytes, StandardCharsets.UTF_8)
                val splitIdx = rawText.indexOf("\r\n\r\n")
                val headerBlock = if (splitIdx >= 0) rawText.substring(0, splitIdx) else rawText
                val bodyBlock = if (splitIdx >= 0) rawText.substring(splitIdx + 4) else ""

                val statusLine = headerBlock.lineSequence().firstOrNull().orEmpty()
                val statusCode = Regex("HTTP/\\d\\.\\d\\s+(\\d{3})")
                    .find(statusLine)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 200
                val serverHeader = headerBlock.lineSequence()
                    .firstOrNull { it.lowercase().startsWith("server:") }
                    ?.substringAfter(":")
                    ?.trim()
                    .orEmpty()
                val title = Regex("(?is)<title[^>]*>(.*?)</title>")
                    .find(bodyBlock)?.groupValues?.getOrNull(1)
                    ?.replace(Regex("\\s+"), " ")
                    ?.trim()
                    ?.take(80)
                    ?.ifBlank { null }
                    ?: "Router Admin ($gatewayIp:$port)"

                val cleanPreview = bodyBlock
                    .replace(Regex("(?is)<script[^>]*>.*?</script>"), " ")
                    .replace(Regex("(?is)<style[^>]*>.*?</style>"), " ")
                    .replace(Regex("<[^>]+>"), " ")
                    .replace(Regex("\\s+"), " ")
                    .trim()
                    .ifBlank { "HTTP $statusCode response from $gatewayIp:$port ($safePath)" }
                    .take(1800)

                RouterBridgeFetchResult(
                    success = true,
                    httpCode = statusCode,
                    pageTitle = title,
                    bodyPreview = cleanPreview,
                    transportLabel = "LAN Bridge ($gatewayIp:$port)",
                    errorMessage = null,
                    rawHtml = bodyBlock.take(16_000),
                    serverHeader = serverHeader,
                )
            }
        } catch (e: Exception) {
            RouterBridgeFetchResult(
                success = false,
                httpCode = 0,
                pageTitle = "Unreachable ($gatewayIp:$port)",
                bodyPreview = e.message ?: "Connection failed",
                transportLabel = "LAN Bridge ($gatewayIp:$port)",
                errorMessage = e.message ?: "Connection failed",
            )
        }
    }

    private fun readBoundedBytes(input: InputStream, maxBytes: Int): ByteArray {
        val baos = ByteArrayOutputStream()
        val buf = ByteArray(1024)
        var total = 0
        while (total < maxBytes) {
            val read = try {
                input.read(buf, 0, minOf(buf.size, maxBytes - total))
            } catch (_: Exception) {
                break
            }
            if (read <= 0) break
            baos.write(buf, 0, read)
            total += read
        }
        return baos.toByteArray()
    }

    private fun readHttpHeaders(input: BufferedInputStream): Map<String, String>? {
        val reader = BufferedReader(InputStreamReader(input, StandardCharsets.US_ASCII))
        val requestLine = reader.readLine() ?: return null
        if (!requestLine.contains("HTTP/1.1")) return null
        val map = mutableMapOf<String, String>()
        while (true) {
            val line = reader.readLine() ?: break
            if (line.isEmpty()) break
            val idx = line.indexOf(':')
            if (idx > 0) {
                map[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
            }
        }
        return map
    }

    private fun computeWebSocketAccept(key: String): String {
        val magic = key.trim() + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
        val digest = MessageDigest.getInstance("SHA-1").digest(magic.toByteArray(StandardCharsets.US_ASCII))
        return Base64.getEncoder().encodeToString(digest)
    }

    private fun readTextFrame(input: InputStream): String? {
        val b0 = input.read()
        val b1 = input.read()
        if (b0 < 0 || b1 < 0) return null
        val masked = (b1 and 0x80) != 0
        var length = (b1 and 0x7F).toLong()
        if (length == 126L) {
            val hi = input.read()
            val lo = input.read()
            if (hi < 0 || lo < 0) return null
            length = ((hi shl 8) or lo).toLong()
        } else if (length == 127L) {
            var extended = 0L
            repeat(8) {
                val next = input.read()
                if (next < 0) return null
                extended = (extended shl 8) or next.toLong()
            }
            length = extended
        }
        if (length <= 0 || length > 64_000) return null
        val mask = if (masked) ByteArray(4).also { readFully(input, it) } else null
        val payload = ByteArray(length.toInt())
        if (!readFully(input, payload)) return null
        if (mask != null) {
            for (i in payload.indices) {
                payload[i] = (payload[i].toInt() xor mask[i % 4].toInt()).toByte()
            }
        }
        return String(payload, StandardCharsets.UTF_8)
    }

    private fun readFully(input: InputStream, target: ByteArray): Boolean {
        var offset = 0
        while (offset < target.size) {
            val read = input.read(target, offset, target.size - offset)
            if (read <= 0) return false
            offset += read
        }
        return true
    }

    private fun writeTextFrame(output: OutputStream, text: String) {
        val bytes = text.toByteArray(StandardCharsets.UTF_8)
        output.write(0x81) // FIN + text frame
        when {
            bytes.size <= 125 -> output.write(bytes.size)
            bytes.size <= 65535 -> {
                output.write(126)
                output.write((bytes.size shr 8) and 0xFF)
                output.write(bytes.size and 0xFF)
            }
            else -> {
                output.write(127)
                val len = bytes.size.toLong()
                for (shift in 56 downTo 0 step 8) {
                    output.write(((len ushr shift) and 0xFF).toInt())
                }
            }
        }
        output.write(bytes)
    }

    private fun parseBridgeResponseJson(raw: String, transport: String): RouterBridgeFetchResult {
        return try {
            val json = JSONObject(raw)
            val err = json.optString("errorMessage").takeIf { it.isNotBlank() }
            RouterBridgeFetchResult(
                success = json.optBoolean("success", false),
                httpCode = json.optInt("httpCode", 0),
                pageTitle = json.optString("pageTitle", "Router Admin"),
                bodyPreview = json.optString("bodyPreview", ""),
                transportLabel = transport,
                errorMessage = err,
                rawHtml = json.optString("rawHtml", ""),
                serverHeader = json.optString("serverHeader", ""),
            )
        } catch (e: Exception) {
            RouterBridgeFetchResult(
                success = false,
                httpCode = 0,
                pageTitle = "Bridge Parse Error",
                bodyPreview = raw.take(400),
                transportLabel = transport,
                errorMessage = e.message,
            )
        }
    }

    private fun detectLanIpv4(): String? {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            interfaces
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.inetAddresses.toList() }
                .filterIsInstance<Inet4Address>()
                .firstOrNull { !it.isLoopbackAddress && it.isSiteLocalAddress }
                ?.hostAddress
        } catch (_: Exception) {
            null
        }
    }
}
