package com.netsense.rci.battery

import com.netsense.rci.storage.QueuedTelemetryEntity
import com.netsense.rci.storage.TelemetryQueueSink
import com.netsense.rci.telemetry.IngestApi
import com.netsense.rci.telemetry.IngestHttpResponse
import com.netsense.rci.telemetry.TelemetryEvent
import com.netsense.rci.telemetry.UploadCoordinator
import com.netsense.rci.telemetry.UploadOutcome
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class InMemoryConsentStorage : ConsentKeyValueStore {
    private val booleans = mutableMapOf<String, Boolean>()
    private val floats = mutableMapOf<String, Float>()
    private val strings = mutableMapOf<String, String?>()
    private val longs = mutableMapOf<String, Long>()

    override fun getBoolean(key: String, defaultValue: Boolean): Boolean =
        booleans[key] ?: defaultValue

    override fun putBooleanSync(key: String, value: Boolean) {
        booleans[key] = value
    }

    override fun getFloat(key: String, defaultValue: Float): Float =
        floats[key] ?: defaultValue

    override fun putFloatSync(key: String, value: Float) {
        floats[key] = value
    }

    override fun getString(key: String, defaultValue: String?): String? =
        strings[key] ?: defaultValue

    override fun putStringSync(key: String, value: String?) {
        strings[key] = value
    }

    override fun getLong(key: String, defaultValue: Long): Long =
        longs[key] ?: defaultValue

    override fun putLongSync(key: String, value: Long) {
        longs[key] = value
    }
}

class FakeQueueSink : TelemetryQueueSink {
    val items = mutableListOf<QueuedTelemetryEntity>()
    var clearedCount = 0

    override suspend fun enqueue(
        event: TelemetryEvent,
        consentStore: ConsentStore?,
        nowEpochMs: Long,
    ): Boolean {
        if (consentStore != null && !consentStore.isCollectionAllowed()) return false
        if (items.any { it.eventId == event.eventId }) return true
        items.add(QueuedTelemetryEntity(event.eventId, event.toJsonObjectString(), nowEpochMs, 0))
        return true
    }

    override suspend fun dequeueBatch(limit: Int): List<QueuedTelemetryEntity> =
        items.take(limit)

    override suspend fun ackUploaded(eventIds: List<String>) {
        items.removeAll { it.eventId in eventIds }
    }

    override suspend fun recordAttemptAndDropExhausted(eventIds: List<String>, maxAttempts: Int) {
        for (i in items.indices) {
            if (items[i].eventId in eventIds) {
                items[i] = items[i].copy(attemptCount = items[i].attemptCount + 1)
            }
        }
        items.removeAll { it.attemptCount >= maxAttempts }
    }

    override suspend fun purgeExpired(nowEpochMs: Long): Int = 0

    override suspend fun clearAllUserRequested() {
        items.clear()
        clearedCount += 1
    }
}

class ConsentAndUploaderTest {
    @Test
    fun consentStoreDefaultsOffAndPersistsAcrossRestarts() {
        val backing = InMemoryConsentStorage()
        val store1 = ConsentStore(backing)
        assertFalse(store1.load().monitoringConsented)

        store1.saveConsent(monitoringConsented = true, activeTestsOptIn = false, dailyActiveDataCapMb = 15.0)
        val store2 = ConsentStore(backing)
        assertTrue(store2.load().monitoringConsented)
        assertEquals(15.0, store2.load().dailyActiveDataCapMb, 0.01)

        store2.withdrawConsent()
        val store3 = ConsentStore(backing)
        assertFalse(store3.load().monitoringConsented)
        assertTrue(store3.isPaused())
    }

