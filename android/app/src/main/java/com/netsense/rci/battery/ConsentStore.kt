package com.netsense.rci.battery

import android.content.Context

interface ConsentKeyValueStore {
    fun getBoolean(key: String, defaultValue: Boolean): Boolean
    fun putBoolean(key: String, value: Boolean)
    fun getFloat(key: String, defaultValue: Float): Float
    fun putFloat(key: String, value: Float)
}

class SharedPreferencesConsentStorage(context: Context) : ConsentKeyValueStore {
    private val prefs = context.getSharedPreferences("netsense_consent_prefs", Context.MODE_PRIVATE)

    override fun getBoolean(key: String, defaultValue: Boolean): Boolean =
        prefs.getBoolean(key, defaultValue)

    override fun putBoolean(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
    }

    override fun getFloat(key: String, defaultValue: Float): Float =
        prefs.getFloat(key, defaultValue)

    override fun putFloat(key: String, value: Float) {
        prefs.edit().putFloat(key, value).apply()
    }
}

/**
 * Persists user consent, pause state, active-test opt-in, and data cap across restarts.
 */
class ConsentStore(private val storage: ConsentKeyValueStore) {
    fun load(): ConsentAndDataCapConfig = ConsentAndDataCapConfig(
        monitoringConsented = storage.getBoolean(KEY_MONITORING_CONSENTED, false),
        activeTestsOptIn = storage.getBoolean(KEY_ACTIVE_TESTS_OPT_IN, false),
        dailyActiveDataCapMb = storage.getFloat(KEY_DAILY_CAP_MB, 10.0f).toDouble(),
    )

    fun isPaused(): Boolean = storage.getBoolean(KEY_PAUSED, false)

    fun saveConsent(
        monitoringConsented: Boolean,
        activeTestsOptIn: Boolean,
        dailyActiveDataCapMb: Double,
        paused: Boolean = false,
    ) {
        storage.putBoolean(KEY_MONITORING_CONSENTED, monitoringConsented)
        storage.putBoolean(KEY_ACTIVE_TESTS_OPT_IN, activeTestsOptIn)
        storage.putFloat(KEY_DAILY_CAP_MB, dailyActiveDataCapMb.toFloat())
        storage.putBoolean(KEY_PAUSED, paused)
    }

    fun setPaused(paused: Boolean) {
        storage.putBoolean(KEY_PAUSED, paused)
    }

    fun withdrawConsent() {
        saveConsent(
            monitoringConsented = false,
            activeTestsOptIn = false,
            dailyActiveDataCapMb = 10.0,
            paused = true,
        )
    }

    companion object {
        private const val KEY_MONITORING_CONSENTED = "monitoring_consented"
        private const val KEY_ACTIVE_TESTS_OPT_IN = "active_tests_opt_in"
        private const val KEY_DAILY_CAP_MB = "daily_active_data_cap_mb"
        private const val KEY_PAUSED = "monitoring_paused"
    }
}
