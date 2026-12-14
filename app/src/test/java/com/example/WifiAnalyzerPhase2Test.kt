package com.example

import android.Manifest
import android.app.Application
import android.content.Context
import android.location.LocationManager
import android.os.Build
import android.provider.Settings
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.data.network.ActiveDiagnosticsService
import com.example.data.network.NetworkSystemService
import com.example.data.network.WifiScanRepository
import com.example.data.network.WifiSignalMonitor
import com.example.domain.analyzer.WifiChannelAnalyzer
import com.example.domain.model.DeviceInfoSnapshot
import com.example.domain.model.DnsVerificationStatus
import com.example.domain.model.GatewayLatencyResult
import com.example.domain.model.InternetStatus
import com.example.domain.model.LiveConnectivitySnapshot
import com.example.domain.model.NearbyWifiAp
import com.example.domain.model.NetworkHealthSummary
import com.example.domain.model.NetworkTransport
import com.example.domain.model.WifiBand
import com.example.domain.model.WifiConnectionSnapshot
import com.example.domain.model.WifiScanState
import com.example.domain.model.WifiSignalQuality
import com.example.permissions.AndroidPermissionManager
import com.example.permissions.PermissionFeature
import com.example.ui.screens.HomeDashboardScreen
import com.example.ui.screens.WifiAnalyzerScreen
import com.example.ui.theme.IspRadarTheme
import com.example.ui.viewmodel.IspRadarUiState
import com.example.ui.viewmodel.WifiAnalyzerViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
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
class WifiAnalyzerPhase2Test {

    @get:Rule
    val composeRule = createComposeRule()

    private class FakeNetworkSystemService(
        initialConn: LiveConnectivitySnapshot = LiveConnectivitySnapshot(),
        initialWifi: WifiConnectionSnapshot = WifiConnectionSnapshot(),
        var scanResultToReturn: WifiScanState = WifiScanState.Idle,
        var sixGhzSupported: Boolean = false,
    ) : NetworkSystemService {
        private val _liveConnectivity = MutableStateFlow(initialConn)
        override val liveConnectivity: StateFlow<LiveConnectivitySnapshot> = _liveConnectivity.asStateFlow()

        private val _wifiConnection = MutableStateFlow(initialWifi)
        override val wifiConnection: StateFlow<WifiConnectionSnapshot> = _wifiConnection.asStateFlow()

        override fun startMonitoring() {}
        override fun stopMonitoring() {}
        override fun refreshAllLocalState() {}
        override fun setDnsVerificationStatus(status: DnsVerificationStatus) {
            _liveConnectivity.value = _liveConnectivity.value.copy(dnsVerificationStatus = status)
        }
        override fun scanNearbyWifi(): WifiScanState = scanResultToReturn
        override fun is6GHzSupported(): Boolean = sixGhzSupported
        override fun readDeviceInfo(): DeviceInfoSnapshot = DeviceInfoSnapshot(deviceModel = "Pixel Test")
        override fun computeNetworkHealth(
            connectivity: LiveConnectivitySnapshot,
            wifi: WifiConnectionSnapshot,
            gatewayLatency: GatewayLatencyResult,
        ): NetworkHealthSummary = NetworkHealthSummary()

        fun emitWifi(wifi: WifiConnectionSnapshot) {
            _wifiConnection.value = wifi
        }
    }

    @Test
    fun channelAnalyzer_handlesStrongWeakHiddenAndOverlapOn24Ghz() {
        assertEquals(WifiSignalQuality.EXCELLENT, WifiChannelAnalyzer.classifySignalQuality(-48))
        assertEquals(WifiSignalQuality.GOOD, WifiChannelAnalyzer.classifySignalQuality(-60))
        assertEquals(WifiSignalQuality.FAIR, WifiChannelAnalyzer.classifySignalQuality(-72))
        assertEquals(WifiSignalQuality.WEAK, WifiChannelAnalyzer.classifySignalQuality(-85))
        assertEquals(WifiSignalQuality.UNAVAILABLE, WifiChannelAnalyzer.classifySignalQuality(null))

        val aps = listOf(
            NearbyWifiAp(
                ssid = "StrongRouter",
                bssid = "AA:BB:CC:DD:EE:01",
                rssiDbm = -45,
                frequencyMhz = 2412,
                channel = 1,
                capabilities = "[WPA2-PSK-CCMP]",
                isHidden = false,
                band = WifiBand.BAND_2_4_GHZ,
                channelWidthMhz = 20,
                securityLabel = "WPA2",
            ),
            NearbyWifiAp(
                ssid = "Hidden Network",
                bssid = "AA:BB:CC:DD:EE:02",
                rssiDbm = -82,
                frequencyMhz = 2422,
                channel = 3,
                capabilities = "[WPA3-SAE]",
                isHidden = true,
                band = WifiBand.BAND_2_4_GHZ,
                channelWidthMhz = 20,
                securityLabel = "WPA3",
            ),
            NearbyWifiAp(
                ssid = "NeighborCh6",
                bssid = "AA:BB:CC:DD:EE:03",
                rssiDbm = -60,
                frequencyMhz = 2437,
                channel = 6,
                capabilities = "[WPA2-PSK-CCMP]",
                isHidden = false,
                band = WifiBand.BAND_2_4_GHZ,
                channelWidthMhz = 20,
                securityLabel = "WPA2",
            ),
        )

        val analysis = WifiChannelAnalyzer.analyzeBand(
            band = WifiBand.BAND_2_4_GHZ,
            allAccessPoints = aps,
            is6GHzSupported = false,
        )

        assertTrue(analysis.isSupported)
        assertEquals((1..14).toList(), analysis.channelsToPlot)
        assertEquals(3, analysis.accessPoints.size)
        assertEquals(-45, analysis.accessPoints.first().rssiDbm)
        assertTrue(analysis.accessPoints.any { it.isHidden && it.ssid == "Hidden Network" })
        assertTrue(analysis.estimatedOverlapCount >= 2)
        // Channel 11 has zero overlap while Channels 1 & 6 are occupied
        assertEquals(11, analysis.suggestedChannel)
    }

