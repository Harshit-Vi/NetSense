package com.netsense.rci.telemetry

import com.netsense.rci.battery.ConsentAndDataCapConfig
import com.netsense.rci.battery.PowerPolicy

data class PerformanceMetrics(
    val downloadSpeedMbps: Double? = null,
    val uploadSpeedMbps: Double? = null,
    val latencyMs: Double? = null,
    val packetLossPct: Double? = null,
    val jitterMs: Double? = null,
    val measurementDurationMs: Int? = null,
    val measurementMethod: String? = null,
    val measurementQuality: String? = null,
)

/**
 * Guards optional active performance tests behind explicit consent, battery, and data-cap checks.
 * Missing measurements always remain null (never emits placeholder metrics).
 */
class NetworkMetricsCollector {
    fun shouldRunActiveTest(
        consentConfig: ConsentAndDataCapConfig,
        batteryPct: Int,
        isCharging: Boolean,
        isPowerSaveMode: Boolean,
        samplerAllowsActive: Boolean,
    ): Boolean = PowerPolicy.canRunActivePerformanceTest(
        config = consentConfig,
        batteryPct = batteryPct,
        isCharging = isCharging,
        isPowerSaveMode = isPowerSaveMode,
        samplerAllowsActive = samplerAllowsActive,
    )
}
