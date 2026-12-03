package com.netsense.rci.ml

/**
 * Rule-based battery-aware adaptive sampler baseline.
 * Enforces bounded Burst mode duration and a hard hourly sample cap.
 */
class AdaptiveSampler(
    private val config: SamplerConfig = SamplerConfig(),
) {
    private var currentMode: SamplingMode = SamplingMode.NORMAL
    private var burstElapsedSeconds: Int = 0
    private var samplesInCurrentHour: Int = 0

    fun resetHourlyQuota() {
        samplesInCurrentHour = 0
    }

    fun recordSampleCollected() {
        samplesInCurrentHour += 1
    }

    fun evaluate(features: SamplerFeatures): SamplingDecision {
        // 1. Respect system Power Saver or low battery (unless charging)
        if (!features.isCharging &&
            (features.isPowerSaveMode || features.batteryPct <= config.lowBatteryThresholdPct)
        ) {
            currentMode = SamplingMode.BATTERY_SAVER
            burstElapsedSeconds = 0
            return SamplingDecision(
                mode = SamplingMode.BATTERY_SAVER,
                nextSamplingIntervalSeconds = config.batterySaverIntervalSeconds,
                reason = if (features.isPowerSaveMode) "system_power_save_mode" else "low_battery",
                allowActiveTests = false,
            )
        }

        // 2. Enforce hard hourly sample cap to prevent runaway wakeups
        if (samplesInCurrentHour >= config.maxSamplesPerHour) {
            currentMode = SamplingMode.NORMAL
            burstElapsedSeconds = 0
            return SamplingDecision(
                mode = SamplingMode.NORMAL,
                nextSamplingIntervalSeconds = config.normalIntervalSeconds,
                reason = "hourly_sample_cap_reached",
                allowActiveTests = false,
            )
        }

        val suddenDegradation = features.recentFailures >= 1 ||
            features.rsrpDropDb >= 10 ||
            features.recentTransitions >= 2

        val moderateChange = features.rsrpDropDb >= 5 ||
            features.sinrDropDb >= 4 ||
            features.recentTransitions == 1

        return when {
            suddenDegradation && burstElapsedSeconds < config.maxBurstDurationSeconds -> {
                currentMode = SamplingMode.BURST
                burstElapsedSeconds += config.burstIntervalSeconds
                SamplingDecision(
                    mode = SamplingMode.BURST,
                    nextSamplingIntervalSeconds = config.burstIntervalSeconds,
                    reason = "sudden_degradation_or_failure",
                    allowActiveTests = features.isCharging,
                )
            }
            currentMode == SamplingMode.BURST && burstElapsedSeconds >= config.maxBurstDurationSeconds -> {
                currentMode = SamplingMode.RECOVERY
                burstElapsedSeconds = 0
                SamplingDecision(
                    mode = SamplingMode.RECOVERY,
                    nextSamplingIntervalSeconds = config.recoveryIntervalSeconds,
                    reason = "burst_budget_exhausted_recovery",
                    allowActiveTests = false,
                )
            }
            moderateChange -> {
                currentMode = SamplingMode.WATCH
                burstElapsedSeconds = 0
                SamplingDecision(
                    mode = SamplingMode.WATCH,
                    nextSamplingIntervalSeconds = config.watchIntervalSeconds,
                    reason = "repeated_signal_change",
                    allowActiveTests = features.isCharging,
                )
            }
            currentMode == SamplingMode.BURST || currentMode == SamplingMode.WATCH -> {
                currentMode = SamplingMode.RECOVERY
                burstElapsedSeconds = 0
                SamplingDecision(
                    mode = SamplingMode.RECOVERY,
                    nextSamplingIntervalSeconds = config.recoveryIntervalSeconds,
                    reason = "network_stabilizing_recovery",
                    allowActiveTests = false,
                )
            }
            else -> {
                currentMode = SamplingMode.NORMAL
                burstElapsedSeconds = 0
                SamplingDecision(
                    mode = SamplingMode.NORMAL,
                    nextSamplingIntervalSeconds = config.normalIntervalSeconds,
                    reason = "stable_network_conditions",
                    allowActiveTests = features.isCharging,
                )
            }
        }
    }
}