    @Test
    fun channelAnalyzer_handlesEmptyAndUnsupported6GhzHonestly() {
        val empty5Ghz = WifiChannelAnalyzer.analyzeBand(
            band = WifiBand.BAND_5_GHZ,
            allAccessPoints = emptyList(),
            is6GHzSupported = false,
        )
        assertTrue(empty5Ghz.isSupported)
        assertTrue(empty5Ghz.channelsToPlot.isEmpty())
        assertNull(empty5Ghz.suggestedChannel)

        val unsupported6Ghz = WifiChannelAnalyzer.analyzeBand(
            band = WifiBand.BAND_6_GHZ,
            allAccessPoints = emptyList(),
            is6GHzSupported = false,
        )
        assertFalse(unsupported6Ghz.isSupported)
        assertTrue(unsupported6Ghz.channelsToPlot.isEmpty())
        assertNull(unsupported6Ghz.suggestedChannel)
    }

    @Test
    fun permissionsAndLocationStates_followAndroidRequirements() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val shadowApp = shadowOf(app)
        val permManager = AndroidPermissionManager(app)

        // 1. Permission denied (first ask allowed)
        shadowApp.denyPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        val deniedStatus = permManager.evaluateFeature(
            feature = PermissionFeature.WIFI_SCAN_AND_SSID,
            activity = null,
            alreadyAskedBefore = false,
        )
        assertFalse(deniedStatus.isGranted)
        assertTrue(deniedStatus.canRequestAgain)

        // 2. Permission permanently denied (asked before, rationale false -> must send to Settings)
        val permDeniedStatus = permManager.evaluateFeature(
            feature = PermissionFeature.WIFI_SCAN_AND_SSID,
            activity = null,
            alreadyAskedBefore = true,
        )
        assertFalse(permDeniedStatus.isGranted)
        assertFalse(permDeniedStatus.canRequestAgain)

