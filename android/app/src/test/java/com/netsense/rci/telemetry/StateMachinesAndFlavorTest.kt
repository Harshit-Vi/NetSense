package com.netsense.rci.telemetry

import com.netsense.rci.battery.InMemoryConsentStorage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class StateMachinesAndFlavorTest {
    @Test
    fun collectionStateStoreGuardsAndReconcilesHeartbeatAndTimeout() {
        var nowMs = 1_000_000L
        val storage = InMemoryConsentStorage()
        val store = CollectionStateStore(storage, nowMsClock = { nowMs }, startTimeoutMs = 30_000L)

        // Cannot start without consent or with missing permission
        assertFalse(store.beginStarting(consentAllowed = false, missingPermission = null))
        assertTrue(store.current() is CollectionState.Paused)

        assertFalse(store.beginStarting(consentAllowed = true, missingPermission = "precise_location"))
        assertTrue(store.current() is CollectionState.PermissionRequired)

        // Valid start -> idempotent second start
        assertTrue(store.beginStarting(consentAllowed = true, missingPermission = null))
        assertFalse(store.beginStarting(consentAllowed = true, missingPermission = null))
        assertTrue(store.current() is CollectionState.Starting)

        // Start timeout triggers Error("StartTimeout")
        nowMs += 31_000L
        assertEquals(CollectionState.Error("StartTimeout"), store.reconcile(serviceRunning = false))

        // Collecting -> heartbeat expired triggers Stopped(INTERRUPTED) and survives restart
        assertTrue(store.beginStarting(consentAllowed = true, missingPermission = null))
        store.markCollecting(sampleAtMs = nowMs)
        nowMs += 901_000L
        val reconciled = store.reconcile(serviceRunning = false, expectedIntervalMs = 300_000L)
        assertEquals(CollectionState.Stopped(StopReason.INTERRUPTED), reconciled)

        val reloaded = CollectionStateStore(storage, nowMsClock = { nowMs })
        assertEquals(CollectionState.Stopped(StopReason.INTERRUPTED), reloaded.current())
    }

    @Test
    fun uploadStateMapperEnforcesSyncedOnlyWhenQueueEmptyAndAcked() {
        // Queue non-empty can NEVER be Synced even if lastAckAtMs > 0
        val stillQueued = UploadStateMapper.resolve(
            outcome = UploadOutcome.SUCCESS,
            queueCount = 3,
            oldestAgeMin = 5,
            isNetworkConnected = true,
            isUploading = false,
            lastAckAtMs = 999L,
            lastErrorCode = null,
            isConfigured = true,
        )
        assertEquals(UploadState.Queued(3, 5), stillQueued)

        // Queue empty + lastAckAtMs > 0 -> Synced
        val synced = UploadStateMapper.resolve(
            outcome = UploadOutcome.SUCCESS,
            queueCount = 0,
            oldestAgeMin = 0,
            isNetworkConnected = true,
            isUploading = false,
            lastAckAtMs = 999L,
            lastErrorCode = null,
            isConfigured = true,
        )
        assertEquals(UploadState.Synced(999L), synced)

        // Config error stops
        val cfgErr = UploadStateMapper.resolve(
            outcome = UploadOutcome.CONFIG_ERROR,
            queueCount = 2,
            oldestAgeMin = 1,
            isNetworkConnected = true,
            isUploading = false,
            lastAckAtMs = 0L,
            lastErrorCode = "http_401",
            isConfigured = true,
        )
        assertEquals(UploadState.ConfigurationError, cfgErr)

        // 429 rate limited online vs offline
        val rateLimited = UploadStateMapper.resolve(
            outcome = UploadOutcome.TRANSIENT_RETRY,
            queueCount = 2,
            oldestAgeMin = 1,
            isNetworkConnected = true,
            isUploading = false,
            lastAckAtMs = 0L,
            lastErrorCode = "rate_limited",
            isConfigured = true,
        )
        assertEquals(UploadState.UploadError("rate_limited", isRateLimited = true), rateLimited)
    }

    @Test
    fun prodSourceSetContainsNoDemoFixturesAndMainActivityUsesPersistedState() {
        val prodDir = File("src/prod").takeIf { it.exists() } ?: File("app/src/prod")
        assertTrue(prodDir.exists())
        val prodText = prodDir.walkTopDown().filter { it.isFile }.joinToString("\n") { it.readText() }
        assertFalse(prodText.contains("DEMO DATA"))

        val mainFile = File("src/main/java/com/netsense/rci/MainActivity.kt").takeIf { it.exists() }
            ?: File("app/src/main/java/com/netsense/rci/MainActivity.kt")
        val mainText = mainFile.readText()
        assertFalse(mainText.contains("isCollecting"))
        assertFalse(mainText.contains("requestPermissions("))
    }
}
