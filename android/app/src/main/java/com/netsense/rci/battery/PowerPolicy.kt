package com.netsense.rci.battery

/**
 * Enforces user consent, active-test opt-in, and data-cap limits before running active tests.
 */
data class ConsentAndDataCapConfig(
    val monitoringConsented: Boolean = false,
    val activeTestsOptIn: Boolean = false,
    val dailyActiveDataCapMb: Double = 10.0,
    val estimatedMbUsedToday: Double = 0.0,
)

object PowerPolicy {
    fun canCollectPassiveTelemetry(config: ConsentAndDataCapConfig): Boolean =
        config.monitoringConsented

    fun canRunActivePerformanceTest(
        config: ConsentAndDataCapConfig,
        batteryPct: Int,
        isCharging: Boolean,
        isPowerSaveMode: Boolean,
        samplerAllowsActive: Boolean,
    ): Boolean {
        if (!config.monitoringConsented || !config.activeTestsOptIn) return false
        if (!samplerAllowsActive) return false
        if (config.estimatedMbUsedToday >= config.dailyActiveDataCapMb) return false
        if (!isCharging && (isPowerSaveMode || batteryPct <= 25)) return false
        return true
    }
}
