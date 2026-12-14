package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.IspIssueReportEntry
import com.example.domain.model.SavedNetworkReport
import com.example.domain.model.UserPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.ispRadarLightDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "isp_radar_settings_v1"
)

class PreferencesRepository(
    private val context: Context,
) {
    private object Keys {
        val AUTO_SCAN_ON_OPEN = booleanPreferencesKey("auto_scan_on_open")
        val ENABLE_NETWORK_ALERTS = booleanPreferencesKey("enable_network_alerts")
        val SHOW_DIAGNOSTIC_NOTES = booleanPreferencesKey("show_diagnostic_notes")
        val WIFI_PERMISSION_ASKED = booleanPreferencesKey("wifi_permission_asked")
        val NOTIFICATION_PERMISSION_ASKED = booleanPreferencesKey("notification_permission_asked")
        val SAVED_REPORT_JSON = stringPreferencesKey("saved_network_report_json")
        val ISP_ISSUE_REPORTS_JSON = stringPreferencesKey("isp_issue_reports_json")
    }

    val preferences: Flow<UserPreferences> = context.ispRadarLightDataStore.data.map { prefs ->
        UserPreferences(
            autoScanOnOpen = prefs[Keys.AUTO_SCAN_ON_OPEN] ?: true,
            enableNetworkAlerts = prefs[Keys.ENABLE_NETWORK_ALERTS] ?: false,
            showDiagnosticNotes = prefs[Keys.SHOW_DIAGNOSTIC_NOTES] ?: true,
            wifiPermissionAsked = prefs[Keys.WIFI_PERMISSION_ASKED] ?: false,
            notificationPermissionAsked = prefs[Keys.NOTIFICATION_PERMISSION_ASKED] ?: false,
        )
    }

    val latestSavedReport: Flow<SavedNetworkReport?> = context.ispRadarLightDataStore.data.map { prefs ->
        val raw = prefs[Keys.SAVED_REPORT_JSON] ?: return@map null
        decodeSavedReport(raw)
    }

    val localIspReports: Flow<List<IspIssueReportEntry>> = context.ispRadarLightDataStore.data.map { prefs ->
        val raw = prefs[Keys.ISP_ISSUE_REPORTS_JSON] ?: return@map emptyList()
        decodeIspReports(raw)
    }

    suspend fun setAutoScanOnOpen(enabled: Boolean) {
        context.ispRadarLightDataStore.edit { it[Keys.AUTO_SCAN_ON_OPEN] = enabled }
    }

    suspend fun setEnableNetworkAlerts(enabled: Boolean) {
        context.ispRadarLightDataStore.edit { it[Keys.ENABLE_NETWORK_ALERTS] = enabled }
    }

    suspend fun setShowDiagnosticNotes(enabled: Boolean) {
        context.ispRadarLightDataStore.edit { it[Keys.SHOW_DIAGNOSTIC_NOTES] = enabled }
    }

    suspend fun setWifiPermissionAsked(asked: Boolean) {
        context.ispRadarLightDataStore.edit { it[Keys.WIFI_PERMISSION_ASKED] = asked }
    }

    suspend fun markWifiPermissionAsked() {
        setWifiPermissionAsked(true)
    }

    suspend fun markNotificationPermissionAsked() {
        context.ispRadarLightDataStore.edit { it[Keys.NOTIFICATION_PERMISSION_ASKED] = true }
    }

    suspend fun saveNetworkReport(report: SavedNetworkReport) {
        val json = JSONObject().apply {
            put("savedAtEpochMs", report.savedAtEpochMs)
            put("connectionSummary", report.connectionSummary)
            put("transportLabel", report.transportLabel)
            put("ispName", report.ispName ?: "")
            put("publicIp", report.publicIp ?: "")
            put("gatewayIp", report.gatewayIp ?: "")
            put("gatewayLatencyMs", report.gatewayLatencyMs ?: -1.0)
            put("dnsServer", report.dnsServer ?: "")
            put("dnsStatus", report.dnsStatus)
            put("wifiRssiDbm", report.wifiRssiDbm ?: 0)
            put("wifiLinkSpeedMbps", report.wifiLinkSpeedMbps ?: 0)
        }.toString()
        context.ispRadarLightDataStore.edit { it[Keys.SAVED_REPORT_JSON] = json }
    }

    suspend fun addLocalIspIssueReport(entry: IspIssueReportEntry) {
        context.ispRadarLightDataStore.edit { prefs ->
            val current = prefs[Keys.ISP_ISSUE_REPORTS_JSON]?.let(::decodeIspReports).orEmpty()
            val updated = (listOf(entry) + current).take(20)
            val arr = JSONArray()
            updated.forEach { item ->
                arr.put(
                    JSONObject().apply {
                        put("id", item.id)
                        put("ispName", item.ispName)
                        put("category", item.category)
                        put("description", item.description)
                        put("createdAtEpochMs", item.createdAtEpochMs)
                    }
                )
            }
            prefs[Keys.ISP_ISSUE_REPORTS_JSON] = arr.toString()
        }
    }

    private fun decodeSavedReport(raw: String): SavedNetworkReport? = try {
        val obj = JSONObject(raw)
        val ts = obj.optLong("savedAtEpochMs", 0L)
        if (ts <= 0L) null
        else SavedNetworkReport(
            savedAtEpochMs = ts,
            connectionSummary = obj.optString("connectionSummary"),
            transportLabel = obj.optString("transportLabel"),
            ispName = obj.optString("ispName").takeIf { it.isNotBlank() },
            publicIp = obj.optString("publicIp").takeIf { it.isNotBlank() },
            gatewayIp = obj.optString("gatewayIp").takeIf { it.isNotBlank() },
            gatewayLatencyMs = obj.optDouble("gatewayLatencyMs", -1.0).takeIf { it >= 0.0 },
            dnsServer = obj.optString("dnsServer").takeIf { it.isNotBlank() },
            dnsStatus = obj.optString("dnsStatus", "Not checked"),
            wifiRssiDbm = obj.optInt("wifiRssiDbm", 0).takeIf { it < 0 },
            wifiLinkSpeedMbps = obj.optInt("wifiLinkSpeedMbps", 0).takeIf { it > 0 },
        )
    } catch (_: Exception) {
        null
    }

    private fun decodeIspReports(raw: String): List<IspIssueReportEntry> = try {
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                add(
                    IspIssueReportEntry(
                        id = obj.optLong("id", 0L),
                        ispName = obj.optString("ispName"),
                        category = obj.optString("category"),
                        description = obj.optString("description"),
                        createdAtEpochMs = obj.optLong("createdAtEpochMs", 0L),
                    )
                )
            }
        }
    } catch (_: Exception) {
        emptyList()
    }
}
