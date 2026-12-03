package com.netsense.rci.privacy

import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * Floors observation timestamps to 15-minute UTC boundaries (yyyy-MM-ddTHH:(00|15|30|45):00Z).
 */
object TimeBucket {
    private val FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'").withZone(ZoneOffset.UTC)

    fun floorTo15MinutesUtc(instant: Instant = Instant.now()): String {
        val utc = instant.atOffset(ZoneOffset.UTC)
        val flooredMinute = (utc.minute / 15) * 15
        val floored = utc.withMinute(flooredMinute).withSecond(0).withNano(0)
        return FORMATTER.format(floored.toInstant())
    }
}
