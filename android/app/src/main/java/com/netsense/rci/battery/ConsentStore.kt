package com.netsense.rci.battery

import android.content.Context

interface ConsentKeyValueStore {
    fun getBoolean(key: String, defaultValue: Boolean): Boolean
    fun putBooleanSync(key: String, value: Boolean)
    fun getFloat(key: String, defaultValue: Float): Float
    fun putFloatSync(key: String, value: Float)
    fun getString(key: String, defaultValue: String?): String?
    fun putStringSync(key: String, value: String?)
    fun getLong(key: String, defaultValue: Long): Long
    fun putLongSync(key: String, value: Long)
}

class SharedPreferencesConsentStorage(context: Context) : ConsentKeyValueStore {
    private val prefs = context.getSharedPreferences("netsense_consent_prefs", Context.MODE_PRIVATE)

    override fun getBoolean(key: String, defaultValue: Boolean): Boolean =
        prefs.getBoolean(key, defaultValue)

    override fun putBooleanSync(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).commit()
    }

    override fun getFloat(key: String, defaultValue: Float): Float =
        prefs.getFloat(key, defaultValue)

    override fun putFloatSync(key: String, value: Float) {
        prefs.edit().putFloat(key, value).commit()
    }

    override fun getString(key: String, defaultValue: String?): String? =
        prefs.getString(key, defaultValue)

    override fun putStringSync(key: String, value: String?) {
        prefs.edit().putString(key, value).commit()
    }

    override fun getLong(key: String, defaultValue: Long): Long =
        prefs.getLong(key, defaultValue)

    override fun putLongSync(key: String, value: Long) {
        prefs.edit().putLong(key, value).commit()
    }
}

/**
 * Persists user consent and pause state synchronously across restarts.
 */
class ConsentStore(private val storage: ConsentKeyValueStore) {
    fun load(): ConsentAndDataCapConfig = ConsentAndDataCapConfig(
        monitoringConsented = storage.getBoolean(KEY_MONITORING_CONSENTED, false),
        activeTestsOptIn = storage.getBoolean(KEY_ACTIVE_TESTS_OPT_IN, false),
        dailyActiveDataCapMb = storage.getFloat(KEY_DAILY_CAP_MB, 10.0f).toDouble(),
    )

    fun isPaused(): Boolean = storage.getBoolean(KEY_PAUSED, false)

    fun isCollectionAllowed(): Boolean =
        storage.getBoolean(KEY_MONITORING_CONSENTED, false) && !isPaused()

    fun saveConsent(
        monitoringConsented: Boolean,
        activeTestsOptIn: Boolean,
        dailyActiveDataCapMb: Double,
        paused: Boolean = false,
    ) {
        storage.putBooleanSync(KEY_MONITORING_CONSENTED, monitoringConsented)
        storage.putBooleanSync(KEY_ACTIVE_TESTS_OPT_IN, activeTestsOptIn)
        storage.putFloatSync(KEY_DAILY_CAP_MB, dailyActiveDataCapMb.toFloat())
        storage.putBooleanSync(KEY_PAUSED, paused)
    }

    fun setPaused(paused: Boolean) {
        storage.putBooleanSync(KEY_PAUSED, paused)
    }

    fun withdrawConsent() {
        saveConsent(
            monitoringConsented = false,
            activeTestsOptIn = false,
            dailyActiveDataCapMb = load().dailyActiveDataCapMb,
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
