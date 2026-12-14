package com.example.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Lan
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Router
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.ui.graphics.vector.ImageVector

object IspRadarRoutes {
    // Bottom Navigation Destinations
    const val HOME = "home"
    const val WIFI = "wifi"
    const val NEARBY = "nearby"
    const val TRACKER = "tracker"
    const val ISP = "isp"

    // Modular Diagnostic & Utility Screens
    const val NETWORK_ANALYZER = "network_analyzer"
    const val SPEED_TEST = "speed_test"
    const val PING_TEST = "ping_test"
    const val DNS_LOOKUP = "dns_lookup"
    const val TRACEROUTE = "traceroute"
    const val ROUTER_TOOLS = "router_tools"
    const val DEVICE_INFO = "device_info"
    const val SETTINGS = "settings"
    const val ABOUT_PRIVACY = "about_privacy"
    const val REMOTE_ROUTER_ACCESS = "remote_router_access"
}

enum class BottomNavTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
) {
    HOME(
        route = IspRadarRoutes.HOME,
        label = "Home",
        selectedIcon = Icons.Rounded.Home,
        unselectedIcon = Icons.Outlined.Home,
        testTag = "nav_home",
    ),
    WIFI(
        route = IspRadarRoutes.WIFI,
        label = "Wi-Fi",
        selectedIcon = Icons.Rounded.Wifi,
        unselectedIcon = Icons.Outlined.Wifi,
        testTag = "nav_wifi",
    ),
    NEARBY(
        route = IspRadarRoutes.NEARBY,
        label = "Nearby",
        selectedIcon = Icons.Rounded.Radar,
        unselectedIcon = Icons.Outlined.Radar,
        testTag = "nav_nearby",
    ),
}

data class QuickToolItem(
    val route: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val testTag: String,
)

val HomeQuickTools: List<QuickToolItem> = listOf(
    QuickToolItem(
        route = IspRadarRoutes.ISP,
        title = "ISP Finder",
        subtitle = "Public IP & provider",
        icon = Icons.Outlined.Public,
        testTag = "quick_isp_finder",
    ),
    QuickToolItem(
        route = IspRadarRoutes.WIFI,
        title = "Wi-Fi Analyzer",
        subtitle = "Signal, band & channel",
        icon = Icons.Outlined.Wifi,
        testTag = "quick_wifi_analyzer",
    ),
    QuickToolItem(
        route = IspRadarRoutes.NETWORK_ANALYZER,
        title = "Network Analyzer",
        subtitle = "Link, DNS & gateway",
        icon = Icons.Outlined.Lan,
        testTag = "quick_network_analyzer",
    ),
    QuickToolItem(
        route = IspRadarRoutes.SPEED_TEST,
        title = "Speed Test",
        subtitle = "HTTP throughput",
        icon = Icons.Outlined.Speed,
        testTag = "quick_speed_test",
    ),
    QuickToolItem(
        route = IspRadarRoutes.PING_TEST,
        title = "Ping Test",
        subtitle = "Latency & loss",
        icon = Icons.Outlined.NetworkCheck,
        testTag = "quick_ping_test",
    ),
    QuickToolItem(
        route = IspRadarRoutes.DNS_LOOKUP,
        title = "DNS Lookup",
        subtitle = "A, AAAA & CNAME",
        icon = Icons.Outlined.Dns,
        testTag = "quick_dns_lookup",
    ),
    QuickToolItem(
        route = IspRadarRoutes.TRACEROUTE,
        title = "Traceroute",
        subtitle = "Hop path probe",
        icon = Icons.Outlined.Timeline,
        testTag = "quick_traceroute",
    ),
    QuickToolItem(
        route = IspRadarRoutes.ROUTER_TOOLS,
        title = "Router Login",
        subtitle = "Gateway & admin portal",
        icon = Icons.Outlined.Router,
        testTag = "quick_router_login",
    ),
)
