package com.netsense.rci.telemetry

import com.netsense.rci.battery.BatterySnapshot
import com.netsense.rci.battery.ConsentStore
import com.netsense.rci.battery.FakeQueueSink
import com.netsense.rci.battery.InMemoryConsentStorage
import com.netsense.rci.ml.AdaptiveSampler
import com.netsense.rci.privacy.SessionRotator
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

class DataQualityAndDebounceTest {
    @Test
    fun skipsSignalSampleWhenAllSignalMetricsAreNull() = runBlocking {
        val storage = InMemoryConsentStorage()
        val consent = ConsentStore(storage).apply { saveConsent(true, false, 10.0, paused = false) }
        val queue = FakeQueueSink()
        val collector = TelemetryCollector(
            consentStore = consent,
            sessionRotator = SessionRotator(Duration.ofMinutes(60), storage),
            adaptiveSampler = AdaptiveSampler(),
            queue = queue,
            clock = { Instant.parse("2026-10-03T10:00:00Z") },
        )
        val noSignalRadio = RadioMeasurement(
            signalDbm = null,
            rsrp = null,
            rssi = null,
            sinr = null,
            isRadioIntentionallyDisabled = false,
        )
        val battery = BatterySnapshot(80, isCharging = false, isPowerSaveMode = false)

        val dropped = collector.collectObservation(true, 26.8467, 80.9462, "4g", noSignalRadio, battery, "signal_sample")
        assertNull(dropped)
        assertEquals(1, collector.skippedNoSignalCount)
        assertTrue(queue.items.isEmpty())

        // Valid metric emits normally
        val validRadio = RadioMeasurement(-95.0, -95, -85, 8, false)
        val emitted = collector.collectObservation(true, 26.8467, 80.9462, "4g", validRadio, battery, "signal_sample")
        assertNotNull(emitted)
        assertEquals(1, queue.items.size)
    }

    @Test
    fun dropDebouncerCoalescesRapidDropFlapsWithinWindow() = runBlocking {
        val storage = InMemoryConsentStorage()
        val consent = ConsentStore(storage).apply { saveConsent(true, false, 10.0, paused = false) }
        val queue = FakeQueueSink()
        var now = Instant.parse("2026-10-03T10:00:00Z")
        val sampler = AdaptiveSampler()
        val collector = TelemetryCollector(consent, SessionRotator(Duration.ofMinutes(60), storage, { now }), sampler, queue, { now })

        val loc = object : LocationSource {
            override suspend fun currentFix(): LocationFix = LocationFix(26.8467, 80.9462)
        }
        val radio = object : RadioSource {
            override fun currentMeasurement() = RadioMeasurement(-110.0, -110, -100, -2, false)
            override fun currentTransportType() = "unknown"
            override fun register(listener: RadioEventListener) {}
            override fun unregister() {}
        }
        val battery = object : BatterySource {
            override fun currentSnapshot() = BatterySnapshot(80, false, false)
        }
        val loop = CollectionLoop(consent, collector, sampler, loc, radio, battery, { true }, { now }, dropDebounceMs = 10_000L)
        loop.start(object : RadioEventListener {
            override fun onSignalChanged() {}
            override fun onNetworkTransition() {}
            override fun onServiceLost(isNoService: Boolean) {}
        })

        // First drop emits
        assertNotNull(loop.onPriorityEvent("no_service"))
        // Flap 3s later is debounced
        now = now.plusSeconds(3)
        assertNull(loop.onPriorityEvent("network_loss"))
        // Drop 12s later emits
        now = now.plusSeconds(12)
        assertNotNull(loop.onPriorityEvent("no_service"))
    }
}
