package com.example.ui.screens

import android.app.Activity
import android.os.Build
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.permissions.PermissionFeature
import com.example.ui.components.IspRadarLightLogo
import com.example.ui.components.LightCard
import com.example.ui.components.LightSubScreenTopBar
import com.example.ui.components.LimitationNoticeCard
import com.example.ui.components.MetricKeyValueRow
import com.example.ui.components.PillTone
import com.example.ui.components.StatusPill
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.DividerSubtle
import com.example.ui.theme.LightBgMain
import com.example.ui.theme.LightBgSecondary
import com.example.ui.theme.LightCardBg
import com.example.ui.theme.PrimaryBlue
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.viewmodel.IspRadarUiState
import com.example.ui.viewmodel.IspRadarViewModel

@Composable
fun DeviceInfoScreen(
    uiState: IspRadarUiState,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val dev = uiState.deviceInfo
    val conn = uiState.connectivity

    val totalRam = dev.totalRamBytes?.let { Formatter.formatShortFileSize(context, it) } ?: "Unavailable"
    val availRam = dev.availableRamBytes?.let { Formatter.formatShortFileSize(context, it) } ?: "Unavailable"
    val totalStorage = dev.totalStorageBytes?.let { Formatter.formatShortFileSize(context, it) } ?: "Unavailable"
    val availStorage = dev.availableStorageBytes?.let { Formatter.formatShortFileSize(context, it) } ?: "Unavailable"

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(LightBgMain),
    ) {
        LightSubScreenTopBar(
            title = "This Phone",
            subtitle = "Accessible Android device & interface telemetry",
            badgeText = "DEVICE",
            onBack = onBack,
        )
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 620.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    LightCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Outlined.Smartphone, contentDescription = null, tint = PrimaryBlue)
                            Text(
                                text = "Device Specifications",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        MetricKeyValueRow("Device Model", dev.deviceModel.ifBlank { "Unavailable" })
                        HorizontalDivider(color = DividerSubtle)
                        MetricKeyValueRow("Android Version", dev.androidVersion.ifBlank { "Unavailable" })
                        HorizontalDivider(color = DividerSubtle)
                        MetricKeyValueRow("Available RAM", "$availRam / $totalRam")
                        HorizontalDivider(color = DividerSubtle)
                        MetricKeyValueRow("Available Storage", "$availStorage / $totalStorage")
                        HorizontalDivider(color = DividerSubtle)
                        MetricKeyValueRow(
                            "CPU Usage",
                            dev.cpuUsagePercent?.let { "$it% (${dev.cpuStatusNote})" } ?: dev.cpuStatusNote,
                        )
                        HorizontalDivider(color = DividerSubtle)
                        MetricKeyValueRow("Active Network Interface", conn.interfaceName ?: "Unavailable")
                        HorizontalDivider(color = DividerSubtle)
                        MetricKeyValueRow("Local IP Address", conn.localIp ?: "Unavailable")
                    }
                }
                item {
                    LimitationNoticeCard(
                        text = "Only OS-permitted hardware and interface properties are displayed. Proprietary CPU clock/chipset identifiers and IMEI are never accessed or fabricated.",
                    )
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(
    uiState: IspRadarUiState,
    viewModel: IspRadarViewModel,
    onOpenAbout: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val wifiPerm = viewModel.evaluatePermission(PermissionFeature.WIFI_SCAN_AND_SSID, activity)
    val notifPerm = viewModel.evaluatePermission(PermissionFeature.NETWORK_ALERTS, activity)

    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        viewModel.onPermissionOutcome(PermissionFeature.NETWORK_ALERTS)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(LightBgMain),
    ) {
        LightSubScreenTopBar(
            title = "Settings",
            subtitle = "Permissions, scan & alert preferences",
            badgeText = "LIGHT THEME",
            onBack = onBack,
        )
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 620.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    LightCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "App Information",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        MetricKeyValueRow("Application", stringResource(R.string.app_name))
                        HorizontalDivider(color = DividerSubtle)
                        MetricKeyValueRow("Release Track", "Phase 1 Foundation")
                        HorizontalDivider(color = DividerSubtle)
                        MetricKeyValueRow("Theme", "Light (Approved Palette)")
                    }
                }

                item {
                    LightCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "Network & Notification Preferences",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        SettingsToggleRow(
                            title = "Auto-Scan on Launch",
                            subtitle = "Automatically refresh connectivity and ISP when online",
                            checked = uiState.preferences.autoScanOnOpen,
                            onCheckedChange = viewModel::setAutoScanOnOpen,
                            testTag = "settings_auto_scan_switch",
                        )
                        HorizontalDivider(color = DividerSubtle)
                        SettingsToggleRow(
                            title = "Network Alerts",
                            subtitle = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                "Requests notification permission only when enabled"
                            } else {
                                "Enable connectivity change alerts"
                            },
                            checked = uiState.preferences.enableNetworkAlerts,
                            onCheckedChange = { wantEnable ->
                                if (wantEnable && !notifPerm.isGranted && notifPerm.requiredPermissions.isNotEmpty()) {
                                    if (notifPerm.canRequestAgain) {
                                        notifLauncher.launch(notifPerm.requiredPermissions.toTypedArray())
                                    } else {
                                        viewModel.openAppSettings(context)
                                    }
                                } else {
                                    viewModel.setEnableNetworkAlerts(wantEnable)
                                }
                            },
                            testTag = "settings_alerts_switch",
                        )
                    }
                }

                item {
                    LightCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "Android Permission Status",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        MetricKeyValueRow("Internet & Network State", "Granted (Install-time)")
                        HorizontalDivider(color = DividerSubtle)
                        MetricKeyValueRow(
                            label = "Wi-Fi & Location Scan",
                            value = if (wifiPerm.isGranted) "Granted" else "Not Granted",
                        )
                        HorizontalDivider(color = DividerSubtle)
                        MetricKeyValueRow(
                            label = "Notifications",
                            value = if (notifPerm.isGranted) "Granted" else "Not Granted",
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = { viewModel.openAppSettings(context) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("settings_system_permissions_button"),
                            border = BorderStroke(1.dp, BorderSubtle),
                        ) {
                            Text("Manage Permissions in Android Settings", color = PrimaryBlue)
                        }
                    }
                }

                item {
                    LightCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("settings_about_privacy_card"),
                        onClick = onOpenAbout,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(Icons.Outlined.Info, contentDescription = null, tint = PrimaryBlue)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "About & Privacy",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary,
                                )
                                Text(
                                    text = "Data accuracy, permissions & Internet disclosure",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = TextTertiary,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
        ) {
            Text(text = title, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
            colors = SwitchDefaults.colors(
                checkedThumbColor = LightCardBg,
                checkedTrackColor = PrimaryBlue,
                uncheckedThumbColor = TextSecondary,
                uncheckedTrackColor = LightBgSecondary,
                uncheckedBorderColor = BorderSubtle,
            ),
        )
    }
}

