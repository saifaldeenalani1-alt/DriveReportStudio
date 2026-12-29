package com.saifuldeen.drivereportstudio

import android.content.Context
import android.content.SharedPreferences

class Prefs(context: Context) {
    private val sp: SharedPreferences =
        context.getSharedPreferences("drive_report_prefs", Context.MODE_PRIVATE)

    companion object {
        val DEFAULT_CLIENT_ID: String get() = BuildConfig.DEFAULT_CLIENT_ID
        val DEFAULT_CLIENT_SECRET: String get() = BuildConfig.DEFAULT_CLIENT_SECRET
    }

    var clientId: String
        get() = sp.getString("client_id", "")?.takeIf { it.isNotBlank() } ?: DEFAULT_CLIENT_ID
        set(v) = sp.edit().putString("client_id", v.trim()).apply()

    var clientSecret: String
        get() = sp.getString("client_secret", "")?.takeIf { it.isNotBlank() } ?: DEFAULT_CLIENT_SECRET
        set(v) = sp.edit().putString("client_secret", v.trim()).apply()

    var accessToken: String
        get() = sp.getString("access_token", "") ?: ""
        set(v) = sp.edit().putString("access_token", v).apply()

    var refreshToken: String
        get() = sp.getString("refresh_token", "") ?: ""
        set(v) = sp.edit().putString("refresh_token", v).apply()

    var tokenExpiresAt: Long
        get() = sp.getLong("token_expires_at", 0L)
        set(v) = sp.edit().putLong("token_expires_at", v).apply()

    var driveFolderName: String
        get() = sp.getString("drive_folder_name", "مرفقات المشروع الرئيسية") ?: "مرفقات المشروع الرئيسية"
        set(v) = sp.edit().putString("drive_folder_name", v.trim()).apply()

    var retentionDays: Int
        get() = sp.getInt("retention_days", 2)
        set(v) = sp.edit().putInt("retention_days", v.coerceIn(1, 30)).apply()

    var autoSyncEnabled: Boolean
        get() = sp.getBoolean("auto_sync_enabled", true)
        set(v) = sp.edit().putBoolean("auto_sync_enabled", v).apply()

    var syncHour: Int
        get() = sp.getInt("sync_hour", 10)
        set(v) = sp.edit().putInt("sync_hour", v.coerceIn(0, 23)).apply()

    var syncMinute: Int
        get() = sp.getInt("sync_minute", 0)
        set(v) = sp.edit().putInt("sync_minute", v.coerceIn(0, 59)).apply()

    var lastSyncStatus: String
        get() = sp.getString("last_sync_status", "لم تتم المزامنة بعد") ?: "لم تتم المزامنة بعد"
        set(v) = sp.edit().putString("last_sync_status", v).apply()

    var zohoEntriesUrl: String
        get() = sp.getString("zoho_entries_url", "https://forms.zoho.com") ?: "https://forms.zoho.com"
        set(v) = sp.edit().putString("zoho_entries_url", v.trim().ifBlank { "https://forms.zoho.com" }).apply()

    fun isDateBannerSent(dateStr: String): Boolean {
        val set = sp.getStringSet("sent_banner_dates", emptySet()) ?: emptySet()
        return dateStr in set
    }

    fun markDateBannerSent(dateStr: String) {
        val current = (sp.getStringSet("sent_banner_dates", emptySet()) ?: emptySet()).toMutableSet()
        current.add(dateStr)
        sp.edit().putStringSet("sent_banner_dates", current).apply()
    }

    val isConnected: Boolean
        get() = refreshToken.isNotBlank() || accessToken.isNotBlank()

    fun clearAuth() {
        sp.edit()
            .remove("access_token")
            .remove("refresh_token")
            .remove("token_expires_at")
            .apply()
    }
}
