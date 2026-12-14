package com.example.data.network

import android.net.DnsResolver
import android.os.Build
import android.os.CancellationSignal
import com.example.domain.model.DnsLookupState
import com.example.domain.model.DnsRecordItem
import com.example.domain.model.DnsVerificationStatus
import com.example.domain.model.GatewayLatencyResult
import com.example.domain.model.IspInfoSnapshot
import com.example.domain.model.NetworkTransport
import com.example.domain.model.PingSample
import com.example.domain.model.SpeedTestPhase
import com.example.domain.model.SpeedTestServer
import com.example.domain.model.SpeedTestState
import com.example.domain.model.TracerouteHop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.math.abs

object InputValidators {
    private val hostRegex = Regex("^[a-zA-Z0-9._:-]{1,253}$")
    private val domainRegex = Regex("^[a-zA-Z0-9.-]{1,253}\\.[a-zA-Z]{2,63}$")

    fun sanitizeHost(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("-")) return null
        if (!hostRegex.matches(trimmed)) return null
        return trimmed
    }

    fun sanitizeDomain(raw: String): String? {
        val trimmed = raw.trim().removePrefix("https://").removePrefix("http://").substringBefore("/")
        if (trimmed.isEmpty() || trimmed.startsWith("-")) return null
        if (!domainRegex.matches(trimmed)) return null
        return trimmed
    }
}

class ActiveDiagnosticsService {

    private val dnsExecutor = Executors.newSingleThreadExecutor()

    val availableSpeedServers: List<SpeedTestServer> = listOf(
        SpeedTestServer(
            id = "auto_nearest",
            label = "Auto — Nearest Available Server",
            hostHint = "speed.cloudflare.com",
            downloadUrl = "https://speed.cloudflare.com/__down?bytes=4000000",
            uploadUrl = "https://speed.cloudflare.com/__up",
        ),
        SpeedTestServer(
            id = "cloudflare_small",
            label = "Cloudflare Light Probe (1 MB)",
            hostHint = "speed.cloudflare.com",
            downloadUrl = "https://speed.cloudflare.com/__down?bytes=1000000",
            uploadUrl = null,
        ),
    )

    suspend fun lookupIspInfo(transport: NetworkTransport): IspInfoSnapshot = withContext(Dispatchers.IO) {
        if (transport == NetworkTransport.NONE) {
            return@withContext IspInfoSnapshot(
                connectionType = transport.label,
                errorMessage = "Device is offline.",
                detectedAtEpochMs = System.currentTimeMillis(),
            )
        }

        // 1. Free open-source endpoint (no API key / no paid API)
        val startMs = System.currentTimeMillis()
        val primary = fetchJson("https://ipwho.is/")
        val primaryLatency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
        if (primary != null && primary.optBoolean("success", false)) {
            val connObj = primary.optJSONObject("connection")
            val ip = primary.optString("ip").takeIf { it.isNotBlank() }
            val isp = connObj?.optString("isp")?.takeIf { it.isNotBlank() }
            val org = connObj?.optString("org")?.takeIf { it.isNotBlank() }
            val asnNum = connObj?.optInt("asn", 0)?.takeIf { it > 0 }?.let { "AS$it" }
            val city = primary.optString("city").takeIf { it.isNotBlank() }
            val country = primary.optString("country").takeIf { it.isNotBlank() }
            val approxLoc = listOfNotNull(city, country).joinToString(", ").takeIf { it.isNotBlank() }

            return@withContext IspInfoSnapshot(
                publicIp = ip,
                ispName = isp,
                asn = asnNum,
                organization = org,
                approximateLocation = approxLoc,
                responseLatencyMs = primaryLatency,
                isVerified = !isp.isNullOrBlank() && !asnNum.isNullOrBlank(),
                connectionType = transport.label,
                isLoading = false,
                errorMessage = null,
                detectedAtEpochMs = System.currentTimeMillis(),
            )
        }

        // 2. Fallback: public IP only via api.ipify.org (free, no key)
        val fallbackStart = System.currentTimeMillis()
        val fallback = fetchJson("https://api.ipify.org?format=json")
        val fallbackLatency = (System.currentTimeMillis() - fallbackStart).coerceAtLeast(1L)
        val fallbackIp = fallback?.optString("ip")?.takeIf { it.isNotBlank() }
        if (fallbackIp != null) {
            return@withContext IspInfoSnapshot(
                publicIp = fallbackIp,
                ispName = null,
                asn = null,
                organization = null,
                approximateLocation = null,
                responseLatencyMs = fallbackLatency,
                isVerified = false,
                connectionType = transport.label,
                isLoading = false,
                errorMessage = "Public IP resolved; ISP metadata endpoint was unreachable.",
                detectedAtEpochMs = System.currentTimeMillis(),
            )
        }

        IspInfoSnapshot(
            connectionType = transport.label,
            isLoading = false,
            errorMessage = "Unable to reach free IP/ISP lookup endpoints.",
            detectedAtEpochMs = System.currentTimeMillis(),
        )
    }

