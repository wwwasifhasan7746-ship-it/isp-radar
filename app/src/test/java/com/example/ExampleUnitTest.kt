package com.example

import com.example.data.network.InputValidators
import com.example.domain.model.InternetStatus
import com.example.domain.model.IspInfoSnapshot
import com.example.domain.model.LiveConnectivitySnapshot
import com.example.domain.model.LivePingStatus
import com.example.domain.model.NetworkTransport
import com.example.ui.viewmodel.IspRadarViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun sanitizeHost_acceptsValidHostsAndRejectsFlags() {
        assertEquals("1.1.1.1", InputValidators.sanitizeHost(" 1.1.1.1 "))
        assertEquals("google.com", InputValidators.sanitizeHost("google.com"))
        assertEquals("192.168.1.1", InputValidators.sanitizeHost("192.168.1.1"))
        assertNull(InputValidators.sanitizeHost(""))
        assertNull(InputValidators.sanitizeHost("-c 10 1.1.1.1"))
        assertNull(InputValidators.sanitizeHost("bad host name"))
    }

    @Test
    fun sanitizeDomain_stripsSchemeAndValidates() {
        assertEquals("example.org", InputValidators.sanitizeDomain("https://example.org/test"))
        assertNull(InputValidators.sanitizeDomain("localhost"))
        assertNull(InputValidators.sanitizeDomain("-rf"))
    }

    @Test
    fun classifyLivePingStatus_appliesConfiguredThresholds() {
        assertEquals(LivePingStatus.GOOD, IspRadarViewModel.classifyLivePingStatus(true, 18.5))
        assertEquals(LivePingStatus.GOOD, IspRadarViewModel.classifyLivePingStatus(true, 60.0))
        assertEquals(LivePingStatus.ELEVATED, IspRadarViewModel.classifyLivePingStatus(true, 60.1))
        assertEquals(LivePingStatus.ELEVATED, IspRadarViewModel.classifyLivePingStatus(true, 150.0))
        assertEquals(LivePingStatus.HIGH_OR_LOSS, IspRadarViewModel.classifyLivePingStatus(true, 150.1))
        assertEquals(LivePingStatus.HIGH_OR_LOSS, IspRadarViewModel.classifyLivePingStatus(false, null))
    }

    @Test
    fun buildDefaultLivePingTargets_containsAllTenTargetsWithoutFakingMissingIps() {
        val offlineConn = LiveConnectivitySnapshot(
            internetStatus = InternetStatus.OFFLINE,
            transport = NetworkTransport.NONE,
            gatewayIp = null,
            dnsServers = emptyList(),
        )
        val targets = IspRadarViewModel.buildDefaultLivePingTargets(
            connectivity = offlineConn,
            ispInfo = IspInfoSnapshot(publicIp = null),
            removedIds = emptySet(),
        )

        assertEquals(10, targets.size)
        val gateway = targets.first { it.id == IspRadarViewModel.TARGET_ID_GATEWAY }
        assertNull(gateway.hostOrIp)
        assertEquals(LivePingStatus.UNAVAILABLE, gateway.status)
        assertEquals("Unavailable", gateway.statusDetail)

        val cloudflare = targets.first { it.name == "Cloudflare" }
        assertEquals("1.1.1.1", cloudflare.hostOrIp)
        assertEquals(LivePingStatus.UNTESTED, cloudflare.status)
        assertTrue(cloudflare.historyMs.isEmpty())
    }
}
