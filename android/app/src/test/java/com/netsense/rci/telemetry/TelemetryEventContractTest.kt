package com.netsense.rci.telemetry

import org.junit.Assert.assertTrue
import org.junit.Test

class TelemetryEventContractTest {
    @Test
    fun validEventSerializesRequiredContractFields() {
        val event = TelemetryEvent(
            eventTimeBucket = "2026-10-03T10:00:00Z",
            coarseCellId = "tv2nz4y",
            eventType = "signal_sample",
            networkType = "4g",
            rsrp = -102,
        )
        val json = event.toJsonObjectString()
        assertTrue(json.contains("\"coarse_cell_id\":\"tv2nz4y\""))
        assertTrue(json.contains("\"rsrp\":-102"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun wifiEventRejectsCellularRsrp() {
        TelemetryEvent(
            eventTimeBucket = "2026-10-03T10:00:00Z",
            coarseCellId = "tv2nz4y",
            eventType = "signal_sample",
            networkType = "wifi",
            rsrp = -95,
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNon15MinuteBoundaryTimestamp() {
        TelemetryEvent(
            eventTimeBucket = "2026-10-03T10:14:52Z",
            coarseCellId = "tv2nz4y",
            eventType = "signal_sample",
            networkType = "4g",
        )
    }
}
