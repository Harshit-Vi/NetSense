package com.netsense.rci.ui

import androidx.lifecycle.SavedStateHandle
import com.netsense.rci.battery.ConsentStore
import com.netsense.rci.battery.InMemoryConsentStorage
import com.netsense.rci.telemetry.CollectionState
import com.netsense.rci.telemetry.CollectionStateStore
import com.netsense.rci.telemetry.StopReason
import com.netsense.rci.telemetry.UploadState
import com.netsense.rci.ui.monitor.MonitorViewModel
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
}
