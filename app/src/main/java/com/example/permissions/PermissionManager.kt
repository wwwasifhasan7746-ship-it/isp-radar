package com.example.permissions

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

enum class PermissionFeature {
    WIFI_SCAN_AND_SSID,
    NETWORK_ALERTS,
}

data class FeaturePermissionStatus(
    val feature: PermissionFeature,
    val title: String,
    val isGranted: Boolean,
    val isSupportedOnOs: Boolean,
    val rationale: String,
    val requiredPermissions: List<String>,
    val canRequestAgain: Boolean,
)

class AndroidPermissionManager(
    private val context: Context,
) {
    private val appContext = context.applicationContext

    fun requiredPermissionsFor(feature: PermissionFeature): List<String> = when (feature) {
        PermissionFeature.WIFI_SCAN_AND_SSID -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                listOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.NEARBY_WIFI_DEVICES,
                )
            } else {
                listOf(Manifest.permission.ACCESS_FINE_LOCATION)
            }
        }
        PermissionFeature.NETWORK_ALERTS -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                listOf(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                emptyList()
            }
        }
    }

    fun isFeatureGranted(feature: PermissionFeature): Boolean {
        val perms = requiredPermissionsFor(feature)
        if (perms.isEmpty()) return true
        return when (feature) {
            PermissionFeature.WIFI_SCAN_AND_SSID -> {
                // Fine Location is required across Android versions for WifiManager scan results & SSID/BSSID;
                // NEARBY_WIFI_DEVICES alone does not guarantee full Wi-Fi scan result access on Android 13+.
                val fineGranted = isPermissionGranted(Manifest.permission.ACCESS_FINE_LOCATION)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    fineGranted && isPermissionGranted(Manifest.permission.NEARBY_WIFI_DEVICES)
                } else {
                    fineGranted
                }
            }
            PermissionFeature.NETWORK_ALERTS -> perms.all(::isPermissionGranted)
        }
    }

    fun isFineLocationGranted(): Boolean =
        isPermissionGranted(Manifest.permission.ACCESS_FINE_LOCATION)

    fun isPermissionGranted(permission: String): Boolean =
        ContextCompat.checkSelfPermission(appContext, permission) == PackageManager.PERMISSION_GRANTED

    @Suppress("DEPRECATION")
    fun isLocationEnabled(): Boolean {
        val lm = appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            lm.isLocationEnabled
        } else {
            try {
                val mode = Settings.Secure.getInt(
                    appContext.contentResolver,
                    Settings.Secure.LOCATION_MODE,
                    Settings.Secure.LOCATION_MODE_OFF,
                )
                mode != Settings.Secure.LOCATION_MODE_OFF
            } catch (_: Exception) {
                lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                    lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
            }
        }
    }

    fun evaluateFeature(
        feature: PermissionFeature,
        activity: Activity?,
        alreadyAskedBefore: Boolean,
    ): FeaturePermissionStatus {
        val required = requiredPermissionsFor(feature)
        val granted = isFeatureGranted(feature)
        val showRationale = if (activity != null && required.isNotEmpty()) {
            required.any { ActivityCompat.shouldShowRequestPermissionRationale(activity, it) }
        } else {
            false
        }
        val canRequest = !granted && required.isNotEmpty() && (!alreadyAskedBefore || showRationale)

        return when (feature) {
            PermissionFeature.WIFI_SCAN_AND_SSID -> FeaturePermissionStatus(
                feature = feature,
                title = "Location & Nearby Wi-Fi",
                isGranted = granted,
                isSupportedOnOs = true,
                rationale = "Android requires Precise Location permission (and Nearby Wi-Fi Devices on Android 13+) plus system Location enabled to inspect Wi-Fi SSID/BSSID and scan nearby access points. ISP Radar never tracks or uploads your location.",
                requiredPermissions = required,
                canRequestAgain = canRequest,
            )
            PermissionFeature.NETWORK_ALERTS -> FeaturePermissionStatus(
                feature = feature,
                title = "Notifications",
                isGranted = granted,
                isSupportedOnOs = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
                rationale = "Used only if you enable connectivity change alerts in Settings.",
                requiredPermissions = required,
                canRequestAgain = canRequest,
            )
        }
    }

    fun openAppSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null),
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun openLocationSettings(context: Context) {
        val intent = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
