package com.netsense.rci.telemetry

import android.telephony.TelephonyManager
import com.netsense.rci.battery.ConsentStore
import com.netsense.rci.battery.FakeQueueSink
import com.netsense.rci.battery.InMemoryConsentStorage
import com.netsense.rci.privacy.SessionRotator
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.Duration
import java.time.Instant
import kotlin.random.Random

class Wp11RedTests {
    @Test
    fun sessionRotatorRotatesAtUtcWindowBoundary() {
        var now = Instant.parse("2026-10-03T10:45:00Z")
        val storage = InMemoryConsentStorage()
        val rotator = SessionRotator(Duration.ofMinutes(60), storage = storage, clock = { now })

        val idBefore = rotator.currentSessionId()
        now = Instant.parse("2026-10-03T10:59:59Z")
        assertEquals(idBefore, rotator.currentSessionId())

        // Crossing 11:00:00Z UTC window boundary must rotate immediately
        now = Instant.parse("2026-10-03T11:00:00Z")
        val idAfter = rotator.currentSessionId()
        assertNotEquals(idBefore, idAfter)
    }

    @Test
    fun iwlanMapsToUnknownNot4g() {
        assertEquals("unknown", NetworkStateObserver.mapNetworkType(TelephonyManager.NETWORK_TYPE_IWLAN))
    }

    @Test
    fun everyTelemetryClassHasProductionCaller() {
        val mainDir = locateMainJavaDir()
        val prodFiles = mainDir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        val allProdText = prodFiles.associate { it.name to it.readText() }

        val requiredClasses = listOf(
            "TelemetryCollector",
            "RadioObserver",
            "NetworkStateObserver",
            "BatteryMonitor",
        )
        for (cls in requiredClasses) {
            val callers = allProdText.filter { (name, text) ->
                name != "$cls.kt" && text.contains(cls)
            }
            assertTrue(
                "Production class $cls has no production caller in main source tree",
                callers.isNotEmpty(),
            )
        }
    }

    @Test
    fun sessionRotatorSurvivesRestartInsideSameUtcWindow() {
        var now = Instant.parse("2026-10-03T10:15:00Z")
        val storage = InMemoryConsentStorage()
        val first = SessionRotator(Duration.ofMinutes(60), storage = storage, clock = { now }).currentSessionId()

        now = Instant.parse("2026-10-03T10:45:00Z")
        val restarted = SessionRotator(Duration.ofMinutes(60), storage = storage, clock = { now }).currentSessionId()
        assertEquals(first, restarted)
    }

    @Test
    fun sessionWindowMinutesMatchesThresholdsYaml() {
        val candidates = listOf(
            File("../../analytics/src/rci/config/thresholds.yaml"),
            File("../analytics/src/rci/config/thresholds.yaml"),
            File("analytics/src/rci/config/thresholds.yaml"),
        )
        val thresholds = candidates.firstOrNull { it.exists() }
        assertTrue("Expected thresholds.yaml in repo", thresholds != null && thresholds.exists())
        val text = thresholds!!.readText()
        assertTrue(text.contains("window_minutes: ${SessionRotator.DEFAULT_WINDOW_MINUTES}"))
    }

    @Test
    fun uploadCoordinatorDefersRetryUntilNextAttemptAtMs() = runBlocking {
        val storage = InMemoryConsentStorage()
        val consent = ConsentStore(storage).apply { saveConsent(true, false, 10.0, paused = false) }
        val queue = FakeQueueSink()
        queue.enqueue(
            TelemetryEvent(
                eventTimeBucket = "2026-10-03T10:00:00Z",
                coarseCellId = "tv2nz4y",
                eventType = "signal_sample",
                networkType = "4g",
            ),
            consent,
        )
        var calls = 0
        val api = object : IngestApi {
            override fun postBatch(endpoint: String, anonKey: String, jsonBody: String): IngestHttpResponse {
                calls += 1
                return IngestHttpResponse(statusCode = 503, retryAfterSeconds = 60L)
            }
        }
        var nowMs = 1_000_000L
        val coordinator = UploadCoordinator(
            ingestApi = api,
            queue = queue,
            consentStore = consent,
            random = Random(1),
            backoffStore = storage,
            nowMsClock = { nowMs },
        )

        val first = coordinator.uploadPendingBatch("https://example.supabase.co/functions/v1/ingest-events", "anon")
        assertEquals(UploadOutcome.TRANSIENT_RETRY, first.outcome)
        assertEquals(1, calls)

        // Immediate retry before nextAttemptAtMs must skip HTTP call
        nowMs += 5_000L
        val deferred = coordinator.uploadPendingBatch("https://example.supabase.co/functions/v1/ingest-events", "anon")
        assertEquals(UploadOutcome.TRANSIENT_RETRY, deferred.outcome)
        assertEquals(1, calls)
    }

    @Test
    fun networkTypeMappingCoversTelephonyConstants() {
        val cases = mapOf(
            TelephonyManager.NETWORK_TYPE_GPRS to "2g",
            TelephonyManager.NETWORK_TYPE_EDGE to "2g",
            TelephonyManager.NETWORK_TYPE_UMTS to "3g",
            TelephonyManager.NETWORK_TYPE_HSPA to "3g",
            TelephonyManager.NETWORK_TYPE_LTE to "4g",
            TelephonyManager.NETWORK_TYPE_NR to "5g",
            TelephonyManager.NETWORK_TYPE_IWLAN to "unknown",
            TelephonyManager.NETWORK_TYPE_UNKNOWN to "unknown",
        )
        for ((constant, expected) in cases) {
            assertEquals(expected, NetworkStateObserver.mapNetworkType(constant))
        }
    }

    private fun locateMainJavaDir(): File {
        var dir = File(System.getProperty("user.dir") ?: ".")
        repeat(5) {
            val candidate = File(dir, "app/src/main/java")
            if (candidate.exists()) return candidate
            val androidCandidate = File(dir, "android/app/src/main/java")
            if (androidCandidate.exists()) return androidCandidate
            dir = dir.parentFile ?: return@repeat
        }
        error("Could not locate android/app/src/main/java from ${System.getProperty("user.dir")}")
    }
}
