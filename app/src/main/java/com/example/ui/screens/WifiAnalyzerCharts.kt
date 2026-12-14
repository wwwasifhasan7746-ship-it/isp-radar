package com.example.ui.screens

import android.graphics.Paint
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.network.WifiLatencyTargetItem
import com.example.data.network.WifiSignalSample
import com.example.data.network.WifiThroughputSample
import com.example.domain.analyzer.BandChannelAnalysis
import com.example.domain.model.WifiBand
import com.example.domain.model.WifiSignalQuality
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.LightBgSecondary
import com.example.ui.theme.PrimaryBlue
import com.example.ui.theme.SecondaryCyan
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max

@Composable
fun RssiStrengthBar(
    rssiDbm: Int?,
    quality: WifiSignalQuality,
    modifier: Modifier = Modifier,
) {
    val ratio = rssiDbm?.let { ((it + 100) / 60f).coerceIn(0.05f, 1f) } ?: 0f
    val barColor = when (quality) {
        WifiSignalQuality.EXCELLENT, WifiSignalQuality.GOOD -> StatusSuccess
        WifiSignalQuality.FAIR -> StatusWarning
        WifiSignalQuality.WEAK -> StatusError
        WifiSignalQuality.UNAVAILABLE -> TextTertiary.copy(alpha = 0.35f)
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = rssiDbm?.let { "$it dBm" } ?: "Unavailable",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = if (rssiDbm != null) barColor else TextSecondary,
            )
            Text(
                text = quality.label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (rssiDbm != null) barColor else TextSecondary,
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(LightBgSecondary),
        ) {
            if (ratio > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(ratio)
                        .height(10.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(barColor),
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("-100 dBm", style = MaterialTheme.typography.labelSmall, color = TextTertiary)
            Text("-67 dBm", style = MaterialTheme.typography.labelSmall, color = TextTertiary)
            Text("-40 dBm", style = MaterialTheme.typography.labelSmall, color = TextTertiary)
        }
    }
}

@Composable
fun WifiChannelChartCanvas(
    analysis: BandChannelAnalysis,
    connectedBssid: String?,
    modifier: Modifier = Modifier,
) {
    val channels = analysis.channelsToPlot
    val aps = analysis.accessPoints
    val density = LocalDensity.current
    val labelTextColor = TextSecondary.toArgb()
    val axisPaint = remember(density, labelTextColor) {
        Paint().apply {
            isAntiAlias = true
            color = labelTextColor
            textSize = with(density) { 10.sp.toPx() }
            textAlign = Paint.Align.CENTER
        }
    }

    val apPalette = remember {
        listOf(PrimaryBlue, SecondaryCyan, StatusSuccess, StatusWarning, StatusError)
    }

    if (!analysis.isSupported || channels.isEmpty() || aps.isEmpty()) {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.small,
            color = LightBgSecondary,
            border = BorderStroke(1.dp, BorderSubtle),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 28.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = when {
                        !analysis.isSupported -> "${analysis.band.label} is not supported on this device/API."
                        else -> "No ${analysis.band.label} networks detected in the latest scan. Run Scan Nearby Wi-Fi when ${analysis.band.label} APs are in range."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
        }
        return
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.small,
        color = LightBgSecondary,
        border = BorderStroke(1.dp, BorderSubtle),
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(172.dp)
                .padding(horizontal = 10.dp, vertical = 10.dp),
        ) {
            val leftPad = 28.dp.toPx()
            val rightPad = 12.dp.toPx()
            val topPad = 10.dp.toPx()
            val bottomPad = 24.dp.toPx()
            val chartW = (size.width - leftPad - rightPad).coerceAtLeast(10f)
            val chartH = (size.height - topPad - bottomPad).coerceAtLeast(10f)

            val dbLevels = listOf(-40, -60, -80, -100)
            axisPaint.textAlign = Paint.Align.RIGHT
            dbLevels.forEach { dbm ->
                val norm = ((dbm + 100) / 70f).coerceIn(0f, 1f)
                val y = topPad + chartH * (1f - norm)
                drawLine(
                    color = BorderSubtle,
                    start = Offset(leftPad, y),
                    end = Offset(leftPad + chartW, y),
                    strokeWidth = 1.dp.toPx(),
                )
                drawContext.canvas.nativeCanvas.drawText(
                    "$dbm",
                    leftPad - 4.dp.toPx(),
                    y + 3.dp.toPx(),
                    axisPaint,
                )
            }

            val indexByChannel = channels.withIndex().associate { it.value to it.index }
            val slotCount = channels.size.coerceAtLeast(1)
            fun xForChannel(ch: Int): Float {
                val idx = indexByChannel[ch] ?: 0
                return if (slotCount == 1) {
                    leftPad + chartW / 2f
                } else {
                    leftPad + (idx.toFloat() / (slotCount - 1)) * chartW
                }
            }

            axisPaint.textAlign = Paint.Align.CENTER
            val labelStep = if (channels.size > 10) 2 else 1
            channels.forEachIndexed { idx, ch ->
                if (idx % labelStep == 0 || idx == channels.lastIndex) {
                    val x = xForChannel(ch)
                    drawContext.canvas.nativeCanvas.drawText(
                        "$ch",
                        x,
                        topPad + chartH + 16.dp.toPx(),
                        axisPaint,
                    )
                }
            }

            val baseY = topPad + chartH
            aps.forEachIndexed { apIdx, ap ->
                val ch = ap.channel ?: return@forEachIndexed
                if (ch !in indexByChannel) return@forEachIndexed
                val centerX = xForChannel(ch)
                val peakNorm = ((ap.rssiDbm + 100) / 70f).coerceIn(0.06f, 1f)
                val peakY = topPad + chartH * (1f - peakNorm)

                val halfSpanPx = when (analysis.band) {
                    WifiBand.BAND_2_4_GHZ -> {
                        val stepPx = chartW / (channels.size - 1).coerceAtLeast(1)
                        stepPx * 2f
                    }
                    else -> {
                        val stepPx = if (channels.size > 1) chartW / (channels.size - 1) else chartW * 0.45f
                        (stepPx * 0.42f).coerceIn(14.dp.toPx(), 42.dp.toPx())
                    }
                }
                val startX = (centerX - halfSpanPx).coerceAtLeast(leftPad)
                val endX = (centerX + halfSpanPx).coerceAtMost(leftPad + chartW)

                val isConnected = !connectedBssid.isNullOrBlank() &&
                    ap.bssid.equals(connectedBssid, ignoreCase = true)
                val strokeColor = if (isConnected) {
                    PrimaryBlue
                } else {
                    apPalette[apIdx % apPalette.size]
                }

                val curve = Path().apply {
                    moveTo(startX, baseY)
                    quadraticTo(
                        centerX,
                        peakY - (baseY - peakY) * 0.18f,
                        endX,
                        baseY,
                    )
                }
                drawPath(
                    path = curve,
                    color = strokeColor.copy(alpha = if (isConnected) 0.22f else 0.12f),
                )
                drawPath(
                    path = curve,
                    color = strokeColor,
                    style = Stroke(
                        width = if (isConnected) 2.6.dp.toPx() else 1.8.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                )
                drawCircle(
                    color = strokeColor,
                    radius = if (isConnected) 4.dp.toPx() else 3.dp.toPx(),
                    center = Offset(centerX, peakY),
                )
            }
        }
    }
}

@Composable
fun WifiSignalHistoryGraph(
    samples: List<WifiSignalSample>,
    modifier: Modifier = Modifier,
) {
    val validPoints = samples.filter { it.rssiDbm != null }
    if (validPoints.size < 2) {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.small,
            color = LightBgSecondary,
            border = BorderStroke(1.dp, BorderSubtle),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (samples.isEmpty()) {
                        "No live RSSI samples yet. Tap Start Signal Monitor to record real measurements."
                    } else {
                        "Collecting real RSSI samples (${validPoints.size}/2 minimum for graph)..."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
        }
        return
    }

    val density = LocalDensity.current
    val labelTextColor = TextSecondary.toArgb()
    val axisPaint = remember(density, labelTextColor) {
        Paint().apply {
            isAntiAlias = true
            color = labelTextColor
            textSize = with(density) { 10.sp.toPx() }
            textAlign = Paint.Align.RIGHT
        }
    }

    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.ENGLISH) }
    val firstTs = timeFmt.format(Date(samples.first().timestampMs))
    val lastTs = timeFmt.format(Date(samples.last().timestampMs))

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.small,
        color = LightBgSecondary,
        border = BorderStroke(1.dp, BorderSubtle),
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(130.dp),
            ) {
                val leftPad = 30.dp.toPx()
                val rightPad = 8.dp.toPx()
                val topPad = 8.dp.toPx()
                val bottomPad = 8.dp.toPx()
                val w = (size.width - leftPad - rightPad).coerceAtLeast(10f)
                val h = (size.height - topPad - bottomPad).coerceAtLeast(10f)

                listOf(-40, -65, -90).forEach { db ->
                    val norm = ((db + 100) / 70f).coerceIn(0f, 1f)
                    val y = topPad + h * (1f - norm)
                    drawLine(
                        color = BorderSubtle,
                        start = Offset(leftPad, y),
                        end = Offset(leftPad + w, y),
                        strokeWidth = 1.dp.toPx(),
                    )
                    drawContext.canvas.nativeCanvas.drawText(
                        "$db",
                        leftPad - 4.dp.toPx(),
                        y + 3.dp.toPx(),
                        axisPaint,
                    )
                }

                val linePath = Path()
                val fillPath = Path()
                val stepX = w / (samples.size - 1).coerceAtLeast(1)
                var started = false
                var lastX = leftPad
                val baseY = topPad + h

                samples.forEachIndexed { idx, sample ->
                    val rssi = sample.rssiDbm
                    if (rssi == null) {
                        started = false
                    } else {
                        val x = leftPad + idx * stepX
                        val norm = ((rssi + 100) / 70f).coerceIn(0.03f, 1f)
                        val y = topPad + h * (1f - norm)
                        if (!started) {
                            linePath.moveTo(x, y)
                            fillPath.moveTo(x, baseY)
                            fillPath.lineTo(x, y)
                            started = true
                        } else {
                            linePath.lineTo(x, y)
                            fillPath.lineTo(x, y)
                        }
                        lastX = x
                        drawCircle(
                            color = PrimaryBlue,
                            radius = 2.6.dp.toPx(),
                            center = Offset(x, y),
                        )
                    }
                }

                if (started) {
                    fillPath.lineTo(lastX, baseY)
                    fillPath.close()
                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            listOf(PrimaryBlue.copy(alpha = 0.22f), Color.Transparent),
                            startY = topPad,
                            endY = baseY,
                        ),
                    )
                }

                drawPath(
                    path = linePath,
                    color = PrimaryBlue,
                    style = Stroke(
                        width = 2.2.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 30.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(firstTs, style = MaterialTheme.typography.labelSmall, color = TextTertiary)
                Text("${samples.size} samples", style = MaterialTheme.typography.labelSmall, color = TextTertiary)
                Text(lastTs, style = MaterialTheme.typography.labelSmall, color = TextTertiary)
            }
        }
    }
}

