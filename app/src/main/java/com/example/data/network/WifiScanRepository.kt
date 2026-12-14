package com.example.data.network

import com.example.domain.model.LiveConnectivitySnapshot
import com.example.domain.model.WifiConnectionSnapshot
import com.example.domain.model.WifiScanState
import com.example.permissions.AndroidPermissionManager
import com.example.permissions.PermissionFeature
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

class WifiScanRepository(
    private val systemService: NetworkSystemService,
    private val permissionManager: AndroidPermissionManager,
) {
    private val _wifiScanState = MutableStateFlow<WifiScanState>(WifiScanState.Idle)
    val wifiScanState: StateFlow<WifiScanState> = _wifiScanState.asStateFlow()

    val wifiConnection: StateFlow<WifiConnectionSnapshot> = systemService.wifiConnection
    val liveConnectivity: StateFlow<LiveConnectivitySnapshot> = systemService.liveConnectivity

    fun refreshConnectionInfo() {
        systemService.refreshAllLocalState()
    }

    fun is6GHzSupported(): Boolean = systemService.is6GHzSupported()

    fun isLocationEnabled(): Boolean = permissionManager.isLocationEnabled()

    fun isScanPermissionGranted(): Boolean =
        permissionManager.isFeatureGranted(PermissionFeature.WIFI_SCAN_AND_SSID)

    suspend fun scanNearbyWifi(): WifiScanState {
        systemService.refreshAllLocalState()
        if (!isScanPermissionGranted()) {
            _wifiScanState.value = WifiScanState.PermissionRequired
            return WifiScanState.PermissionRequired
        }
        if (!isLocationEnabled()) {
            _wifiScanState.value = WifiScanState.LocationDisabled
            return WifiScanState.LocationDisabled
        }

        _wifiScanState.value = WifiScanState.Scanning
        val result = withContext(Dispatchers.IO) {
            systemService.scanNearbyWifi()
        }
        _wifiScanState.value = result
        return result
    }

    fun updateScanState(state: WifiScanState) {
        _wifiScanState.value = state
    }
}
