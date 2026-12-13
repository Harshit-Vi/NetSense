package com.netsense.rci.ui

import androidx.lifecycle.SavedStateHandle
import com.netsense.rci.battery.ConsentStore
import com.netsense.rci.battery.FakeQueueSink
import com.netsense.rci.battery.InMemoryConsentStorage
import com.netsense.rci.map.CellSummariesRepository
import com.netsense.rci.map.MapLoadState
import com.netsense.rci.telemetry.CollectionState
import com.netsense.rci.telemetry.CollectionStateStore
import com.netsense.rci.telemetry.StopReason
import com.netsense.rci.telemetry.TelemetryEvent
import com.netsense.rci.telemetry.UploadState
import com.netsense.rci.ui.insights.InsightsViewModel
import com.netsense.rci.ui.inspector.InspectorViewModel
import com.netsense.rci.ui.map.MapViewModel
import com.netsense.rci.ui.monitor.MonitorViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MonitorViewModelTest {
    @Test
    fun monitorViewModelRestoresSavedStateAndTransitionsPause() {
        val storage = InMemoryConsentStorage()
        val consent = ConsentStore(storage)
        consent.saveConsent(monitoringConsented = true, activeTestsOptIn = false, dailyActiveDataCapMb = 10.0, paused = false)
        val stateStore = CollectionStateStore(storage)
        val saved = SavedStateHandle(mapOf("debug_test_event_id" to "restored-uuid"))

        val vm = MonitorViewModel(consent, stateStore, saved)
        assertEquals("restored-uuid", vm.uiState.value.debugTestEventId)
        assertTrue(vm.uiState.value.consented)
        assertFalse(vm.uiState.value.paused)

        assertTrue(vm.onPauseToggled())
        assertTrue(vm.uiState.value.paused)
        assertTrue(vm.uiState.value.collectionState is CollectionState.Paused)

        assertFalse(vm.onPauseToggled())
        assertEquals(CollectionState.Stopped(StopReason.USER_STOPPED), vm.uiState.value.collectionState)

        vm.syncFromStores("notifications", true, UploadState.WaitingForNetwork(queuedCount = 2, oldestAgeMin = 5L))
        assertEquals("notifications", vm.uiState.value.missingPermission)
        assertTrue(vm.uiState.value.showSettingsRecovery)
        assertEquals(UploadState.WaitingForNetwork(queuedCount = 2, oldestAgeMin = 5L), vm.uiState.value.uploadState)
    }

    @Test
    fun mapInsightsAndInspectorViewModelsPersistStateAndDeleteQueue() = runBlocking {
        val repo = CellSummariesRepository(cacheDir = null, transport = null, useDemoFixtures = true)
        val mapSaved = SavedStateHandle(mapOf("map_prefix" to "tu9k2"))
        val mapVm = MapViewModel(repo, mapSaved)
        assertEquals("tu9k2", mapVm.uiState.value.prefix)
        mapVm.setPrefix("tv2n")
        assertEquals("tv2n", mapSaved.get<String>("map_prefix"))
        mapVm.loadArea()
        assertTrue(mapVm.uiState.value.loadState !is MapLoadState.Loading)

        val insightsSaved = SavedStateHandle()
        val insightsVm = InsightsViewModel(repo, insightsSaved)
        insightsVm.load("tu9k2")
        assertEquals("tu9k2", insightsSaved.get<String>("insights_prefix"))

        val consent = ConsentStore(InMemoryConsentStorage()).apply {
            saveConsent(monitoringConsented = true, activeTestsOptIn = false, dailyActiveDataCapMb = 10.0, paused = false)
        }
        val queue = FakeQueueSink()
        queue.enqueue(
            TelemetryEvent(
                eventTimeBucket = "2026-10-03T10:00:00Z",
                coarseCellId = "tv2nz4y",
                eventType = "signal_sample",
                networkType = "4g",
            ),
            consent,
            1000L,
        )
        val inspectorVm = InspectorViewModel(queue)
        inspectorVm.refresh()
        assertEquals(1, inspectorVm.queued.value.size)
        inspectorVm.deleteAllQueued()
        assertTrue(inspectorVm.queued.value.isEmpty())
    }
}
