package com.netsense.rci.ui

import com.netsense.rci.map.ConnectivityCellSummary
import com.netsense.rci.map.ConnectivityLevel
import com.netsense.rci.map.EvidenceStrength
import com.netsense.rci.settings.PreferencesStorage
import com.netsense.rci.settings.SettingsStore
import com.netsense.rci.storage.QueuedTelemetryEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private class InMemoryPreferencesStorage : PreferencesStorage {
    private val booleans = mutableMapOf<String, Boolean>()
    private val longs = mutableMapOf<String, Long>()
    override fun getBoolean(key: String, default: Boolean): Boolean = booleans[key] ?: default
    override fun putBoolean(key: String, value: Boolean) { booleans[key] = value }
    override fun getLong(key: String, default: Long): Long = longs[key] ?: default
    override fun putLong(key: String, value: Long) { longs[key] = value }
}

class InsightsSettingsAndShareTest {

    @Test
    fun settingsStorePersistsTogglesAndRateLimitsManualSync() {
        var nowMs = 100_000L
        val backing = InMemoryPreferencesStorage()
        val store = SettingsStore(backing, clockMs = { nowMs })

        // OD-2: Wi-Fi-only defaults to false on first install so rural mobile-data uploads work.
        assertFalse(store.load().uploadWifiOnly)
        store.setUploadWifiOnly(true)
        assertTrue(SettingsStore(backing, clockMs = { nowMs }).load().uploadWifiOnly)
        store.setUploadWifiOnly(false)
        store.setUploadChargingOnly(true)
        store.setLowDataMode(true)

        val updated = store.load()
        assertFalse(updated.uploadWifiOnly)
        assertTrue(updated.uploadChargingOnly)
        assertTrue(updated.lowDataMode)

        assertTrue(store.recordManualSyncAttempt())
        assertFalse(store.recordManualSyncAttempt())
        assertTrue(store.remainingCooldownSeconds() > 0L)

        nowMs += SettingsStore.MANUAL_SYNC_COOLDOWN_MS + 1L
        assertTrue(store.recordManualSyncAttempt())
    }

    @Test
    fun inspectorDecodesAndExportsQueuedEvents() {
        val entity = QueuedTelemetryEntity(
            eventId = "ev-1234",
            payloadJson = """{"event_id":"ev-1234","event_type":"signal_sample","cell_id":"tu9k29q","time_bucket":"2026-12-05T10:00:00Z","network_type":"4g","rsrp_dbm":-95}""",
            createdAtEpochMs = 1000L,
            attemptCount = 1
        )
        val decoded = TelemetryInspectorHelper.decode(entity)
        assertEquals("signal_sample", decoded.eventType)
        assertEquals("tu9k29q", decoded.cellId)
        assertEquals(-95, decoded.rsrpDbm)

        val exported = TelemetryInspectorHelper.exportQueueJson(listOf(entity))
        assertTrue(exported.startsWith("["))
        assertTrue(exported.contains("tu9k29q"))
    }

    @Test
    fun shareSummaryExcludesRawIdentifiersAndIncludesDataAsOfAndCaveats() {
        val cell = ConnectivityCellSummary(
            cellId = "tu9k29q",
            precision = 7,
            networkType = "4g",
            operatorClass = "all",
            level = ConnectivityLevel.STRONG,
            levelReason = "strong_signal",
            evidenceStrength = EvidenceStrength.HIGH,
            observationCount = 24,
            windowCount = 3,
            periodStart = "2026-12-05T08:00:00Z",
            periodEnd = "2026-12-05T10:00:00Z",
            lastWindowEnd = "2026-12-05T10:00:00Z",
            rsrpMedian = -88.0,
            sinrMedian = 15.0,
            dropRatio = 0.0,
            dropRatioLowerBound = 0.0,
            rulesVersion = "conn-rules-v1",
            generatedAt = "2026-12-05T10:01:00Z"
        )
        val text = AreaSummaryShareFormatter.format("tu9k2", listOf(cell), "2026-12-05T10:00:00Z")
        assertTrue(text.contains("2026-12-05T10:00:00Z"))
        assertTrue(text.contains("k>=10"))
        assertTrue(text.contains("conn-rules-v1"))
        assertFalse(text.contains("device_session_id"))
        assertFalse(text.contains("latitude"))
    }
}
