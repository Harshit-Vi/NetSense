package com.netsense.rci.telemetry

import com.netsense.rci.battery.BatterySnapshot
import com.netsense.rci.battery.ConsentStore
import com.netsense.rci.battery.FakeQueueSink
import com.netsense.rci.battery.InMemoryConsentStorage
import com.netsense.rci.ml.AdaptiveSampler
import com.netsense.rci.ml.SamplerConfig
import com.netsense.rci.ml.SamplingMode
import com.netsense.rci.privacy.SessionRotator
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

class CollectionLoopAndBaselineTest {
    private class FakeLocationSource(var fix: LocationFix? = LocationFix(26.8467, 80.9462)) : LocationSource {
        override suspend fun currentFix(): LocationFix? = fix
    }

    private class FakeRadioSource(
        var measurement: RadioMeasurement = RadioMeasurement(-85.0, -85, -80, 12, false),
        var transport: String = "4g",
    ) : RadioSource {
        var registerCalls = 0
        var unregisterCalls = 0
        override fun currentMeasurement(): RadioMeasurement = measurement
        override fun currentTransportType(): String = transport
        override fun register(listener: RadioEventListener) {
            registerCalls += 1
        }
        override fun unregister() {
            unregisterCalls += 1
        }
    }

    private class FakeBatterySource(
        var snapshot: BatterySnapshot = BatterySnapshot(80, isCharging = false, isPowerSaveMode = false),
    ) : BatterySource {
        override fun currentSnapshot(): BatterySnapshot = snapshot
    }

    private val noopListener = object : RadioEventListener {
        override fun onSignalChanged() {}
        override fun onNetworkTransition() {}
        override fun onServiceLost(isNoService: Boolean) {}
    }

    @Test
    fun emitsNothingWhenUnconsentedPausedNoPermissionOrNullLocation() = runBlocking {
        val storage = InMemoryConsentStorage()
        val consent = ConsentStore(storage)
        val queue = FakeQueueSink()
        val sampler = AdaptiveSampler()
        val loc = FakeLocationSource()
        val radio = FakeRadioSource()
        val battery = FakeBatterySource()
        var precise = true
        var now = Instant.parse("2026-10-03T10:00:00Z")

        val collector = TelemetryCollector(consent, SessionRotator(Duration.ofMinutes(60), storage, { now }), sampler, queue, { now })
        val loop = CollectionLoop(consent, collector, sampler, loc, radio, battery, { precise }, { now })

        // Unconsented: start refused and tick emits nothing
        assertFalse(loop.start(noopListener))
        assertNull(loop.tick())

        // Consented but no precise location
        consent.saveConsent(true, false, 10.0, paused = false)
        precise = false
        assertFalse(loop.start(noopListener))
        assertNull(loop.tick())

        // Precise location granted, but location fix null
        precise = true
        assertTrue(loop.start(noopListener))
        assertFalse(loop.start(noopListener)) // idempotent start
        assertEquals(1, radio.registerCalls)
        loc.fix = null
        assertNull(loop.tick())
        assertTrue(queue.items.isEmpty())

        // Valid fix -> emits sanitized JSON without raw coordinates; consent flip stops within 1 tick
        loc.fix = LocationFix(26.8467, 80.9462)
        now = now.plusSeconds(310)
        val ev = loop.tick()
        assertNotNull(ev)
        val json = queue.items.single().payloadJson
        assertFalse(json.contains("26.8467"))
        assertFalse(json.contains("80.9462"))
        assertFalse(json.contains("latitude"))
        assertFalse(json.contains("longitude"))

        consent.setPaused(true)
        now = now.plusSeconds(310)
        assertNull(loop.tick())
        assertFalse(loop.isRunning())
        assertEquals(1, radio.unregisterCalls)
    }

    @Test
    fun consumesSamplerModesResetsHourlyQuotaAndCapturesPriorityEvents() = runBlocking {
        val storage = InMemoryConsentStorage()
        val consent = ConsentStore(storage).apply { saveConsent(true, false, 10.0, paused = false) }
        val queue = FakeQueueSink()
        val sampler = AdaptiveSampler(SamplerConfig(normalIntervalSeconds = 300, burstIntervalSeconds = 15, batterySaverIntervalSeconds = 900))
        val loc = FakeLocationSource()
        val radio = FakeRadioSource()
        val battery = FakeBatterySource()
        var now = Instant.parse("2026-10-03T10:00:00Z")

        val collector = TelemetryCollector(consent, SessionRotator(Duration.ofMinutes(60), storage, { now }), sampler, queue, { now })
        val loop = CollectionLoop(consent, collector, sampler, loc, radio, battery, { true }, { now }, maxPriorityEventsPerHour = 2)
        assertTrue(loop.start(noopListener))

        // Normal sample
        assertNotNull(loop.tick())
        assertEquals(SamplingMode.NORMAL, loop.lastDecision?.mode)
        assertEquals(300, loop.nextIntervalSeconds())

        // Throttled before 300s, yet priority event bypasses interval within hourly cap
        now = now.plusSeconds(10)
        assertNull(loop.tick())
        assertNotNull(loop.onPriorityEvent("no_service"))
        assertEquals(SamplingMode.BURST, loop.lastDecision?.mode)
        assertEquals(15, loop.nextIntervalSeconds())
        assertNotNull(loop.onPriorityEvent("network_transition"))
        // 3rd priority event in same hour hits bounded priority cap
        assertNull(loop.onPriorityEvent("network_loss"))

        // Low battery switches to BATTERY_SAVER (900s)
        battery.snapshot = BatterySnapshot(10, isCharging = false, isPowerSaveMode = false)
        now = now.plusSeconds(20)
        assertNotNull(loop.tick())
        assertEquals(SamplingMode.BATTERY_SAVER, loop.lastDecision?.mode)
        assertEquals(900, loop.nextIntervalSeconds())

        // UTC hour rollover resets hourly priority & sampler quota
        now = Instant.parse("2026-10-03T11:00:00Z")
        assertNotNull(loop.onPriorityEvent("network_loss"))
    }