@Composable
fun AboutPrivacyScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(LightBgMain),
    ) {
        LightSubScreenTopBar(
            title = "About & Privacy",
            subtitle = "Transparency & permission disclosure",
            badgeText = "NO PAID APIS",
            badgeTone = PillTone.SUCCESS,
            onBack = onBack,
        )
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 620.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    LightCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            IspRadarLightLogo(size = 48.dp)
                            Column {
                                Text(
                                    text = stringResource(R.string.app_name),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = TextPrimary,
                                )
                                Text(
                                    text = stringResource(R.string.app_tagline),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                StatusPill(text = "PHASE 1 • ANDROID FIRST", tone = PillTone.INFO)
                            }
                        }
                    }
                }

                item {
                    LightCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Outlined.Lock, contentDescription = null, tint = PrimaryBlue)
                            Text(
                                text = "Local Collection & Internet Disclosure",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "• Local Data: Connectivity state, interface IP, gateway IP, DNS servers, Wi-Fi signal/frequency/channel, and device RAM/storage are read locally on your phone and never uploaded for tracking.\n\n" +
                                "• Internet Requests: Network requests are sent only when you run ISP Lookup (ipwho.is / api.ipify.org), Speed Test (public Cloudflare HTTPS test probe), Ping, DNS Lookup, or Traceroute.\n\n" +
                                "• Permissions: Location / Nearby Wi-Fi is requested contextually only for Wi-Fi SSID/BSSID and nearby AP scans. Notifications are requested only if you enable alerts in Settings. Contacts, SMS, Call Logs, and IMEI are never requested.\n\n" +
                                "• Accuracy Guarantee: Unavailable metrics show \"Unavailable\" or \"Permission required\"—no network values are ever fabricated.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                    }
                }
            }
        }
    }
}