    @Test
    fun uploadCoordinatorHandlesConfigErrorRetryAfterPartialRejectedAndAttemptDrop() = runBlocking {
        val storage = InMemoryConsentStorage()
        val consent = ConsentStore(storage)
        val queue = FakeQueueSink()

        val e1 = TelemetryEvent(
            eventTimeBucket = "2026-10-03T10:00:00Z",
            coarseCellId = "tv2nz4y",
            eventType = "signal_sample",
            networkType = "4g",
        )
        val e2 = TelemetryEvent(
            eventTimeBucket = "2026-10-03T10:15:00Z",
            coarseCellId = "tv2nz4y",
            eventType = "signal_sample",
            networkType = "4g",
        )

        // Unconsented clears queue
        queue.items.add(QueuedTelemetryEntity(e1.eventId, e1.toJsonObjectString(), 1000L, 0))
        val unconsentedCoord = UploadCoordinator(
            ingestApi = object : IngestApi {
                override fun postBatch(endpoint: String, anonKey: String, jsonBody: String) =
                    IngestHttpResponse(200)
            },
            queue = queue,
            consentStore = consent,
        )
        assertEquals(UploadOutcome.SKIPPED_UNCONSENTED, unconsentedCoord.uploadPendingBatch("https://x", "k").outcome)
        assertTrue(queue.items.isEmpty())

        // Consented but blank endpoint -> NOT_CONFIGURED
        consent.saveConsent(true, false, 10.0, paused = false)
        assertEquals(UploadOutcome.NOT_CONFIGURED, unconsentedCoord.uploadPendingBatch("", "").outcome)

        // 401 -> CONFIG_ERROR
        queue.enqueue(e1, consent, 1000L)
        val authFailCoord = UploadCoordinator(
            ingestApi = object : IngestApi {
                override fun postBatch(endpoint: String, anonKey: String, jsonBody: String) =
                    IngestHttpResponse(401)
            },
            queue = queue,
            consentStore = consent,
        )
        assertEquals(UploadOutcome.CONFIG_ERROR, authFailCoord.uploadPendingBatch("https://x", "k").outcome)

        // 429 with Retry-After: 45 -> TRANSIENT_RETRY with jittered delay in 46..50
        val rateLimitCoord = UploadCoordinator(
            ingestApi = object : IngestApi {
                override fun postBatch(endpoint: String, anonKey: String, jsonBody: String) =
                    IngestHttpResponse(429, retryAfterSeconds = 45L)
            },
            queue = queue,
            consentStore = consent,
            random = Random(42),
            maxAttempts = 2,
        )
        val rlRes = rateLimitCoord.uploadPendingBatch("https://x", "k")
        assertEquals(UploadOutcome.TRANSIENT_RETRY, rlRes.outcome)
        assertTrue(rlRes.backoffDelaySeconds in 46L..50L)

        // Second failure reaches maxAttempts=2 -> drops item
        rateLimitCoord.uploadPendingBatch("https://x", "k")
        assertTrue(queue.items.isEmpty())

        // 200 with partial rejected[]
        queue.enqueue(e1, consent, 1000L)
        queue.enqueue(e2, consent, 1001L)
        val partialCoord = UploadCoordinator(
            ingestApi = object : IngestApi {
                override fun postBatch(endpoint: String, anonKey: String, jsonBody: String) =
                    IngestHttpResponse(
                        200,
                        body = """{"accepted_count":1,"duplicate_count":0,"rejected_count":1,"rejected":[{"index":1,"reason":"bad"}]}""",
                    )
            },
            queue = queue,
            consentStore = consent,
        )
        val okRes = partialCoord.uploadPendingBatch("https://x", "k")
        assertEquals(UploadOutcome.SUCCESS, okRes.outcome)
        assertEquals(1, okRes.acknowledgedCount)
        assertEquals(1, okRes.rejectedDroppedCount)
        assertTrue(queue.items.isEmpty())
    }

    @Test
    fun malformedOrMissingRejectedArrayIn2xxResponseDoesNotAcknowledgeQueue() = runBlocking {
        val storage = InMemoryConsentStorage()
        val consent = ConsentStore(storage)
        consent.saveConsent(true, false, 10.0, paused = false)

        val e1 = TelemetryEvent(
            eventTimeBucket = "2026-10-03T10:00:00Z",
            coarseCellId = "tv2nz4y",
            eventType = "signal_sample",
            networkType = "4g",
        )

        for (badBody in listOf("", "<html>ok</html>", """{"accepted_count":1}""", """{"rejected":"bad"}""")) {
            val queue = FakeQueueSink()
            queue.enqueue(e1, consent, 1000L)
            val coord = UploadCoordinator(
                ingestApi = object : IngestApi {
                    override fun postBatch(endpoint: String, anonKey: String, jsonBody: String) =
                        IngestHttpResponse(200, body = badBody)
                },
                queue = queue,
                consentStore = consent,
                random = Random(1),
                maxAttempts = 3,
            )
            val res = coord.uploadPendingBatch("https://x", "k")
            assertEquals(UploadOutcome.TRANSIENT_RETRY, res.outcome)
            assertEquals("Event must remain queued when 2xx body is malformed: $badBody", 1, queue.items.size)
            assertEquals(1, queue.items.first().attemptCount)
        }
    }

    @Test
    fun uploadConstraintsRespectWifiOnlyAndChargingOnlySettings() {
        val wifiOnly = SamplingScheduler.buildUploadConstraints(wifiOnly = true, chargingOnly = false)
        assertEquals(androidx.work.NetworkType.UNMETERED, wifiOnly.requiredNetworkType)
        assertFalse(wifiOnly.requiresCharging())
        assertTrue(wifiOnly.requiresBatteryNotLow())

        val meteredCharging = SamplingScheduler.buildUploadConstraints(wifiOnly = false, chargingOnly = true)
        assertEquals(androidx.work.NetworkType.CONNECTED, meteredCharging.requiredNetworkType)
        assertTrue(meteredCharging.requiresCharging())
        assertTrue(meteredCharging.requiresBatteryNotLow())
    }
}
