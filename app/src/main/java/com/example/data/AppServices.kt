package com.example.data

import android.content.Context
import com.example.data.network.ActiveDiagnosticsService
import com.example.data.network.AndroidNetworkSystemService
import com.example.data.network.NetworkSystemService
import com.example.data.network.WifiScanRepository
import com.example.data.preferences.PreferencesRepository
import com.example.permissions.AndroidPermissionManager

class AppServices private constructor(context: Context) {
    private val appContext = context.applicationContext

    val permissionManager = AndroidPermissionManager(appContext)
    val preferencesRepository = PreferencesRepository(appContext)
    val systemService: NetworkSystemService =
        AndroidNetworkSystemService(appContext, permissionManager)
    val wifiScanRepository = WifiScanRepository(systemService, permissionManager)
    val activeDiagnostics = ActiveDiagnosticsService()

    companion object {
        @Volatile
        private var instance: AppServices? = null

        fun get(context: Context): AppServices =
            instance ?: synchronized(this) {
                instance ?: AppServices(context).also { instance = it }
            }
    }
}