    suspend fun verifyDnsResolution(): DnsVerificationStatus = withContext(Dispatchers.IO) {
        return@withContext try {
            val resolved = InetAddress.getAllByName("cloudflare.com")
            if (resolved.isNotEmpty()) DnsVerificationStatus.VERIFIED else DnsVerificationStatus.FAILED
        } catch (_: Exception) {
            DnsVerificationStatus.FAILED
        }
    }

    suspend fun probeSingleLiveTarget(rawHost: String): PingSample = withContext(Dispatchers.IO) {
        val host = InputValidators.sanitizeHost(rawHost)
            ?: return@withContext PingSample(
                sequence = 1,
                rttMs = null,
                method = "Invalid",
                reached = false,
                detail = "Invalid host",
            )

        val resolved = try {
            InetAddress.getByName(host)
        } catch (_: Exception) {
            return@withContext PingSample(
                sequence = 1,
                rttMs = null,
                method = "DNS",
                reached = false,
                detail = "Host unreachable",
            )
        }

        val icmp = runSingleIcmpPing(resolved.hostAddress ?: host)
        if (icmp != null) {
            return@withContext PingSample(
                sequence = 1,
                rttMs = icmp,
                method = "ICMP",
                reached = true,
                detail = "ICMP reply",
            )
        }

        val tcp443 = measureTcpConnectRtt(host, 443, 1400)
        if (tcp443 != null) {
            return@withContext PingSample(
                sequence = 1,
                rttMs = tcp443,
                method = "TCP :443",
                reached = true,
                detail = "TCP connect RTT (ICMP blocked)",
            )
        }

        val tcp80 = measureTcpConnectRtt(host, 80, 1400)
        if (tcp80 != null) {
            return@withContext PingSample(
                sequence = 1,
                rttMs = tcp80,
                method = "TCP :80",
                reached = true,
                detail = "TCP connect RTT (ICMP blocked)",
            )
        }

        PingSample(
            sequence = 1,
            rttMs = null,
            method = "ICMP/TCP",
            reached = false,
            detail = "Timeout",
        )
    }

    suspend fun measureGatewayLatency(gatewayIp: String?): GatewayLatencyResult = withContext(Dispatchers.IO) {
        val safeIp = gatewayIp?.let(InputValidators::sanitizeHost)
            ?: return@withContext GatewayLatencyResult(
                gatewayIp = null,
                statusLabel = "Unavailable",
            )

        val icmpRtt = runSingleIcmpPing(safeIp)
        if (icmpRtt != null) {
            return@withContext GatewayLatencyResult(
                gatewayIp = safeIp,
                latencyMs = icmpRtt,
                method = "ICMP",
                statusLabel = "Reachable",
                measuredAtEpochMs = System.currentTimeMillis(),
            )
        }

        // Fallback: check TCP 80 / 443 or InetAddress.isReachable
        val tcpRtt = measureTcpConnectRtt(safeIp, 80, 1200)
            ?: measureTcpConnectRtt(safeIp, 443, 1200)
        if (tcpRtt != null) {
            return@withContext GatewayLatencyResult(
                gatewayIp = safeIp,
                latencyMs = tcpRtt,
                method = "TCP",
                statusLabel = "Reachable",
                measuredAtEpochMs = System.currentTimeMillis(),
            )
        }

        val startNs = System.nanoTime()
        val reachable = try {
            InetAddress.getByName(safeIp).isReachable(1200)
        } catch (_: Exception) {
            false
        }
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0
        if (reachable) {
            GatewayLatencyResult(
                gatewayIp = safeIp,
                latencyMs = elapsedMs,
                method = "Reachable",
                statusLabel = "Reachable",
                measuredAtEpochMs = System.currentTimeMillis(),
            )
        } else {
            GatewayLatencyResult(
                gatewayIp = safeIp,
                latencyMs = null,
                method = null,
                statusLabel = "Unreachable / ICMP blocked",
                measuredAtEpochMs = System.currentTimeMillis(),
            )
        }
    }

