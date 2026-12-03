package com.netsense.rci.telemetry

import com.netsense.rci.battery.BatterySnapshot
import com.netsense.rci.battery.ConsentStore
import com.netsense.rci.battery.FakeQueueSink
import com.netsense.rci.battery.InMemoryConsentStorage
import com.netsense.rci.ml.AdaptiveSampler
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

class TelemetryCollectorTest {
    @Test
    fun emitsNothingWhenUnconsentedPausedOrMissingPreciseLocation() = runBlocking {
        val storage = InMemoryConsentStorage()
        val consent = ConsentStore(storage)
        val queue = FakeQueueSink()
        val collector = TelemetryCollector(
            consentStore = consent,
            sessionRotator = SessionRotator(Duration.ofMinutes(60), storage),
            adaptiveSampler = AdaptiveSampler(),
            queue = queue,
            clock = { Instant.parse("2026-10-03T10:14:52Z") },
        )
        val radio = RadioMeasurement(-95.0, -95, -85, 8, false)
        val battery = BatterySnapshot(80, isCharging = false, isPowerSaveMode = false)

        // Unconsented
        assertNull(collector.collectObservation(true, 26.8467, 80.9462, "4g", radio, battery))
        assertTrue(queue.items.isEmpty())

        // Consented but missing precise location (D-8)
        consent.saveConsent(true, false, 10.0, paused = false)
        assertNull(collector.collectObservation(false, 26.8467, 80.9462, "4g", radio, battery))
        assertTrue(queue.items.isEmpty())

        // Consented + precise location -> collects sanitized event with no raw coordinates
        val event = collector.collectObservation(true, 26.8467, 80.9462, "4g", radio, battery)
        assertNotNull(event)
        assertEquals("2026-10-03T10:00:00Z", event!!.eventTimeBucket)
        assertEquals(7, event.coarseCellId.length)
        val json = queue.items.single().payloadJson
        assertFalse(json.contains("26.8467"))
        assertFalse(json.contains("80.9462"))
        assertFalse(json.contains("latitude"))
        assertFalse(json.contains("longitude"))
    }
}
