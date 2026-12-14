package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.network.AndroidNetworkSystemService
import com.example.domain.model.GatewayLatencyResult
import com.example.domain.model.HealthLevel
import com.example.domain.model.InternetStatus
import com.example.domain.model.LiveConnectivitySnapshot
import com.example.domain.model.NetworkTransport
import com.example.domain.model.WifiConnectionSnapshot
import com.example.permissions.AndroidPermissionManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun englishAppStringsMatchPhase12Spec() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("ISP Radar", context.getString(R.string.app_name))
        assertEquals("Run Again", context.getString(R.string.action_run_again))
        assertEquals("Wi-Fi Connected", context.getString(R.string.status_wifi_connected))
        assertEquals("No saved reports yet.", context.getString(R.string.empty_saved_reports))
    }

    @Test
    fun networkHealthRemainsInsufficientWhenOfflineOrIncomplete() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val service = AndroidNetworkSystemService(context, AndroidPermissionManager(context))

        val offlineHealth = service.computeNetworkHealth(
            connectivity = LiveConnectivitySnapshot(internetStatus = InternetStatus.OFFLINE),
            wifi = WifiConnectionSnapshot(),
            gatewayLatency = GatewayLatencyResult(),
        )
        assertFalse(offlineHealth.isSufficientData)
        assertEquals(HealthLevel.INSUFFICIENT, offlineHealth.healthLevel)

        val healthySummary = service.computeNetworkHealth(
            connectivity = LiveConnectivitySnapshot(
                internetStatus = InternetStatus.CONNECTED,
                transport = NetworkTransport.WIFI,
                dnsServers = listOf("1.1.1.1"),
            ),
            wifi = WifiConnectionSnapshot(isWifiActive = true, rssiDbm = -55),
            gatewayLatency = GatewayLatencyResult(gatewayIp = "192.168.1.1", latencyMs = 4.2),
        )
        assertTrue(healthySummary.isSufficientData)
        assertEquals(HealthLevel.GOOD, healthySummary.healthLevel)
    }
}
