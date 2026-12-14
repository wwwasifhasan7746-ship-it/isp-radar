package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.components.IspRadarBottomBar
import com.example.ui.navigation.BottomNavTab
import com.example.ui.navigation.IspRadarRoutes
import com.example.ui.screens.AboutPrivacyScreen
import com.example.ui.screens.DeviceInfoScreen
import com.example.ui.screens.DnsLookupScreen
import com.example.ui.screens.HomeDashboardScreen
import com.example.ui.screens.IspFinderScreen
import com.example.ui.screens.NearbyWifiScreen
import com.example.ui.screens.NetworkAnalyzerScreen
import com.example.ui.screens.NetworkTrackerHubScreen
import com.example.ui.screens.PingTestScreen
import com.example.ui.screens.RemoteRouterAccessScreen
import com.example.ui.screens.RouterToolsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SpeedTestScreen
import com.example.ui.screens.TracerouteScreen
import com.example.ui.screens.WifiAnalyzerScreen
import com.example.ui.theme.IspRadarTheme
import com.example.ui.theme.LightBgMain
import com.example.ui.viewmodel.IspRadarUiState
import com.example.ui.viewmodel.IspRadarViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                scrim = LightBgMain.toArgb(),
                darkScrim = LightBgMain.toArgb(),
            ),
            navigationBarStyle = SystemBarStyle.light(
                scrim = LightBgMain.toArgb(),
                darkScrim = LightBgMain.toArgb(),
            ),
        )
        setContent {
            val viewModel: IspRadarViewModel = viewModel()
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()

            IspRadarTheme {
                IspRadarAppShell(
                    viewModel = viewModel,
                    uiState = uiState,
                )
            }
        }
    }
}

@Composable
private fun IspRadarAppShell(
    viewModel: IspRadarViewModel,
    uiState: IspRadarUiState,
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    val bottomTabRoutes = BottomNavTab.entries.map { it.route }.toSet()
    val showBottomBar = currentRoute in bottomTabRoutes

    fun navigateTo(route: String) {
        if (route in bottomTabRoutes) {
            navController.navigate(route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        } else {
            navController.navigate(route) {
                launchSingleTop = true
            }
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = LightBgMain,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (showBottomBar) {
                IspRadarBottomBar(
                    currentRoute = currentRoute,
                    onNavigate = ::navigateTo,
                )
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .then(if (!showBottomBar) Modifier.navigationBarsPadding() else Modifier),
        ) {
            NavHost(
                navController = navController,
                startDestination = IspRadarRoutes.HOME,
            ) {
                composable(IspRadarRoutes.HOME) {
                    HomeDashboardScreen(
                        uiState = uiState,
                        onRunNetworkScan = viewModel::runNetworkScan,
                        onStartSpeedTest = viewModel::startSpeedTest,
                        onStopSpeedTest = viewModel::stopSpeedTest,
                        onSelectSpeedServer = viewModel::selectSpeedServer,
                        onStartLivePing = viewModel::startLivePing,
                        onStopLivePing = viewModel::stopLivePing,
                        onSelectLivePingInterval = viewModel::setLivePingInterval,
                        onToggleLivePingEdit = viewModel::toggleLivePingEdit,
                        onAddCustomPingTarget = viewModel::addCustomPingTarget,
                        onRemovePingTarget = viewModel::removePingTarget,
                        onRestoreDefaultPingTargets = viewModel::restoreDefaultPingTargets,
                        onSubmitLocalIspReport = viewModel::submitLocalIspReport,
                        onNavigate = ::navigateTo,
                    )
                }

                composable(IspRadarRoutes.WIFI) {
                    val wifiAnalyzerViewModel: com.example.ui.viewmodel.WifiAnalyzerViewModel = viewModel()
                    WifiAnalyzerScreen(
                        viewModel = wifiAnalyzerViewModel,
                        onOpenNearby = { navigateTo(IspRadarRoutes.NEARBY) },
                    )
                }

                composable(IspRadarRoutes.NEARBY) {
                    NearbyWifiScreen(
                        uiState = uiState,
                        viewModel = viewModel,
                    )
                }

                composable(IspRadarRoutes.TRACKER) {
                    NetworkTrackerHubScreen(
                        uiState = uiState,
                        onRunScan = viewModel::runNetworkScan,
                        onNavigate = ::navigateTo,
                    )
                }

                composable(IspRadarRoutes.ISP) {
                    IspFinderScreen(
                        uiState = uiState,
                        onRefreshIsp = viewModel::refreshIspInfoOnly,
                    )
                }

                composable(IspRadarRoutes.NETWORK_ANALYZER) {
                    NetworkAnalyzerScreen(
                        uiState = uiState,
                        onRunScan = viewModel::runNetworkScan,
                        onBack = { navController.popBackStack() },
                    )
                }

                composable(IspRadarRoutes.SPEED_TEST) {
                    SpeedTestScreen(
                        uiState = uiState,
                        viewModel = viewModel,
                        onBack = { navController.popBackStack() },
                    )
                }

                composable(IspRadarRoutes.PING_TEST) {
                    PingTestScreen(
                        uiState = uiState,
                        viewModel = viewModel,
                        onBack = { navController.popBackStack() },
                    )
                }

                composable(IspRadarRoutes.DNS_LOOKUP) {
                    DnsLookupScreen(
                        uiState = uiState,
                        viewModel = viewModel,
                        onBack = { navController.popBackStack() },
                    )
                }

                composable(IspRadarRoutes.TRACEROUTE) {
                    TracerouteScreen(
                        uiState = uiState,
                        viewModel = viewModel,
                        onBack = { navController.popBackStack() },
                    )
                }

                composable(IspRadarRoutes.ROUTER_TOOLS) {
                    RouterToolsScreen(
                        uiState = uiState,
                        onProbeGateway = viewModel::probeGateway,
                        onBack = { navController.popBackStack() },
                    )
                }

                composable(IspRadarRoutes.DEVICE_INFO) {
                    DeviceInfoScreen(
                        uiState = uiState,
                        onBack = { navController.popBackStack() },
                    )
                }

                composable(IspRadarRoutes.SETTINGS) {
                    SettingsScreen(
                        uiState = uiState,
                        viewModel = viewModel,
                        onOpenAbout = { navigateTo(IspRadarRoutes.ABOUT_PRIVACY) },
                        onBack = { navController.popBackStack() },
                    )
                }

                composable(IspRadarRoutes.ABOUT_PRIVACY) {
                    AboutPrivacyScreen(
                        onBack = { navController.popBackStack() },
                    )
                }

                composable(IspRadarRoutes.REMOTE_ROUTER_ACCESS) {
                    RemoteRouterAccessScreen(
                        onBack = { navController.popBackStack() },
                    )
                }
            }
        }
    }
}