    @Test
    fun adaptiveVsFixedRateBaselineSimulatedComparisonIsReproducible() = runBlocking {
        data class ScenarioResult(
            val adaptiveOps: Int,
            val fixedOps: Int,
            val adaptiveWakeups: Int,
            val fixedWakeups: Int,
            val adaptiveCaptured: Int,
            val fixedCaptured: Int,
            val adaptiveBytes: Long,
            val fixedBytes: Long,
        )

        suspend fun runScenario(
            strategy: SamplingStrategy,
            durationSec: Int,
            batteryFn: (Int) -> BatterySnapshot,
            radioFn: (Int) -> RadioMeasurement,
            priorityAtSec: Map<Int, String> = emptyMap(),
        ): CollectionLoop {
            val storage = InMemoryConsentStorage()
            val consent = ConsentStore(storage).apply { saveConsent(true, false, 10.0, paused = false) }
            val queue = FakeQueueSink()
            val sampler = AdaptiveSampler()
            val loc = FakeLocationSource()
            val radio = FakeRadioSource()
            val battery = FakeBatterySource()
            var now = Instant.parse("2026-10-03T10:00:00Z")
            val collector = TelemetryCollector(consent, SessionRotator(Duration.ofMinutes(60), storage, { now }), sampler, queue, { now })
            val loop = CollectionLoop(
                consentStore = consent,
                collector = collector,
                adaptiveSampler = sampler,
                locationSource = loc,
                radioSource = radio,
                batterySource = battery,
                hasPreciseLocation = { true },
                clock = { now },
                strategy = strategy,
                fixedIntervalSeconds = 60,
            )
            loop.start(noopListener)
            for (t in 0..durationSec step 15) {
                now = Instant.parse("2026-10-03T10:00:00Z").plusSeconds(t.toLong())
                battery.snapshot = batteryFn(t)
                radio.measurement = radioFn(t)
                loop.tick()
                priorityAtSec[t]?.let { loop.onPriorityEvent(it) }
            }
            loop.stop()
            return loop
        }

        // 1. Low battery / power save: adaptive (900s) uses fewer simulated ops & wakeups than fixed 60s
        val adaptiveLowBat = runScenario(
            SamplingStrategy.ADAPTIVE,
            1800,
            { BatterySnapshot(12, isCharging = false, isPowerSaveMode = true) },
            { RadioMeasurement(-90.0, -90, -85, 8, false) },
        )
        val fixedLowBat = runScenario(
            SamplingStrategy.FIXED_INTERVAL,
            1800,
            { BatterySnapshot(12, isCharging = false, isPowerSaveMode = true) },
            { RadioMeasurement(-90.0, -90, -85, 8, false) },
        )
        val lowBat = ScenarioResult(
            adaptiveLowBat.samplingOpCount,
            fixedLowBat.samplingOpCount,
            adaptiveLowBat.wakeupCount,
            fixedLowBat.wakeupCount,
            adaptiveLowBat.capturedEventsCount,
            fixedLowBat.capturedEventsCount,
            adaptiveLowBat.bytesQueued,
            fixedLowBat.bytesQueued,
        )
        assertTrue(lowBat.adaptiveOps < lowBat.fixedOps)
        assertTrue(lowBat.adaptiveWakeups < lowBat.fixedWakeups)
        assertTrue(lowBat.adaptiveBytes < lowBat.fixedBytes)

        // 2. Stable network: adaptive (300s) uses fewer ops than fixed 60s
        val adaptiveStable = runScenario(
            SamplingStrategy.ADAPTIVE,
            1800,
            { BatterySnapshot(85, isCharging = false, isPowerSaveMode = false) },
            { RadioMeasurement(-82.0, -82, -75, 14, false) },
        )
        val fixedStable = runScenario(
            SamplingStrategy.FIXED_INTERVAL,
            1800,
            { BatterySnapshot(85, isCharging = false, isPowerSaveMode = false) },
            { RadioMeasurement(-82.0, -82, -75, 14, false) },
        )
        assertTrue(adaptiveStable.samplingOpCount < fixedStable.samplingOpCount)

        // 3. Degradation burst: adaptive captures burst samples + priority failure events
        val adaptiveBurst = runScenario(
            SamplingStrategy.ADAPTIVE,
            300,
            { BatterySnapshot(80, isCharging = true, isPowerSaveMode = false) },
            { t -> if (t >= 60) RadioMeasurement(-118.0, -118, -110, -5, false) else RadioMeasurement(-82.0, -82, -75, 14, false) },
            priorityAtSec = mapOf(60 to "network_loss", 120 to "network_transition"),
        )
        assertTrue(adaptiveBurst.capturedEventsCount >= 3)
    }
}
