package com.netsense.rci.ml

import org.junit.Assert.assertEquals
import org.junit.Test

class AdaptiveSamplerTest {
    @Test
    fun entersBatterySaverWhenPowerSaveOrLowBattery() {
        val sampler = AdaptiveSampler()
        val decision = sampler.evaluate(
            SamplerFeatures(
                rsrpDropDb = 15,
                sinrDropDb = 6,
                recentFailures = 2,
                recentTransitions = 0,
                batteryPct = 15,
                isCharging = false,
                isPowerSaveMode = false,
            )
        )
        assertEquals(SamplingMode.BATTERY_SAVER, decision.mode)
        assertEquals(false, decision.allowActiveTests)
    }

    @Test
    fun boundsBurstDurationAndRecoversWhenStable() {
        val config = SamplerConfig(burstIntervalSeconds = 15, maxBurstDurationSeconds = 30)
        val sampler = AdaptiveSampler(config)
        val degraded = SamplerFeatures(12, 0, 1, 0, 80, false, false)

        assertEquals(SamplingMode.BURST, sampler.evaluate(degraded).mode)
        assertEquals(SamplingMode.BURST, sampler.evaluate(degraded).mode)
        // Burst budget exhausted -> falls back to RECOVERY instead of staying in BURST
        assertEquals(SamplingMode.RECOVERY, sampler.evaluate(degraded).mode)
    }
}
