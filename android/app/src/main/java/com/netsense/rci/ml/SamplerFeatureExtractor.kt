package com.netsense.rci.ml

data class RadioSampleSnapshot(
    val rsrpDbm: Int?,
    val sinrDb: Int?,
    val networkType: String,
    val isFailureEvent: Boolean,
    val isTransitionEvent: Boolean,
)

data class SamplerFeatures(
    val rsrpDropDb: Int,
    val sinrDropDb: Int,
    val recentFailures: Int,
    val recentTransitions: Int,
    val batteryPct: Int,
    val isCharging: Boolean,
    val isPowerSaveMode: Boolean,
)

/**
 * Extracts bounded local window features for the adaptive sampler.
 * Uses only local radio & battery state; never sends raw coordinates or device IDs.
 */
object SamplerFeatureExtractor {
    fun extract(
        window: List<RadioSampleSnapshot>,
        batteryPct: Int,
        isCharging: Boolean,
        isPowerSaveMode: Boolean,
    ): SamplerFeatures {
        val rsrps = window.mapNotNull { it.rsrpDbm }
        val sinrs = window.mapNotNull { it.sinrDb }
        val rsrpDrop = if (rsrps.size >= 2) (rsrps.first() - rsrps.last()).coerceAtLeast(0) else 0
        val sinrDrop = if (sinrs.size >= 2) (sinrs.first() - sinrs.last()).coerceAtLeast(0) else 0

        return SamplerFeatures(
            rsrpDropDb = rsrpDrop,
            sinrDropDb = sinrDrop,
            recentFailures = window.count { it.isFailureEvent },
            recentTransitions = window.count { it.isTransitionEvent },
            batteryPct = batteryPct.coerceIn(0, 100),
            isCharging = isCharging,
            isPowerSaveMode = isPowerSaveMode,
        )
    }
}
