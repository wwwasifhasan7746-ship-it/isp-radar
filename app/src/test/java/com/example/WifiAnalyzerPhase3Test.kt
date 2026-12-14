package com.example

import android.Manifest
import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.TrafficStats
import android.os.Build
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.data.network.LatencyTargetStatus
import com.example.data.network.NetworkSystemService
import com.example.data.network.TrafficCounterReading
import com.example.data.network.TrafficStatsProvider
import com.example.data.network.WifiCallingSupport
import com.example.data.network.WifiLatencyMonitor
import com.example.data.network.WifiScanRepository
import com.example.data.network.WifiThroughputMonitor
import com.example.domain.model.DeviceInfoSnapshot
import com.example.domain.model.DnsVerificationStatus
import com.example.domain.model.GatewayLatencyResult
import com.example.domain.model.InternetStatus
import com.example.domain.model.LiveConnectivitySnapshot
import com.example.domain.model.NetworkHealthSummary
import com.example.domain.model.NetworkTransport
import com.example.domain.model.PingSample
import com.example.domain.model.WifiConnectionSnapshot
import com.example.domain.model.WifiScanState
import com.example.permissions.AndroidPermissionManager
import com.example.permissions.PermissionFeature
import com.example.ui.screens.WifiAnalyzerScreen
import com.example.ui.theme.IspRadarTheme
import com.example.ui.viewmodel.WifiAnalyzerViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WifiAnalyzerPhase3Test {

    @get:Rule
    val composeRule = createComposeRule()

    private class FakeNetworkSystemService(
        initialConn: LiveConnectivitySnapshot = LiveConnectivitySnapshot(),
        initialWifi: WifiConnectionSnapshot = WifiConnectionSnapshot(),
    ) : NetworkSystemService {
        private val _liveConnectivity = MutableStateFlow(initialConn)
        override val liveConnectivity: StateFlow<LiveConnectivitySnapshot> = _liveConnectivity.asStateFlow()

        private val _wifiConnection = MutableStateFlow(initialWifi)
        override val wifiConnection: StateFlow<WifiConnectionSnapshot> = _wifiConnection.asStateFlow()

        override fun startMonitoring() {}
        override fun stopMonitoring() {}
        override fun refreshAllLocalState() {}
        override fun setDnsVerificationStatus(status: DnsVerificationStatus) {}
        override fun scanNearbyWifi(): WifiScanState = WifiScanState.Idle
        override fun is6GHzSupported(): Boolean = false
        override fun readDeviceInfo(): DeviceInfoSnapshot = DeviceInfoSnapshot()
        override fun computeNetworkHealth(
            connectivity: LiveConnectivitySnapshot,
            wifi: WifiConnectionSnapshot,
            gatewayLatency: GatewayLatencyResult,
        ): NetworkHealthSummary = NetworkHealthSummary()

        fun emitConnectivity(snapshot: LiveConnectivitySnapshot) {
            _liveConnectivity.value = snapshot
        }
    }

    @Test
    fun throughputMonitor_computesRealRatesAndHandlesUnsupported() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val permManager = AndroidPermissionManager(app)
        val fakeService = FakeNetworkSystemService(
            initialConn = LiveConnectivitySnapshot(
                internetStatus = InternetStatus.CONNECTED,
                transport = NetworkTransport.WIFI,
                interfaceName = "wlan0",
            )
        )
        val repo = WifiScanRepository(fakeService, permManager)

        var step = 0
        val readings = listOf(
            TrafficCounterReading(rxBytes = 1_000_000L, txBytes = 500_000L, elapsedRealtimeMs = 1_000L),
            TrafficCounterReading(rxBytes = 2_250_000L, txBytes = 750_000L, elapsedRealtimeMs = 2_000L),
        )
        val monitor = WifiThroughputMonitor(
            wifiScanRepository = repo,
            statsProvider = TrafficStatsProvider {
                readings[step.coerceAtMost(readings.lastIndex)].also { step++ }
            },
        )

        monitor.start(this)
        delay(1_200L)
        val activeState = monitor.state.value
        assertTrue(activeState.isSupported)
        assertEquals("wlan0", activeState.activeInterfaceName)
        assertTrue(activeState.scopeDisclosure.contains("TrafficStats"))
        assertNotNull(activeState.downloadMbps)
        assertNotNull(activeState.uploadMbps)
        // 1,250,000 bytes / 1s = 10.0 Mbps
        assertEquals(10.0, activeState.downloadMbps!!, 0.25)
        // 250,000 bytes / 1s = 2.0 Mbps
        assertEquals(2.0, activeState.uploadMbps!!, 0.1)
        assertTrue(activeState.history.isNotEmpty())

        monitor.stop()
        assertFalse(monitor.state.value.isMonitoring)

        // Unsupported device counters
        val unsupportedMonitor = WifiThroughputMonitor(
            wifiScanRepository = repo,
            statsProvider = TrafficStatsProvider {
                TrafficCounterReading(
                    rxBytes = TrafficStats.UNSUPPORTED.toLong(),
                    txBytes = TrafficStats.UNSUPPORTED.toLong(),
                    elapsedRealtimeMs = 1_000L,
                )
            },
        )
        unsupportedMonitor.start(this)
        delay(100L)
        assertFalse(unsupportedMonitor.state.value.isSupported)
        assertFalse(unsupportedMonitor.state.value.isMonitoring)
        assertNull(unsupportedMonitor.state.value.downloadMbps)
        assertTrue(unsupportedMonitor.state.value.statusNote.contains("Unavailable"))
    }

    @Test
    fun latencyMonitor_probesTargetsHandlesTimeoutsAndUnavailable() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val permManager = AndroidPermissionManager(app)
        val fakeService = FakeNetworkSystemService(
            initialConn = LiveConnectivitySnapshot(
                internetStatus = InternetStatus.CONNECTED,
                transport = NetworkTransport.WIFI,
                gatewayIp = "192.168.1.1",
                dnsServers = listOf("8.8.8.8"),
            )
        )
        val repo = WifiScanRepository(fakeService, permManager)

        val monitor = WifiLatencyMonitor(repo) { host ->
            when (host) {
                "192.168.1.1" -> PingSample(1, 4.2, "ICMP", true, "ICMP reply")
                "8.8.8.8" -> PingSample(1, 22.5, "TCP :443", true, "TCP connect")
                "1.1.1.1" -> PingSample(1, 18.0, "ICMP", true, "ICMP reply")
                else -> PingSample(1, null, "ICMP/TCP", false, "Timeout")
            }
        }

        monitor.start(this, intervalMs = 500L)
        delay(180L)

        val state = monitor.state.value
        assertTrue(state.isMonitoring)
        assertEquals(4, state.targets.size)

        val gw = state.targets.first { it.id == WifiLatencyMonitor.ID_GATEWAY }
        assertEquals(4.2, gw.latestRttMs!!, 0.01)
        assertEquals("ICMP", gw.methodLabel)
        assertEquals(LatencyTargetStatus.GOOD, gw.status)

        val dns = state.targets.first { it.id == WifiLatencyMonitor.ID_DNS }
        assertEquals("TCP :443", dns.methodLabel)
        assertEquals(LatencyTargetStatus.GOOD, dns.status)

        val google = state.targets.first { it.id == WifiLatencyMonitor.ID_GOOGLE }
        assertNull(google.latestRttMs)
        assertEquals(LatencyTargetStatus.TIMEOUT, google.status)

        // Simulate disconnect / missing gateway & DNS
        fakeService.emitConnectivity(
            LiveConnectivitySnapshot(
                internetStatus = InternetStatus.OFFLINE,
                transport = NetworkTransport.NONE,
                gatewayIp = null,
                dnsServers = emptyList(),
            )
        )
        delay(550L)

        val offlineState = monitor.state.value
        val offlineGw = offlineState.targets.first { it.id == WifiLatencyMonitor.ID_GATEWAY }
        val offlineCf = offlineState.targets.first { it.id == WifiLatencyMonitor.ID_CLOUDFLARE }
        assertEquals(LatencyTargetStatus.UNAVAILABLE, offlineGw.status)
        assertEquals(LatencyTargetStatus.UNAVAILABLE, offlineCf.status)

        monitor.stop()
        assertFalse(monitor.state.value.isMonitoring)
    }

    @Test
    fun wifiCallingSupport_detectsSupportedAndNotSupportedHonestly() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val shadowPm = shadowOf(app.packageManager)

        // Unsupported when no telephony / no settings activity
        shadowPm.setSystemFeature(PackageManager.FEATURE_TELEPHONY, false)
        val unsupported = WifiCallingSupport.checkSupport(app)
        assertFalse(unsupported.isSupported)
        assertEquals("Not Supported", unsupported.statusLabel)

        // Supported when telephony + public WIFI_CALLING_SETTINGS activity resolves
        shadowPm.setSystemFeature(PackageManager.FEATURE_TELEPHONY, true)
        val component = ComponentName("com.android.settings", "com.android.settings.WifiCallingSettings")
        shadowPm.addActivityIfNotPresent(component)
        shadowPm.addIntentFilterForActivity(
            component,
            IntentFilter("android.settings.WIFI_CALLING_SETTINGS").apply {
                addCategory(Intent.CATEGORY_DEFAULT)
            },
        )

        val supported = WifiCallingSupport.checkSupport(app)
        assertTrue(supported.isSupported)
        assertEquals("Supported", supported.statusLabel)
        assertEquals("android.settings.WIFI_CALLING_SETTINGS", supported.settingsIntentAction)
    }

    @Test
    fun permissionRevocationInSettings_resetsPromptStateSoUserCanReRequest() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val shadowApp = shadowOf(app)
        val permManager = AndroidPermissionManager(app)

        // User grants permission -> DataStore asked flag cleared
        shadowApp.grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            shadowApp.grantPermissions(Manifest.permission.NEARBY_WIFI_DEVICES)
        }
        assertTrue(permManager.isFeatureGranted(PermissionFeature.WIFI_SCAN_AND_SSID))

        // Later user revokes in Settings -> askedBefore is false so OS prompt can be requested
        shadowApp.denyPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        val statusAfterRevoke = permManager.evaluateFeature(
            feature = PermissionFeature.WIFI_SCAN_AND_SSID,
            activity = null,
            alreadyAskedBefore = false,
        )
        assertFalse(statusAfterRevoke.isGranted)
        assertTrue(statusAfterRevoke.canRequestAgain)
    }

    @Test
    fun wifiAnalyzerScreen_rendersAllPhase3SectionsInOrder() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = WifiAnalyzerViewModel(app)

        composeRule.setContent {
            IspRadarTheme {
                WifiAnalyzerScreen(
                    viewModel = vm,
                    onOpenNearby = {},
                )
            }
        }
        composeRule.waitForIdle()

        // 1. My Link (with expandable Gateway/DNS/Local IP details inside My Link)
        composeRule.onNodeWithTag("wifi_analyzer_list")
            .performScrollToNode(hasTestTag("wifi_current_connection_card"))
        composeRule.onNodeWithText("My Link").assertIsDisplayed()
        composeRule.onNodeWithTag("wifi_analyzer_list")
            .performScrollToNode(hasTestTag("wifi_signal_monitor_card"))
        composeRule.onNodeWithTag("wifi_analyzer_list")
            .performScrollToNode(hasTestTag("wifi_details_expand_button"))
        composeRule.onNodeWithTag("wifi_details_expand_button").performClick()
        composeRule.waitForIdle()
        assertTrue(vm.uiState.value.detailsExpanded)
        composeRule.onNodeWithText("Gateway IP").assertIsDisplayed()

        // 2. Signal Strength Monitor
        composeRule.onNodeWithTag("wifi_analyzer_list")
            .performScrollToNode(hasTestTag("wifi_signal_monitor_card"))
        composeRule.onNodeWithText("Signal Strength Monitor").assertIsDisplayed()

        // 3. Throughput Monitor
        composeRule.onNodeWithTag("wifi_analyzer_list")
            .performScrollToNode(hasTestTag("wifi_throughput_monitor_card"))
        composeRule.onNodeWithText("Throughput Monitor").assertIsDisplayed()

        // 4. Latency Monitor
        composeRule.onNodeWithTag("wifi_analyzer_list")
            .performScrollToNode(hasTestTag("wifi_latency_monitor_card"))
        composeRule.onNodeWithText("Latency Monitor").assertIsDisplayed()

        // 5. Wi-Fi Channel Analysis & Congestion
        composeRule.onNodeWithTag("wifi_analyzer_list")
            .performScrollToNode(hasTestTag("wifi_channel_analysis_card"))
        composeRule.onNodeWithText("Wi-Fi Channel Analysis").assertIsDisplayed()
        composeRule.onNodeWithTag("wifi_analyzer_list")
            .performScrollToNode(hasTestTag("wifi_congestion_card"))
        composeRule.onNodeWithTag("wifi_congestion_card").assertIsDisplayed()

        // 6. Nearby Wi-Fi Networks
        composeRule.onNodeWithTag("wifi_analyzer_list")
            .performScrollToNode(hasTestTag("wifi_analyzer_scan_button"))
        composeRule.onNodeWithTag("wifi_analyzer_scan_button").assertIsDisplayed()

        // 7. Wi-Fi Calling
        composeRule.onNodeWithTag("wifi_analyzer_list")
            .performScrollToNode(hasTestTag("wifi_calling_card"))
        composeRule.onNodeWithTag("wifi_calling_card").assertIsDisplayed()
        composeRule.onNodeWithTag("wifi_analyzer_list")
            .performScrollToNode(androidx.compose.ui.test.hasText("Wi-Fi Calling"))
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Wi-Fi Calling").assertIsDisplayed()

        // 8. Lifecycle cleanup stops all monitors
        vm.startSignalMonitor()
        vm.startThroughputMonitor()
        vm.startLatencyMonitor()
        composeRule.waitForIdle()
        vm.stopAllMonitors()
        composeRule.waitForIdle()
        assertFalse(vm.uiState.value.signalMonitor.isMonitoring)
        assertFalse(vm.uiState.value.throughputMonitor.isMonitoring)
        assertFalse(vm.uiState.value.latencyMonitor.isMonitoring)
    }
}
