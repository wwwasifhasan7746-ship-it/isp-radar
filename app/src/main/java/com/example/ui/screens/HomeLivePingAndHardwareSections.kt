package com.example.ui.screens

import android.text.format.Formatter
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.NetworkPing
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.model.LivePingInterval
import com.example.domain.model.LivePingStatus
import com.example.domain.model.LivePingTarget
import com.example.ui.components.LightCard
import com.example.ui.components.PillTone
import com.example.ui.components.StatusPill
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.DividerSubtle
import com.example.ui.theme.LightBgSecondary
import com.example.ui.theme.LightCardBg
import com.example.ui.theme.PrimaryBlue
import com.example.ui.theme.PrimaryBlueBorder
import com.example.ui.theme.PrimaryBlueSoft
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.viewmodel.IspRadarUiState

/**
 * Section 9: Live Ping Monitoring Card
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LivePingMonitoringCard(
    uiState: IspRadarUiState,
    onStartLivePing: () -> Unit,
    onStopLivePing: () -> Unit,
    onSelectInterval: (LivePingInterval) -> Unit,
    onToggleEdit: () -> Unit,
    onAddCustomTarget: (String, String) -> String?,
    onRemoveTarget: (String) -> Unit,
    onRestoreDefaults: () -> Unit,
) {
    // Ensure background polling stops cleanly when leaving Home Dashboard
    DisposableEffect(Unit) {
        onDispose {
            onStopLivePing()
        }
    }

    var showAddTargetDialog by remember { mutableStateOf(false) }

    LightCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("live_ping_card"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.NetworkPing,
                    contentDescription = null,
                    tint = PrimaryBlue,
                    modifier = Modifier.size(20.dp),
                )
                Column {
                    Text(
                        text = "Live Ping",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                    )
                    Text(
                        text = "Real-time ICMP & TCP reachability monitor",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                StatusPill(
                    text = if (uiState.isLivePingRunning) "LIVE" else "PAUSED",
                    tone = if (uiState.isLivePingRunning) PillTone.SUCCESS else PillTone.NEUTRAL,
                    showDot = uiState.isLivePingRunning,
                )
                TextButton(
                    onClick = onToggleEdit,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("live_ping_edit_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Edit,
                        contentDescription = null,
                        tint = PrimaryBlue,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (uiState.livePingEditing) "Done" else "Edit",
                        color = PrimaryBlue,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Start/Stop and Interval controls
        Button(
            onClick = if (uiState.isLivePingRunning) onStopLivePing else onStartLivePing,
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
                .testTag("live_ping_toggle_button"),
            shape = MaterialTheme.shapes.medium,
            colors = ButtonDefaults.buttonColors(
                containerColor = if (uiState.isLivePingRunning) StatusError else PrimaryBlue,
                contentColor = LightCardBg,
            ),
        ) {
            Icon(
                imageVector = if (uiState.isLivePingRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (uiState.isLivePingRunning) "Stop Live Ping" else "Start Live Ping",
                style = MaterialTheme.typography.labelLarge,
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = "Monitoring Interval",
            style = MaterialTheme.typography.labelMedium,
            color = TextSecondary,
        )
        Spacer(modifier = Modifier.height(4.dp))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            LivePingInterval.entries.forEach { interval ->
                val selected = uiState.livePingInterval == interval
                FilterChip(
                    selected = selected,
                    onClick = { onSelectInterval(interval) },
                    label = {
                        Text(
                            text = interval.label,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = PrimaryBlueSoft,
                        selectedLabelColor = PrimaryBlue,
                        containerColor = LightBgSecondary,
                        labelColor = TextSecondary,
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = selected,
                        borderColor = BorderSubtle,
                        selectedBorderColor = PrimaryBlueBorder,
                    ),
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        uiState.livePingTargets.forEachIndexed { index, target ->
            LivePingTargetRow(
                target = target,
                isEditing = uiState.livePingEditing,
                onRemove = { onRemoveTarget(target.id) },
            )
            if (index < uiState.livePingTargets.lastIndex) {
                HorizontalDivider(color = DividerSubtle)
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = { showAddTargetDialog = true },
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .testTag("add_ping_target_button"),
                border = BorderStroke(1.dp, PrimaryBlueBorder),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Add,
                    contentDescription = null,
                    tint = PrimaryBlue,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.action_add_ping_target),
                    color = PrimaryBlue,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (uiState.livePingEditing) {
                OutlinedButton(
                    onClick = onRestoreDefaults,
                    modifier = Modifier.minimumInteractiveComponentSize(),
                    border = BorderStroke(1.dp, BorderSubtle),
                ) {
                    Text("Reset List", color = TextSecondary)
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Status thresholds: Green ≤ 60 ms, Yellow 61–150 ms, Red > 150 ms or timeout. Uses ICMP when permitted, or TCP :443/:80 fallback.",
            style = MaterialTheme.typography.labelSmall,
            color = TextTertiary,
        )
    }

    if (showAddTargetDialog) {
        AddLivePingTargetDialog(
            onDismiss = { showAddTargetDialog = false },
            onAdd = { name, host ->
                val err = onAddCustomTarget(name, host)
                if (err == null) {
                    showAddTargetDialog = false
                }
                err
            },
        )
    }
}

@Composable
private fun LivePingTargetRow(
    target: LivePingTarget,
    isEditing: Boolean,
    onRemove: () -> Unit,
) {
    val dotColor = when (target.status) {
        LivePingStatus.GOOD -> StatusSuccess
        LivePingStatus.ELEVATED -> StatusWarning
        LivePingStatus.HIGH_OR_LOSS -> StatusError
        LivePingStatus.UNTESTED, LivePingStatus.UNAVAILABLE -> TextTertiary
    }

    val rttColor = when (target.status) {
        LivePingStatus.GOOD -> StatusSuccess
        LivePingStatus.ELEVATED -> StatusWarning
        LivePingStatus.HIGH_OR_LOSS -> StatusError
        LivePingStatus.UNTESTED, LivePingStatus.UNAVAILABLE -> TextSecondary
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = target.name,
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = target.hostOrIp ?: "Unavailable",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        val numericSamples = target.historyMs.filterNotNull()
        if (numericSamples.size >= 2) {
            PingSparkline(
                samples = target.historyMs,
                lineColor = rttColor,
                modifier = Modifier
                    .width(52.dp)
                    .height(22.dp),
            )
        }

        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = target.statusDetail,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = rttColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (isEditing) {
            IconButton(
                onClick = onRemove,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(36.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "Remove ${target.name}",
                    tint = StatusError,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun PingSparkline(
    samples: List<Double?>,
    lineColor: Color,
    modifier: Modifier = Modifier,
) {
    val valid = samples.filterNotNull()
    if (valid.size < 2) return
    val minVal = valid.minOrNull() ?: 0.0
    val maxVal = valid.maxOrNull() ?: 1.0
    val range = (maxVal - minVal).coerceAtLeast(1.0)

    Canvas(modifier = modifier) {
        val stepX = size.width / (samples.size - 1).coerceAtLeast(1)
        val path = Path()
        var hasMoved = false

        samples.forEachIndexed { idx, value ->
            if (value == null) {
                hasMoved = false
            } else {
                val x = idx * stepX
                val normalized = ((value - minVal) / range).toFloat().coerceIn(0f, 1f)
                val y = size.height - (normalized * (size.height - 4.dp.toPx()) + 2.dp.toPx())
                if (!hasMoved) {
                    path.moveTo(x, y)
                    hasMoved = true
                } else {
                    path.lineTo(x, y)
                }
            }
        }

        drawPath(
            path = path,
            color = lineColor,
            style = Stroke(
                width = 1.8.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            ),
        )
    }
}

@Composable
private fun AddLivePingTargetDialog(
    onDismiss: () -> Unit,
    onAdd: (String, String) -> String?,
) {
    var name by remember { mutableStateOf("") }
    var host by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LightCardBg,
        title = {
            Text(
                text = "Add Ping Target",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Display Name (optional)") },
                    placeholder = { Text("e.g., Office DNS") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = host,
                    onValueChange = {
                        host = it
                        errorMsg = null
                    },
                    label = { Text("IP Address or Hostname") },
                    placeholder = { Text("e.g., 9.9.9.9 or github.com") },
                    singleLine = true,
                    isError = errorMsg != null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_ping_host_input"),
                )
                if (errorMsg != null) {
                    Text(
                        text = errorMsg!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = StatusError,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val result = onAdd(name, host)
                    if (result != null) errorMsg = result
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = PrimaryBlue,
                    contentColor = LightCardBg,
                ),
            ) {
                Text("Add Target")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = TextSecondary)
            }
        },
    )
}

/**
 * Section 10: This Phone Hardware Monitoring Card (3 circular gauges: Memory, Storage, CPU)
 */
