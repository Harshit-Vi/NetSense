package com.netsense.rci.settings

import android.content.Context
import android.content.SharedPreferences

interface PreferencesStorage {
    fun getBoolean(key: String, default: Boolean): Boolean
    fun putBoolean(key: String, value: Boolean)
    fun getLong(key: String, default: Long): Long
    fun putLong(key: String, value: Long)
}

class AndroidPreferencesStorage(context: Context) : PreferencesStorage {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("netsense_settings", Context.MODE_PRIVATE)

    override fun getBoolean(key: String, default: Boolean): Boolean = prefs.getBoolean(key, default)
    override fun putBoolean(key: String, value: Boolean) { prefs.edit().putBoolean(key, value).apply() }
    override fun getLong(key: String, default: Long): Long = prefs.getLong(key, default)
    override fun putLong(key: String, value: Long) { prefs.edit().putLong(key, value).apply() }
}

data class UserSettings(
    val uploadWifiOnly: Boolean = false,
    val uploadChargingOnly: Boolean = false,
    val lowDataMode: Boolean = false,
    val lastManualSyncEpochMs: Long = 0L
)

class SettingsStore(
    private val storage: PreferencesStorage,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    fun load(): UserSettings = UserSettings(
        uploadWifiOnly = storage.getBoolean(KEY_WIFI_ONLY, false),
        uploadChargingOnly = storage.getBoolean(KEY_CHARGING_ONLY, false),
        lowDataMode = storage.getBoolean(KEY_LOW_DATA, false),
        lastManualSyncEpochMs = storage.getLong(KEY_LAST_SYNC_MS, 0L)
    )

    fun setUploadWifiOnly(enabled: Boolean) {
        storage.putBoolean(KEY_WIFI_ONLY, enabled)
    }

    fun setUploadChargingOnly(enabled: Boolean) {
        storage.putBoolean(KEY_CHARGING_ONLY, enabled)
    }

    fun setLowDataMode(enabled: Boolean) {
        storage.putBoolean(KEY_LOW_DATA, enabled)
    }

    fun canTriggerManualSync(): Boolean {
        val last = storage.getLong(KEY_LAST_SYNC_MS, 0L)
        return (clockMs() - last) >= MANUAL_SYNC_COOLDOWN_MS
    }

    fun remainingCooldownSeconds(): Long {
        val elapsed = clockMs() - storage.getLong(KEY_LAST_SYNC_MS, 0L)
        val remaining = MANUAL_SYNC_COOLDOWN_MS - elapsed
        return if (remaining <= 0L) 0L else (remaining + 999L) / 1000L
    }

    fun recordManualSyncAttempt(): Boolean {
        if (!canTriggerManualSync()) return false
        storage.putLong(KEY_LAST_SYNC_MS, clockMs())
        return true
    }

    companion object {
        const val MANUAL_SYNC_COOLDOWN_MS: Long = 60_000L
        private const val KEY_WIFI_ONLY = "upload_wifi_only"
        private const val KEY_CHARGING_ONLY = "upload_charging_only"
        private const val KEY_LOW_DATA = "low_data_mode"
        private const val KEY_LAST_SYNC_MS = "last_manual_sync_epoch_ms"
    }
}
