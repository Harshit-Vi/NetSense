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
    val measurementMethod: String = "passive",
    val measurementQuality: String? = null,
)

/**
 * Collects network performance metrics while enforcing opt-in and data-cap limits
 * for active tests. Missing values remain null.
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

    fun passivePlaceholder(): PerformanceMetrics = PerformanceMetrics(
        measurementMethod = "passive",
        measurementQuality = "low",
    )
}