@Composable
fun ThisPhoneHardwareCard(
    uiState: IspRadarUiState,
    onOpenDeviceInfo: () -> Unit,
) {
    val context = LocalContext.current
    val dev = uiState.deviceInfo

    val memPercent = if (dev.totalRamBytes != null && dev.totalRamBytes > 0L && dev.availableRamBytes != null) {
        (((dev.totalRamBytes - dev.availableRamBytes) * 100.0) / dev.totalRamBytes).toInt().coerceIn(0, 100)
    } else null
    val memSub = if (dev.totalRamBytes != null && dev.availableRamBytes != null) {
        val usedBytes = (dev.totalRamBytes - dev.availableRamBytes).coerceAtLeast(0L)
        "${Formatter.formatShortFileSize(context, usedBytes)} / ${Formatter.formatShortFileSize(context, dev.totalRamBytes)}"
    } else {
        "Unavailable"
    }

    val storagePercent = if (dev.totalStorageBytes != null && dev.totalStorageBytes > 0L && dev.availableStorageBytes != null) {
        (((dev.totalStorageBytes - dev.availableStorageBytes) * 100.0) / dev.totalStorageBytes).toInt().coerceIn(0, 100)
    } else null
    val storageSub = if (dev.totalStorageBytes != null && dev.availableStorageBytes != null) {
        val usedBytes = (dev.totalStorageBytes - dev.availableStorageBytes).coerceAtLeast(0L)
        "${Formatter.formatShortFileSize(context, usedBytes)} / ${Formatter.formatShortFileSize(context, dev.totalStorageBytes)}"
    } else {
        "Unavailable"
    }

    val cpuPercent = dev.cpuUsagePercent
    val cpuSub = if (cpuPercent != null) dev.cpuStatusNote else "OS restricted"

    LightCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("this_phone_hardware_card"),
        onClick = onOpenDeviceInfo,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Smartphone,
                    contentDescription = null,
                    tint = PrimaryBlue,
                    modifier = Modifier.size(20.dp),
                )
                Column {
                    Text(
                        text = "This Phone",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                    )
                    Text(
                        text = dev.deviceModel.ifBlank { "Android Hardware Monitor" },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                }
            }
            StatusPill(
                text = "HARDWARE",
                tone = PillTone.INFO,
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            HardwareCircularGauge(
                label = "Memory",
                percent = memPercent,
                subtitle = memSub,
                modifier = Modifier.weight(1f),
            )
            HardwareCircularGauge(
                label = "Storage",
                percent = storagePercent,
                subtitle = storageSub,
                modifier = Modifier.weight(1f),
            )
            HardwareCircularGauge(
                label = "CPU",
                percent = cpuPercent,
                subtitle = cpuSub,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun HardwareCircularGauge(
    label: String,
    percent: Int?,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    val ringColor = when {
        percent == null -> TextTertiary.copy(alpha = 0.4f)
        percent < 70 -> StatusSuccess
        percent < 90 -> StatusWarning
        else -> StatusError
    }

    Column(
        modifier = modifier.padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier.size(74.dp),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.size(74.dp)) {
                val stroke = 7.dp.toPx()
                val arcSize = Size(size.width - stroke, size.height - stroke)
                val topLeft = Offset(stroke / 2f, stroke / 2f)
                drawArc(
                    color = BorderSubtle,
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
                if (percent != null && percent > 0) {
                    drawArc(
                        color = ringColor,
                        startAngle = -90f,
                        sweepAngle = 360f * (percent / 100f),
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = stroke, cap = StrokeCap.Round),
                    )
                }
            }
            Text(
                text = percent?.let { "$it%" } ?: "N/A",
                style = if (percent != null) {
                    MaterialTheme.typography.titleSmall.copy(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    )
                } else {
                    MaterialTheme.typography.labelMedium
                },
                color = if (percent != null) TextPrimary else TextSecondary,
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = TextPrimary,
            maxLines = 1,
        )
        Text(
            text = if (percent == null && label == "CPU") "Unavailable" else subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
