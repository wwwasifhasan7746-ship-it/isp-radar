package com.example

import android.content.Context
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.data.remote.LocalRouterWebSocketBridge
import com.example.domain.model.CredentialRedactor
import com.example.domain.model.PrivateRouterAddressValidator
import com.example.domain.model.RemoteAuditLogEntry
import com.example.domain.model.RemotePanelMode
import com.example.domain.model.RemoteSession
import com.example.domain.model.RemoteSessionStatus
import com.example.domain.model.RouterBrandDetector
import com.example.domain.model.SpeedTestServer
import com.example.domain.model.SpeedTestState
import com.example.ui.navigation.BottomNavTab
import com.example.ui.navigation.IspRadarRoutes
import com.example.ui.screens.HomeDashboardScreen
import com.example.ui.screens.RemoteRouterAuthenticatedContent
import com.example.ui.theme.IspRadarTheme
import com.example.ui.viewmodel.IspRadarUiState
import com.example.ui.viewmodel.RemoteRouterUiState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RemoteRouterAccessTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun credentialRedactorNeverPersistsPlaintextPasswords() {
        val raw = "pppoe_pw=MySecret123&wpa_psk=WifiSecret99&user=isp_cust"
        val scrubbed = CredentialRedactor.redact(raw)
        assertFalse(scrubbed.contains("MySecret123"))
        assertFalse(scrubbed.contains("WifiSecret99"))
        assertTrue(scrubbed.contains("[REDACTED]"))

        val pppoeSummary = CredentialRedactor.formatPppoeAuditSummary("alice_isp")
        assertTrue(pppoeSummary.contains("alice_isp"))
        assertTrue(pppoeSummary.contains("redacted", ignoreCase = true))

        val wifiSummary = CredentialRedactor.formatWifiAuditSummary("HomeFiber5G")
        assertTrue(wifiSummary.contains("HomeFiber5G"))
        assertTrue(wifiSummary.contains("redacted", ignoreCase = true))
    }

    @Test
    fun privateRouterValidatorRejectsEmulatorGatewayAndAllowsRfc1918() {
        assertTrue(PrivateRouterAddressValidator.isPrivateGatewayIp("192.168.0.1"))
        assertTrue(PrivateRouterAddressValidator.isPrivateGatewayIp("192.168.1.254"))
        assertTrue(PrivateRouterAddressValidator.isPrivateGatewayIp("10.0.0.1"))
        assertTrue(PrivateRouterAddressValidator.isPrivateGatewayIp("172.16.0.1"))

        assertTrue(PrivateRouterAddressValidator.isEmulatorGatewayIp("10.0.2.2"))
        assertFalse(PrivateRouterAddressValidator.isPrivateGatewayIp("10.0.2.2"))
        assertFalse(PrivateRouterAddressValidator.isPrivateGatewayIp("127.0.0.1"))
        assertFalse(PrivateRouterAddressValidator.isPrivateGatewayIp("169.254.169.254"))
        assertFalse(PrivateRouterAddressValidator.isPrivateGatewayIp("8.8.8.8"))
        assertFalse(PrivateRouterAddressValidator.isPrivateGatewayIp(""))
        assertFalse(PrivateRouterAddressValidator.isPrivateGatewayIp(null))

        assertEquals(8, PrivateRouterAddressValidator.FALLBACK_GATEWAY_IPS.size)
        assertTrue(PrivateRouterAddressValidator.FALLBACK_GATEWAY_IPS.contains("192.168.31.1"))
        assertTrue(PrivateRouterAddressValidator.FALLBACK_GATEWAY_IPS.contains("192.168.100.1"))
    }

    @Test
    fun routerBrandDetectorIdentifiesVendorsFromHeadersAndOui() {
        assertEquals("TP-Link", RouterBrandDetector.detectBrand(pageTitle = "TP-Link Wireless Router Archer C6"))
        assertEquals("Tenda", RouterBrandDetector.detectBrand(htmlOrPreview = "action=/goform/SetNetControl"))
        assertEquals("Xiaomi", RouterBrandDetector.detectBrand(pageTitle = "MiWiFi Login"))
        assertEquals("Huawei", RouterBrandDetector.detectBrand(pageTitle = "Huawei EchoLife HG8245H"))
        assertEquals("ZTE", RouterBrandDetector.detectBrand(bssid = "54:22:F8:AA:BB:CC"))
        assertEquals("Netis", RouterBrandDetector.detectBrand(bssid = "04:8D:38:11:22:33"))
        assertEquals("D-Link", RouterBrandDetector.detectBrand(pageTitle = "D-Link DIR-825"))
        assertEquals("Cudy", RouterBrandDetector.detectBrand(serverHeader = "Cudy-HTTP"))
        assertEquals("Mercusys", RouterBrandDetector.detectBrand(pageTitle = "Mercusys MW305R"))
        assertEquals("Generic", RouterBrandDetector.detectBrand(pageTitle = "Router Login"))
    }

    @Test
    fun webSocketBridgeValidatesPrivateGatewayAndUniversalPaths() = runBlocking {
        val bridge = LocalRouterWebSocketBridge()
        assertTrue(bridge.startBridge("10.0.2.2").isFailure)
        assertTrue(bridge.startBridge("8.8.8.8").isFailure)
        assertFalse(bridge.isRunning())

        val started = bridge.startBridge("192.168.0.1")
        assertTrue(started.isSuccess)
        assertTrue(bridge.isRunning())
        val endpoint = started.getOrThrow()
        assertTrue(endpoint.startsWith("ws://"))

        assertTrue(bridge.universalActionCandidates("TP-Link", "SET_PPPOE").contains("/userRpm/PPPoECfgRpm.htm"))
        assertTrue(bridge.universalActionCandidates("Tenda", "SET_WIFI").contains("/goform/WifiBasicSet"))
        assertTrue(bridge.universalActionCandidates("Xiaomi", "REBOOT").contains("/cgi-bin/luci/api/xqsystem/reboot"))

        val localResult = bridge.executeViaWebSocket(
            endpoint = endpoint,
            action = "FETCH_PAGE",
            path = "/",
            method = "GET",
        )
        assertFalse(localResult.success)

        bridge.stopBridge()
        assertFalse(bridge.isRunning())
    }

    @Test
    fun remoteRouterStringsMatchCustomerAndAdminSpecification() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Remote Router Access", context.getString(R.string.remote_router_access_title))
        assertEquals("Remote Router Login", context.getString(R.string.remote_customer_title))
        assertEquals("WiFi তে কানেক্ট আছে কিনা চেক করুন", context.getString(R.string.remote_customer_wifi_check))
        assertEquals("Retry", context.getString(R.string.remote_action_retry))
        assertEquals(
            "Demo Mode: No real router found. Connect phone to real Router WiFi to test.",
            context.getString(R.string.remote_demo_mode_notice),
        )
        assertEquals(
            "Support is connected - Tap to Disconnect",
            context.getString(R.string.remote_banner_connected),
        )
        assertEquals("Not now", context.getString(R.string.remote_bluetooth_not_now))
        assertEquals(RemoteSessionStatus.DISCONNECTED, RemoteSessionStatus.fromRaw("UNKNOWN_VALUE"))
    }

    @Test
    fun dashboardShowsOneRemoteRouterCardAndPreservesExistingDashboard() {
        var navigatedRoute: String? = null
        val testServer = SpeedTestServer(
            id = "test",
            label = "Test Server",
            hostHint = "speed.cloudflare.com",
            downloadUrl = "https://speed.cloudflare.com/__down?bytes=1000000",
            uploadUrl = null,
        )
        composeRule.setContent {
            IspRadarTheme {
                HomeDashboardScreen(
                    uiState = IspRadarUiState(
                        speedTestState = SpeedTestState(selectedServer = testServer),
                        speedServers = listOf(testServer),
                    ),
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
                    onNavigate = { route -> navigatedRoute = route },
                )
            }
        }

        composeRule.onNodeWithTag("dashboard_header_card").assertIsDisplayed()
        composeRule.onNodeWithTag("run_network_scan_button").assertIsDisplayed()
        composeRule.onAllNodes(hasScrollAction())[0].performScrollToNode(hasTestTag("remote_router_dashboard_card"))
        composeRule.onNodeWithTag("remote_router_dashboard_card").assertIsDisplayed()
        composeRule.onNodeWithText("Remote Router Access").assertIsDisplayed()
        composeRule.onNodeWithTag("remote_router_dashboard_card").performClick()
        assertEquals(IspRadarRoutes.REMOTE_ROUTER_ACCESS, navigatedRoute)
    }

    @Test
    fun customerScreenHidesTechnicalIpDetailsAndShowsWifiRetryAndDisconnectBanner() {
        var disconnected = false
        var dismissedBluetooth = false
        var retried = false

        val connectedSession = RemoteSession(
            id = "482910",
            code = "482910",
            adminUid = "admin_1",
            adminName = "Alex Support",
            status = RemoteSessionStatus.CONNECTED.name,
            customerUid = "cust_1",
            customerName = "Sam Customer",
            customerPhone = "",
            routerGatewayIp = "192.168.0.1",
            routerBrand = "TP-Link",
            routerFound = true,
            wifiSsid = "HomeFiber5G",
            tunnelEndpoint = "ws://127.0.0.1:45123",
        )

        composeRule.setContent {
            IspRadarTheme {
                RemoteRouterAuthenticatedContent(
                    uiState = RemoteRouterUiState(
                        panelMode = RemotePanelMode.CUSTOMER,
                        isWifiConnected = true,
                        wifiSsid = "HomeFiber5G",
                        detectedGatewayIp = "192.168.0.1",
                        detectedRouterBrand = "TP-Link",
                        customerWifiCheckError = true,
                        isBluetoothOffNoticeVisible = true,
                        activeSession = connectedSession,
                        sessionRemainingSeconds = 1790L,
                    ),
                    userEmail = "customer@example.com",
                    onBack = {},
                    onSignOut = {},
                    onSelectMode = {},
                    onDismissBluetoothNotice = { dismissedBluetooth = true },
                    onOtpDigitChanged = { _, _ -> },
                    onContinueCustomer = {},
                    onRetryCustomer = { retried = true },
                    onCancelCustomer = {},
                    onDisconnect = { disconnected = true },
                    onAdminNameChanged = {},
                    onGenerateCode = {},
                    onOpenRouterPanel = {},
                    onTestRouterConnection = {},
                    onToggleManualIp = {},
                    onManualIpChanged = {},
                    onConnectManualIp = {},
                    onToggleManualWebView = {},
                    onFetchRouterPage = { _, _, _ -> },
                    onApplyPppoe = { _, _, _, _ -> },
                    onApplyWifi = { _, _, _, _ -> },
                    onRebootRouter = { _, _ -> },
                )
            }
        }

        composeRule.onNodeWithTag("remote_disconnect_banner").assertIsDisplayed()
        composeRule.onNodeWithText("Support is connected - Tap to Disconnect").assertIsDisplayed()
        composeRule.onNodeWithTag("remote_bluetooth_not_now_button").performClick()
        assertTrue(dismissedBluetooth)
        composeRule.onNodeWithTag("remote_disconnect_button").performClick()
        assertTrue(disconnected)
        composeRule.onNodeWithTag("remote_otp_box_0").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("remote_otp_box_5").assertIsDisplayed()
        composeRule.onNodeWithText("Connected to WiFi: HomeFiber5G ✅").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("WiFi তে কানেক্ট আছে কিনা চেক করুন").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("remote_customer_retry_button").performScrollTo().performClick()
        assertTrue(retried)
        // Customer screen MUST NOT show IP, Gateway, or Router Brand
        composeRule.onAllNodesWithText("192.168.0.1", substring = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("TP-Link", substring = true).assertCountEquals(0)
    }

    @Test
    fun adminScreenDisplaysAutoCardOpenPanelTestConnectionManualIpAndAuditLog() {
        var generateClicked = false
        var openPanelClicked = false
        var testConnClicked = false
        var manualToggleClicked = false

        val session = RemoteSession(
            id = "482910",
            code = "482910",
            adminUid = "admin_1",
            adminName = "Alex Support",
            status = RemoteSessionStatus.CONNECTED.name,
            customerUid = "cust_1",
            customerName = "Sam Customer",
            customerPhone = "",
            routerGatewayIp = "192.168.0.1",
            routerBrand = "TP-Link",
            routerFound = true,
            wifiSsid = "HomeFiber5G",
            wifiSignalDbm = -52,
            phoneModel = "Pixel 8",
            tunnelEndpoint = "ws://127.0.0.1:45123",
        )
        val logs = listOf(
            RemoteAuditLogEntry(
                id = "log_1",
                sessionCode = "482910",
                adminUid = "admin_1",
                adminName = "Alex Support",
                actorUid = "admin_1",
                action = "SET_WIFI",
                whatChanged = "Updated Wi-Fi SSID to 'HomeNet' (passphrase redacted)",
            )
        )

        composeRule.setContent {
            IspRadarTheme {
                RemoteRouterAuthenticatedContent(
                    uiState = RemoteRouterUiState(
                        panelMode = RemotePanelMode.ADMIN,
                        isEmulatorDemoMode = true,
                        emulatorDemoMessage = "Demo Mode: No real router found. Connect phone to real Router WiFi to test.",
                        activeSession = session,
                        isRouterPanelOpen = true,
                        routerConnectionTestResult = true,
                        sessionRemainingSeconds = 1750L,
                        auditLogs = logs,
                    ),
                    userEmail = "admin@isp.com",
                    onBack = {},
                    onSignOut = {},
                    onSelectMode = {},
                    onDismissBluetoothNotice = {},
                    onOtpDigitChanged = { _, _ -> },
                    onContinueCustomer = {},
                    onRetryCustomer = {},
                    onCancelCustomer = {},
                    onDisconnect = {},
                    onAdminNameChanged = {},
                    onGenerateCode = { generateClicked = true },
                    onOpenRouterPanel = { openPanelClicked = true },
                    onTestRouterConnection = { testConnClicked = true },
                    onToggleManualIp = { manualToggleClicked = true },
                    onManualIpChanged = {},
                    onConnectManualIp = {},
                    onToggleManualWebView = {},
                    onFetchRouterPage = { _, _, _ -> },
                    onApplyPppoe = { _, _, _, _ -> },
                    onApplyWifi = { _, _, _, _ -> },
                    onRebootRouter = { _, _ -> },
                )
            }
        }

        composeRule.onNodeWithTag("remote_demo_mode_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("remote_generate_code_button").performScrollTo().performClick()
        assertTrue(generateClicked)
        composeRule.onNodeWithTag("remote_generated_code_text").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Sam Customer - Connected").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Router: TP-Link - 192.168.0.1 - Found ✅").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("WiFi: HomeFiber5G - Connected ✅").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("remote_open_router_panel_button").performScrollTo().performClick()
        assertTrue(openPanelClicked)
        composeRule.onNodeWithTag("remote_test_connection_button").performScrollTo().performClick()
        assertTrue(testConnClicked)
        composeRule.onNodeWithText("Router Found").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("remote_manual_ip_toggle").performScrollTo().performClick()
        assertTrue(manualToggleClicked)

        composeRule.onNodeWithTag("remote_quick_pppoe_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("remote_quick_wifi_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("remote_quick_reboot_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Updated Wi-Fi SSID to 'HomeNet' (passphrase redacted)").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun bottomNavExcludesTrackerAndIspTabs() {
        assertEquals(
            listOf(BottomNavTab.HOME, BottomNavTab.WIFI, BottomNavTab.NEARBY),
            BottomNavTab.entries,
        )
    }
}