        // 3. Permission granted
        shadowApp.grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            shadowApp.grantPermissions(Manifest.permission.NEARBY_WIFI_DEVICES)
        }
        assertTrue(permManager.isFeatureGranted(PermissionFeature.WIFI_SCAN_AND_SSID))
    }

    @Suppress("DEPRECATION")
    @Test
    fun wifiScanRepository_handlesLocationDisabledThrottlingAndEmptyResults() = runTest {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val shadowApp = shadowOf(app)
        shadowApp.grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            shadowApp.grantPermissions(Manifest.permission.NEARBY_WIFI_DEVICES)
        }

        val lm = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val shadowLm = shadowOf(lm)
        val permManager = AndroidPermissionManager(app)
        val fakeService = FakeNetworkSystemService()
        val repo = WifiScanRepository(fakeService, permManager)

        // Location disabled
        shadowLm.setLocationEnabled(false)
        Settings.Secure.putInt(app.contentResolver, Settings.Secure.LOCATION_MODE, Settings.Secure.LOCATION_MODE_OFF)
        assertEquals(WifiScanState.LocationDisabled, repo.scanNearbyWifi())

        // Location enabled + throttled scan
        shadowLm.setLocationEnabled(true)
        fakeService.scanResultToReturn = WifiScanState.Success(
            accessPoints = emptyList(),
            scannedAtEpochMs = 1234L,
            osThrottledNotice = "Scan throttled",
            isThrottled = true,
            is6GHzSupported = false,
        )
        val throttledState = repo.scanNearbyWifi()
        assertTrue(throttledState is WifiScanState.Success)
        assertTrue((throttledState as WifiScanState.Success).isThrottled)
        assertTrue(throttledState.accessPoints.isEmpty())
    }

    @Test
    fun signalMonitor_recordsRealRssiAndStopsOnExit() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val permManager = AndroidPermissionManager(app)
        val fakeService = FakeNetworkSystemService(
            initialWifi = WifiConnectionSnapshot(isWifiActive = true, rssiDbm = -52)
        )
        val repo = WifiScanRepository(fakeService, permManager)
        val monitor = WifiSignalMonitor(repo)

        monitor.start(this, intervalMs = 500L)
        kotlinx.coroutines.delay(120L)
        assertTrue(monitor.state.value.isMonitoring)
        assertEquals(-52, monitor.state.value.currentRssiDbm)
        assertEquals(WifiSignalQuality.EXCELLENT, monitor.state.value.quality)
        assertTrue(monitor.state.value.history.isNotEmpty())

        // Simulate disconnect during monitoring
        fakeService.emitWifi(WifiConnectionSnapshot(isWifiActive = false, rssiDbm = null))
        kotlinx.coroutines.delay(550L)
        assertNull(monitor.state.value.currentRssiDbm)
        assertEquals(WifiSignalQuality.UNAVAILABLE, monitor.state.value.quality)

        // Screen exit stops monitor
        monitor.stop()
        assertFalse(monitor.state.value.isMonitoring)
    }

    @Test
    fun wifiAnalyzerUi_rendersConnectedAndDisconnectedAndDetails() {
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

        composeRule.onNodeWithText("Wi-Fi Analyzer").assertIsDisplayed()
        composeRule.onNodeWithTag("wifi_analyzer_list")
            .performScrollToNode(hasTestTag("wifi_current_connection_card"))
        composeRule.onNodeWithTag("wifi_current_connection_card").assertIsDisplayed()

        composeRule.onNodeWithTag("wifi_analyzer_list")
            .performScrollToNode(hasTestTag("wifi_analyzer_scan_button"))
        composeRule.onNodeWithTag("wifi_analyzer_scan_button").assertIsDisplayed()

        composeRule.onNodeWithTag("wifi_analyzer_list")
            .performScrollToNode(hasTestTag("wifi_channel_analysis_card"))
        composeRule.onNodeWithTag("wifi_channel_analysis_card").assertIsDisplayed()

        composeRule.onNodeWithTag("wifi_analyzer_list")
            .performScrollToNode(hasTestTag("wifi_congestion_card"))
        composeRule.onNodeWithTag("wifi_congestion_card").assertIsDisplayed()

        composeRule.onNodeWithTag("wifi_analyzer_list")
            .performScrollToNode(hasTestTag("wifi_signal_monitor_card"))
        composeRule.onNodeWithTag("wifi_signal_monitor_card").assertIsDisplayed()

        composeRule.onNodeWithTag("wifi_analyzer_list")
            .performScrollToNode(hasTestTag("wifi_details_expand_button"))
        composeRule.onNodeWithTag("wifi_details_expand_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Gateway IP").assertIsDisplayed()
    }

    @Test
    fun existingFeaturesRegression_homeDashboardSpeedTestIspAndDiagnostics() = runTest {
        // 1. Speed test server default & offline ISP regression
        val diagnostics = ActiveDiagnosticsService()
        assertEquals("Auto — Nearest Available Server", diagnostics.availableSpeedServers.first().label)
        val offlineIsp = diagnostics.lookupIspInfo(NetworkTransport.NONE)
        assertNotNull(offlineIsp.errorMessage)
        assertNull(offlineIsp.publicIp)

        // 2. Home Dashboard renders cleanly without regression
        val state = IspRadarUiState(
            connectivity = LiveConnectivitySnapshot(
                internetStatus = InternetStatus.OFFLINE,
                transport = NetworkTransport.NONE,
            ),
            speedTestState = com.example.domain.model.SpeedTestState(
                selectedServer = diagnostics.availableSpeedServers.first(),
            ),
            speedServers = diagnostics.availableSpeedServers,
        )
        composeRule.setContent {
            IspRadarTheme {
                HomeDashboardScreen(
                    uiState = state,
                    onRunNetworkScan = {},
                    onStartSpeedTest = {},
                    onStopSpeedTest = {},
                    onSelectSpeedServer = {},
                    onStartLivePing = {},
                    onStopLivePing = {},
                    onSelectLivePingInterval = {},
                    onToggleLivePingEdit = {},
                    onAddCustomPingTarget = { _, _ -> null },
                    onRemovePingTarget = {},
                    onRestoreDefaultPingTargets = {},
                    onSubmitLocalIspReport = { _, _, _ -> },
                    onNavigate = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("run_network_scan_button").assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard_header_card").assertIsDisplayed()
    }
}