    fun runPingStream(rawHost: String, count: Int = 6): Flow<PingSample> = flow {
        val host = InputValidators.sanitizeHost(rawHost)
            ?: throw IllegalArgumentException("Enter a valid hostname or IP address.")

        // Resolve once first so unreachable/unknown domain fails honestly
        InetAddress.getByName(host)

        for (seq in 1..count) {
            if (!currentCoroutineContext().isActive) break
            val icmp = runSingleIcmpPing(host)
            if (icmp != null) {
                emit(
                    PingSample(
                        sequence = seq,
                        rttMs = icmp,
                        method = "ICMP",
                        reached = true,
                        detail = "ICMP reply from $host",
                    )
                )
            } else {
                val tcp = measureTcpConnectRtt(host, 443, 1800)
                    ?: measureTcpConnectRtt(host, 80, 1800)
                if (tcp != null) {
                    emit(
                        PingSample(
                            sequence = seq,
                            rttMs = tcp,
                            method = "TCP",
                            reached = true,
                            detail = "TCP connect RTT to $host (ICMP unavailable)",
                        )
                    )
                } else {
                    emit(
                        PingSample(
                            sequence = seq,
                            rttMs = null,
                            method = "ICMP/TCP",
                            reached = false,
                            detail = "Request timed out",
                        )
                    )
                }
            }
            if (seq < count) delay(450)
        }
    }.flowOn(Dispatchers.IO)

    suspend fun lookupDns(rawDomain: String): DnsLookupState = withContext(Dispatchers.IO) {
        val domain = InputValidators.sanitizeDomain(rawDomain)
            ?: return@withContext DnsLookupState(
                domain = rawDomain,
                statusLabel = "Invalid Domain",
                errorMessage = "Enter a valid domain name (e.g., example.org).",
            )

        val startMs = System.currentTimeMillis()
        val results = mutableListOf<DnsRecordItem>()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            results += queryDnsResolver(domain, DnsResolver.TYPE_A, "A")
            results += queryDnsResolver(domain, DnsResolver.TYPE_AAAA, "AAAA")
            results += queryDnsResolver(domain, 5 /* TYPE_CNAME */, "CNAME")
        }

        if (results.isEmpty()) {
            try {
                val addresses = InetAddress.getAllByName(domain)
                addresses.forEach { addr ->
                    when (addr) {
                        is Inet4Address -> addr.hostAddress?.let {
                            results += DnsRecordItem(type = "A", value = it)
                        }
                        is Inet6Address -> addr.hostAddress?.let {
                            results += DnsRecordItem(type = "AAAA", value = it)
                        }
                    }
                }
            } catch (e: Exception) {
                return@withContext DnsLookupState(
                    domain = domain,
                    isLoading = false,
                    statusLabel = "Resolution Failed",
                    responseTimeMs = System.currentTimeMillis() - startMs,
                    records = emptyList(),
                    errorMessage = e.message ?: "Host not found or network unavailable.",
                )
            }
        }