@Composable
fun WifiThroughputHistoryGraph(
    samples: List<WifiThroughputSample>,
    isSupported: Boolean,
    modifier: Modifier = Modifier,
) {
    if (!isSupported) {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.small,
            color = LightBgSecondary,
            border = BorderStroke(1.dp, BorderSubtle),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Unavailable — TrafficStats counters are not supported on this device.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
        }
        return
    }

    if (samples.size < 2) {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.small,
            color = LightBgSecondary,
            border = BorderStroke(1.dp, BorderSubtle),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (samples.isEmpty()) {
                        "No live throughput samples yet. Tap Start Throughput Monitor to begin."
                    } else {
                        "Collecting live TrafficStats deltas (${samples.size}/2 minimum for graph)..."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
        }
        return
    }

    val density = LocalDensity.current
    val labelTextColor = TextSecondary.toArgb()
    val axisPaint = remember(density, labelTextColor) {
        Paint().apply {
            isAntiAlias = true
            color = labelTextColor
            textSize = with(density) { 10.sp.toPx() }
            textAlign = Paint.Align.RIGHT
        }
    }

    val maxMbps = remember(samples) {
        val rawMax = samples.maxOfOrNull {
            max(it.downloadMbps ?: 0.0, it.uploadMbps ?: 0.0)
        } ?: 1.0
        max(0.5, rawMax * 1.15)
    }

    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.ENGLISH) }
    val firstTs = timeFmt.format(Date(samples.first().timestampMs))
    val lastTs = timeFmt.format(Date(samples.last().timestampMs))

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.small,
        color = LightBgSecondary,
        border = BorderStroke(1.dp, BorderSubtle),
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GraphLegendDot(color = PrimaryBlue, label = "Download (Mbps)")
                GraphLegendDot(color = SecondaryCyan, label = "Upload (Mbps)")
            }
            Spacer(modifier = Modifier.height(6.dp))
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(132.dp),
            ) {
                val leftPad = 36.dp.toPx()
                val rightPad = 8.dp.toPx()
                val topPad = 8.dp.toPx()
                val bottomPad = 8.dp.toPx()
                val w = (size.width - leftPad - rightPad).coerceAtLeast(10f)
                val h = (size.height - topPad - bottomPad).coerceAtLeast(10f)

                listOf(1f, 0.5f, 0f).forEach { fraction ->
                    val y = topPad + h * (1f - fraction)
                    val valMbps = maxMbps * fraction
                    drawLine(
                        color = BorderSubtle,
                        start = Offset(leftPad, y),
                        end = Offset(leftPad + w, y),
                        strokeWidth = 1.dp.toPx(),
                    )
                    val label = if (valMbps >= 10.0) "${valMbps.toInt()}" else "%.1f".format(Locale.ENGLISH, valMbps)
                    drawContext.canvas.nativeCanvas.drawText(
                        label,
                        leftPad - 4.dp.toPx(),
                        y + 3.dp.toPx(),
                        axisPaint,
                    )
                }

                val stepX = w / (samples.size - 1).coerceAtLeast(1)
                val downPath = Path()
                val upPath = Path()
                var downStarted = false
                var upStarted = false

                samples.forEachIndexed { idx, s ->
                    val x = leftPad + idx * stepX
                    s.downloadMbps?.let { dl ->
                        val norm = (dl / maxMbps).toFloat().coerceIn(0.02f, 1f)
                        val y = topPad + h * (1f - norm)
                        if (!downStarted) {
                            downPath.moveTo(x, y)
                            downStarted = true
                        } else {
                            downPath.lineTo(x, y)
                        }
                        drawCircle(PrimaryBlue, 2.4.dp.toPx(), Offset(x, y))
                    } ?: run { downStarted = false }

                    s.uploadMbps?.let { ul ->
                        val norm = (ul / maxMbps).toFloat().coerceIn(0.02f, 1f)
                        val y = topPad + h * (1f - norm)
                        if (!upStarted) {
                            upPath.moveTo(x, y)
                            upStarted = true
                        } else {
                            upPath.lineTo(x, y)
                        }
                        drawCircle(SecondaryCyan, 2.4.dp.toPx(), Offset(x, y))
                    } ?: run { upStarted = false }
                }

                if (downStarted) {
                    drawPath(
                        path = downPath,
                        color = PrimaryBlue,
                        style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }
                if (upStarted) {
                    drawPath(
                        path = upPath,
                        color = SecondaryCyan,
                        style = Stroke(width = 2.0.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 36.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(firstTs, style = MaterialTheme.typography.labelSmall, color = TextTertiary)
                Text("${samples.size} samples", style = MaterialTheme.typography.labelSmall, color = TextTertiary)
                Text(lastTs, style = MaterialTheme.typography.labelSmall, color = TextTertiary)
            }
        }
    }
}

@Composable
fun WifiLatencyHistoryGraph(
    targets: List<WifiLatencyTargetItem>,
    timestampsMs: List<Long>,
    modifier: Modifier = Modifier,
) {
    val hasEnoughPoints = timestampsMs.size >= 2 && targets.any { t -> t.historyMs.count { it != null } >= 1 }
    if (!hasEnoughPoints) {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.small,
            color = LightBgSecondary,
            border = BorderStroke(1.dp, BorderSubtle),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (timestampsMs.isEmpty()) {
                        "No live latency rounds yet. Tap Start Latency Monitor to probe targets."
                    } else {
                        "Collecting live RTT rounds (${timestampsMs.size}/2 minimum for graph)..."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
        }
        return
    }

    val seriesColors = remember {
        listOf(PrimaryBlue, SecondaryCyan, StatusSuccess, StatusWarning)
    }

    val maxRtt = remember(targets) {
        val rawMax = targets.flatMap { it.historyMs }.filterNotNull().maxOrNull() ?: 60.0
        max(50.0, rawMax * 1.15)
    }

    val density = LocalDensity.current
    val labelTextColor = TextSecondary.toArgb()
    val axisPaint = remember(density, labelTextColor) {
        Paint().apply {
            isAntiAlias = true
            color = labelTextColor
            textSize = with(density) { 10.sp.toPx() }
            textAlign = Paint.Align.RIGHT
        }
    }

    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.ENGLISH) }
    val firstTs = timeFmt.format(Date(timestampsMs.first()))
    val lastTs = timeFmt.format(Date(timestampsMs.last()))

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.small,
        color = LightBgSecondary,
        border = BorderStroke(1.dp, BorderSubtle),
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                targets.forEachIndexed { idx, item ->
                    val shortName = when (item.label) {
                        "Router Gateway" -> "Gateway"
                        "DNS Server" -> "DNS"
                        else -> item.label
                    }
                    GraphLegendDot(
                        color = seriesColors[idx % seriesColors.size],
                        label = shortName,
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(132.dp),
            ) {
                val leftPad = 36.dp.toPx()
                val rightPad = 8.dp.toPx()
                val topPad = 8.dp.toPx()
                val bottomPad = 8.dp.toPx()
                val w = (size.width - leftPad - rightPad).coerceAtLeast(10f)
                val h = (size.height - topPad - bottomPad).coerceAtLeast(10f)

                listOf(1f, 0.5f, 0f).forEach { fraction ->
                    val y = topPad + h * (1f - fraction)
                    val msVal = (maxRtt * fraction).toInt()
                    drawLine(
                        color = BorderSubtle,
                        start = Offset(leftPad, y),
                        end = Offset(leftPad + w, y),
                        strokeWidth = 1.dp.toPx(),
                    )
                    drawContext.canvas.nativeCanvas.drawText(
                        "${msVal}ms",
                        leftPad - 4.dp.toPx(),
                        y + 3.dp.toPx(),
                        axisPaint,
                    )
                }

                targets.forEachIndexed { targetIdx, target ->
                    val hist = target.historyMs
                    if (hist.isEmpty()) return@forEachIndexed
                    val lineColor = seriesColors[targetIdx % seriesColors.size]
                    val path = Path()
                    var started = false
                    val stepX = w / (timestampsMs.size - 1).coerceAtLeast(1)
                    val offsetIdx = (timestampsMs.size - hist.size).coerceAtLeast(0)

                    hist.forEachIndexed { idx, rtt ->
                        if (rtt == null) {
                            started = false
                        } else {
                            val x = leftPad + (offsetIdx + idx) * stepX
                            val norm = (rtt / maxRtt).toFloat().coerceIn(0.02f, 1f)
                            val y = topPad + h * (1f - norm)
                            if (!started) {
                                path.moveTo(x, y)
                                started = true
                            } else {
                                path.lineTo(x, y)
                            }
                            drawCircle(lineColor, 2.3.dp.toPx(), Offset(x, y))
                        }
                    }

                    if (started) {
                        drawPath(
                            path = path,
                            color = lineColor,
                            style = Stroke(width = 2.0.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 36.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(firstTs, style = MaterialTheme.typography.labelSmall, color = TextTertiary)
                Text("${timestampsMs.size} rounds", style = MaterialTheme.typography.labelSmall, color = TextTertiary)
                Text(lastTs, style = MaterialTheme.typography.labelSmall, color = TextTertiary)
            }
        }
    }
}

@Composable
private fun GraphLegendDot(
    color: Color,
    label: String,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
        )
    }
}
