package com.netsense.rci.ml

enum class SamplingMode {
    NORMAL,
    WATCH,
    BURST,
    RECOVERY,
    BATTERY_SAVER,
}

/**
 * Local adaptive sampling policy decision.
 * Rule-based baseline omits confidence (only calibrated ML models should emit confidence).
 */
data class SamplingDecision(
    val mode: SamplingMode,
    val nextSamplingIntervalSeconds: Int,
    val reason: String,
    val allowActiveTests: Boolean,
)

data class SamplerConfig(
    val normalIntervalSeconds: Int = 300,
    val watchIntervalSeconds: Int = 60,
    val burstIntervalSeconds: Int = 15,
    val recoveryIntervalSeconds: Int = 120,
    val batterySaverIntervalSeconds: Int = 900,
    val maxBurstDurationSeconds: Int = 120,
    val maxSamplesPerHour: Int = 60,
    val lowBatteryThresholdPct: Int = 20,
)
