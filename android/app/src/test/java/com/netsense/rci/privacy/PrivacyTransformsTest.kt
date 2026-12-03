package com.netsense.rci.privacy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

class PrivacyTransformsTest {
    @Test
    fun geohashProduces7CharBase32CellId() {
        val cell = Geohash.encode(26.8467, 80.9462)
        assertEquals(7, cell.length)
        assertTrue(Regex("^[0-9b-hjkmnp-z]{7}$").matches(cell))
    }

    @Test
    fun timeBucketFloorsTo15MinuteUtcBoundary() {
        val bucket = TimeBucket.floorTo15MinutesUtc(Instant.parse("2026-10-03T10:14:52Z"))
        assertEquals("2026-10-03T10:00:00Z", bucket)
    }

    @Test
    fun sessionRotatorRotatesAfterInterval() {
        var now = Instant.parse("2026-10-03T10:00:00Z")
        val rotator = SessionRotator(Duration.ofMinutes(60), clock = { now })

        val first = rotator.currentSessionId()
        now = Instant.parse("2026-10-03T10:30:00Z")
        assertEquals(first, rotator.currentSessionId())

        now = Instant.parse("2026-10-03T11:05:00Z")
        val second = rotator.currentSessionId()
        assertNotEquals(first, second)
        assertTrue(Regex("^[A-Za-z0-9_-]{8,64}$").matches(second))
    }
}
