package com.example.data.network

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

data class WifiCallingSupportState(
    val isSupported: Boolean = false,
    val statusLabel: String = "Not Supported",
    val detailNote: String = "This device or carrier does not expose a public Wi-Fi Calling settings screen.",
    val settingsIntentAction: String? = null,
)

object WifiCallingSupport {

    private val candidateActions = listOf(
        "android.settings.WIFI_CALLING_SETTINGS",
        "com.android.settings.WIFI_CALLING_SETTINGS",
    )

    fun checkSupport(context: Context): WifiCallingSupportState {
        val pm = context.packageManager ?: return WifiCallingSupportState()
        val hasTelephony = try {
            pm.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)
        } catch (_: Exception) {
            false
        }
        if (!hasTelephony) {
            return WifiCallingSupportState(
                isSupported = false,
                statusLabel = "Not Supported",
                detailNote = "Telephony hardware is not available on this device.",
                settingsIntentAction = null,
            )
        }

        for (action in candidateActions) {
            val intent = Intent(action)
            val resolved = try {
                pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
            } catch (_: Exception) {
                null
            }
            if (resolved != null) {
                return WifiCallingSupportState(
                    isSupported = true,
                    statusLabel = "Supported",
                    detailNote = "Device exposes Android Wi-Fi Calling settings. Carrier activation and status remain managed by system settings.",
                    settingsIntentAction = action,
                )
            }
        }

        return WifiCallingSupportState(
            isSupported = false,
            statusLabel = "Not Supported",
            detailNote = "Not Supported — This device or carrier does not expose a public Wi-Fi Calling settings shortcut.",
            settingsIntentAction = null,
        )
    }

    fun openWifiCallingSettings(
        context: Context,
        supportState: WifiCallingSupportState,
    ): Boolean {
        val action = supportState.settingsIntentAction ?: return false
        return try {
            val intent = Intent(action).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }
}