        val elapsed = System.currentTimeMillis() - startMs
        val distinct = results.distinctBy { "${it.type}:${it.value}" }
        DnsLookupState(
            domain = domain,
            isLoading = false,
            statusLabel = if (distinct.isNotEmpty()) "Resolved (${distinct.size} records)" else "No Records Found",
            responseTimeMs = elapsed,
            records = distinct,
            errorMessage = if (distinct.isEmpty()) "No A, AAAA, or CNAME records returned." else null,
        )
    }

    fun runTracerouteStream(rawHost: String, maxHops: Int = 15): Flow<TracerouteHop> = flow {
        val host = InputValidators.sanitizeHost(rawHost)
            ?: throw IllegalArgumentException("Enter a valid hostname or IP address.")

        val destAddress = InetAddress.getByName(host).hostAddress
            ?: throw IllegalArgumentException("Unable to resolve destination IP.")

        for (ttl in 1..maxHops) {
            if (!currentCoroutineContext().isActive) break
            val hop = probeHopWithPing(host, ttl)
            emit(hop)
            if (hop.address != null && hop.address == destAddress) {
                break
            }
            delay(200)
        }
    }.flowOn(Dispatchers.IO)

    fun runSpeedTestStream(server: SpeedTestServer): Flow<SpeedTestState> = flow {
        emit(
            SpeedTestState(
                selectedServer = server,
                phase = SpeedTestPhase.LATENCY,
                progress = 0.08f,
                statusMessage = "Measuring HTTPS latency & jitter...",
            )
        )

        val rtts = mutableListOf<Double>()
        repeat(4) {
            val rtt = measureTcpConnectRtt(server.hostHint, 443, 2500)
            if (rtt != null) rtts += rtt
            delay(100)
        }

        if (rtts.isEmpty()) {
            emit(
                SpeedTestState(
                    selectedServer = server,
                    phase = SpeedTestPhase.UNAVAILABLE,
                    progress = 0f,
                    statusMessage = "Speed test unavailable: unable to reach ${server.hostHint}.",
                )
            )
            return@flow
        }

        val pingMs = rtts.average()
        val jitterMs = if (rtts.size > 1) {
            rtts.zipWithNext { a, b -> abs(a - b) }.average()
        } else {
            0.0
        }

        emit(
            SpeedTestState(
                selectedServer = server,
                phase = SpeedTestPhase.DOWNLOAD,
                pingMs = pingMs,
                jitterMs = jitterMs,
                progress = 0.28f,
                statusMessage = "Measuring live HTTPS download throughput...",
            )
        )

        val downloadResult = measureHttpDownloadMbps(server.downloadUrl)
        if (downloadResult == null) {
            emit(
                SpeedTestState(
                    selectedServer = server,
                    phase = SpeedTestPhase.UNAVAILABLE,
                    pingMs = pingMs,
                    jitterMs = jitterMs,
                    progress = 0f,
                    statusMessage = "Download probe failed or connection was interrupted.",
                )
            )
            return@flow
        }

        val (downloadMbps, downBytes) = downloadResult
        var totalBytes = downBytes
        var uploadMbps: Double? = null

        if (server.uploadUrl != null) {
            emit(
                SpeedTestState(
                    selectedServer = server,
                    phase = SpeedTestPhase.UPLOAD,
                    downloadMbps = downloadMbps,
                    pingMs = pingMs,
                    jitterMs = jitterMs,
                    bytesTransferred = totalBytes,
                    progress = 0.72f,
                    statusMessage = "Measuring live HTTPS upload throughput...",
                )
            )
            val uploadResult = measureHttpUploadMbps(server.uploadUrl)
            if (uploadResult != null) {
                uploadMbps = uploadResult.first
                totalBytes += uploadResult.second
            }
        }

        val finalNote = if (server.uploadUrl != null && uploadMbps == null) {
            "Download & latency measured. Upload probe was unavailable on this link."
        } else if (server.uploadUrl == null) {
            "Download & latency measured (upload disabled for light 1 MB probe)."
        } else {
            "Live HTTPS speed test completed."
        }

        emit(
            SpeedTestState(
                selectedServer = server,
                phase = SpeedTestPhase.COMPLETED,
                downloadMbps = downloadMbps,
                uploadMbps = uploadMbps,
                pingMs = pingMs,
                jitterMs = jitterMs,
                bytesTransferred = totalBytes,
                progress = 1f,
                statusMessage = finalNote,
            )
        )
    }.flowOn(Dispatchers.IO)

    private fun fetchJson(urlString: String): JSONObject? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                connectTimeout = 4_000
                readTimeout = 4_000
                requestMethod = "GET"
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode in 200..299) {
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                JSONObject(body)
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun runSingleIcmpPing(host: String): Double? {
        return try {
            val process = ProcessBuilder("/system/bin/ping", "-c", "1", "-W", "2", host)
                .redirectErrorStream(true)
                .start()
            val output = BufferedReader(InputStreamReader(process.inputStream)).use { it.readText() }
            val exitCode = process.waitFor()
            if (exitCode == 0) {
                val match = Regex("time=([0-9]+(?:\\.[0-9]+)?)\\s*ms").find(output)
                match?.groupValues?.getOrNull(1)?.toDoubleOrNull()
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun probeHopWithPing(host: String, ttl: Int): TracerouteHop {
        return try {
            val startNs = System.nanoTime()
            val process = ProcessBuilder("/system/bin/ping", "-c", "1", "-t", ttl.toString(), "-W", "2", host)
                .redirectErrorStream(true)
                .start()
            val output = BufferedReader(InputStreamReader(process.inputStream)).use { it.readText() }
            process.waitFor()
            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0

            val rtt = Regex("time=([0-9]+(?:\\.[0-9]+)?)\\s*ms").find(output)
                ?.groupValues?.getOrNull(1)?.toDoubleOrNull()
            val fromIp = Regex("From\\s+([0-9a-fA-F.:]+)").find(output)
                ?.groupValues?.getOrNull(1)
                ?: Regex("from\\s+(?:[^\\s(]+\\s*\\()?([0-9a-fA-F.:]+)\\)?").find(output)
                    ?.groupValues?.getOrNull(1)

            when {
                output.contains("Operation not permitted", ignoreCase = true) ||
                    output.contains("Permission denied", ignoreCase = true) -> TracerouteHop(
                    ttl = ttl,
                    address = null,
                    rttMs = null,
                    timedOut = true,
                    note = "Android OS restricted ICMP TTL probe",
                )
                fromIp != null -> TracerouteHop(
                    ttl = ttl,
                    address = fromIp,
                    rttMs = rtt ?: elapsedMs,
                    timedOut = false,
                )
                else -> TracerouteHop(
                    ttl = ttl,
                    address = null,
                    rttMs = null,
                    timedOut = true,
                    note = "No reply (*)",
                )
            }
        } catch (e: Exception) {
            TracerouteHop(
                ttl = ttl,
                address = null,
                rttMs = null,
                timedOut = true,
                note = e.message ?: "Probe error",
            )
        }
    }

    private fun measureTcpConnectRtt(host: String, port: Int, timeoutMs: Int): Double? {
        return try {
            Socket().use { socket ->
                val startNs = System.nanoTime()
                socket.connect(InetSocketAddress(host, port), timeoutMs)
                (System.nanoTime() - startNs) / 1_000_000.0
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun measureHttpDownloadMbps(urlString: String): Pair<Double, Long>? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                connectTimeout = 4_000
                readTimeout = 5_000
                useCaches = false
            }
            if (conn.responseCode !in 200..299) return null
            val buffer = ByteArray(16 * 1024)
            var totalBytes = 0L
            val startNs = System.nanoTime()
            conn.inputStream.use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    totalBytes += read
                    if ((System.nanoTime() - startNs) > 4_500_000_000L) break
                }
            }
            val elapsedSec = (System.nanoTime() - startNs) / 1_000_000_000.0
            if (totalBytes < 1024 || elapsedSec <= 0.0) null
            else ((totalBytes * 8.0) / (elapsedSec * 1_000_000.0)) to totalBytes
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun measureHttpUploadMbps(urlString: String): Pair<Double, Long>? {
        var conn: HttpURLConnection? = null
        return try {
            val payloadSize = 512 * 1024 // 512 KB lightweight probe
            val chunk = ByteArray(16 * 1024) { 0x5A }
            conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                connectTimeout = 4_000
                readTimeout = 5_000
                requestMethod = "POST"
                doOutput = true
                setFixedLengthStreamingMode(payloadSize)
                setRequestProperty("Content-Type", "application/octet-stream")
            }
            val startNs = System.nanoTime()
            var sent = 0L
            conn.outputStream.use { out ->
                while (sent < payloadSize) {
                    val toWrite = minOf(chunk.size.toLong(), payloadSize - sent).toInt()
                    out.write(chunk, 0, toWrite)
                    sent += toWrite
                }
                out.flush()
            }
            val code = conn.responseCode
            val elapsedSec = (System.nanoTime() - startNs) / 1_000_000_000.0
            if (code in 200..299 && elapsedSec > 0.0) {
                ((sent * 8.0) / (elapsedSec * 1_000_000.0)) to sent
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private suspend fun queryDnsResolver(
        domain: String,
        qType: Int,
        label: String,
    ): List<DnsRecordItem> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return emptyList()
        return suspendCancellableCoroutine { cont ->
            val cancelSignal = CancellationSignal()
            cont.invokeOnCancellation { cancelSignal.cancel() }
            try {
                DnsResolver.getInstance().rawQuery(
                    null,
                    domain,
                    DnsResolver.CLASS_IN,
                    qType,
                    DnsResolver.FLAG_EMPTY,
                    dnsExecutor,
                    cancelSignal,
                    object : DnsResolver.Callback<ByteArray> {
                        override fun onAnswer(answer: ByteArray, rcode: Int) {
                            val parsed = if (rcode == 0) parseDnsWireAnswer(answer, label) else emptyList()
                            if (cont.isActive) cont.resume(parsed)
                        }

                        override fun onError(error: DnsResolver.DnsException) {
                            if (cont.isActive) cont.resume(emptyList())
                        }
                    },
                )
            } catch (_: Exception) {
                if (cont.isActive) cont.resume(emptyList())
            }
        }
    }

    private fun parseDnsWireAnswer(packet: ByteArray, expectedLabel: String): List<DnsRecordItem> {
        if (packet.size < 12) return emptyList()
        val buf = ByteBuffer.wrap(packet)
        buf.position(4)
        val qdCount = buf.short.toInt() and 0xFFFF
        val anCount = buf.short.toInt() and 0xFFFF
        buf.short // nsCount
        buf.short // arCount

        fun skipName() {
            while (buf.hasRemaining()) {
                val len = buf.get().toInt() and 0xFF
                if (len == 0) break
                if ((len and 0xC0) == 0xC0) {
                    if (buf.hasRemaining()) buf.get()
                    break
                }
                if (buf.remaining() < len) break
                buf.position(buf.position() + len)
            }
        }

        fun readName(offset: Int): String {
            val sb = StringBuilder()
            var pos = offset
            var jumps = 0
            while (pos < packet.size && jumps < 10) {
                val len = packet[pos].toInt() and 0xFF
                if (len == 0) break
                if ((len and 0xC0) == 0xC0) {
                    if (pos + 1 >= packet.size) break
                    val ptr = ((len and 0x3F) shl 8) or (packet[pos + 1].toInt() and 0xFF)
                    pos = ptr
                    jumps++
                } else {
                    pos++
                    if (pos + len > packet.size) break
                    if (sb.isNotEmpty()) sb.append('.')
                    sb.append(String(packet, pos, len, Charsets.US_ASCII))
                    pos += len
                }
            }
            return sb.toString()
        }

        repeat(qdCount) {
            skipName()
            if (buf.remaining() >= 4) buf.position(buf.position() + 4)
        }

        val items = mutableListOf<DnsRecordItem>()
        repeat(anCount) {
            if (!buf.hasRemaining()) return@repeat
            skipName()
            if (buf.remaining() < 10) return@repeat
            val rType = buf.short.toInt() and 0xFFFF
            buf.short // class
            val ttl = buf.int.toLong() and 0xFFFFFFFFL
            val rdLength = buf.short.toInt() and 0xFFFF
            if (buf.remaining() < rdLength) return@repeat
            val rDataOffset = buf.position()
            val raw = ByteArray(rdLength)
            buf.get(raw)

            when {
                rType == 1 && rdLength == 4 -> {
                    val ip = InetAddress.getByAddress(raw).hostAddress
                    if (!ip.isNullOrBlank()) items += DnsRecordItem("A", ip, ttl)
                }
                rType == 28 && rdLength == 16 -> {
                    val ip = InetAddress.getByAddress(raw).hostAddress
                    if (!ip.isNullOrBlank()) items += DnsRecordItem("AAAA", ip, ttl)
                }
                rType == 5 -> {
                    val cname = readName(rDataOffset)
                    if (cname.isNotBlank()) items += DnsRecordItem(expectedLabel, cname, ttl)
                }
            }
        }
        return items
    }
}
