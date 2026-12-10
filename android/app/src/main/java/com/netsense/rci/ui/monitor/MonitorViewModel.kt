package com.netsense.rci.ui.monitor

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.netsense.rci.battery.ConsentStore
import com.netsense.rci.telemetry.CollectionState
import com.netsense.rci.telemetry.CollectionStateStore
import com.netsense.rci.telemetry.PauseReason
import com.netsense.rci.telemetry.StopReason
import com.netsense.rci.telemetry.UploadState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class MonitorUiState(
    val consented: Boolean = false,
    val paused: Boolean = false,
    val missingPermission: String? = null,
    val showSettingsRecovery: Boolean = false,
    val debugTestEventId: String? = null,
    val collectionState: CollectionState = CollectionState.Stopped(StopReason.NEVER_STARTED),
    val uploadState: UploadState = UploadState.Idle,
)

/**
 * Stateless-UI ViewModel holding Monitor screen consent, permission, collection and upload state.
 */
class MonitorViewModel(
    private val consentStore: ConsentStore,
    private val collectionStateStore: CollectionStateStore,
    private val savedStateHandle: SavedStateHandle = SavedStateHandle(),
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        MonitorUiState(
            consented = consentStore.load().monitoringConsented,
            paused = consentStore.isPaused(),
            debugTestEventId = savedStateHandle[KEY_DEBUG_EVENT_ID],
            collectionState = collectionStateStore.current(),
        )
    )
    val uiState: StateFlow<MonitorUiState> = _uiState.asStateFlow()

    fun syncFromStores(
        missingPermission: String?,
        showSettingsRecovery: Boolean,
        uploadState: UploadState,
    ) {
        val consent = consentStore.load()
        _uiState.update {
            it.copy(
                consented = consent.monitoringConsented,
                paused = consentStore.isPaused(),
                missingPermission = missingPermission,
                showSettingsRecovery = showSettingsRecovery,
                collectionState = collectionStateStore.current(),
                uploadState = uploadState,
            )
        }
    }

    fun setCollectionState(state: CollectionState) {
        _uiState.update { it.copy(collectionState = state) }
    }

    fun setUploadState(state: UploadState) {
        _uiState.update { it.copy(uploadState = state) }
    }

    fun onPauseToggled(): Boolean {
        val nowPaused = !consentStore.isPaused()
        consentStore.setPaused(nowPaused)
        if (nowPaused) {
            collectionStateStore.markPaused(PauseReason.USER)
        } else {
            collectionStateStore.markStopped(StopReason.USER_STOPPED)
        }
        _uiState.update {
            it.copy(
                paused = nowPaused,
                collectionState = collectionStateStore.current(),
            )
        }
        return nowPaused
    }

    fun onDebugEventCreated(eventId: String) {
        savedStateHandle[KEY_DEBUG_EVENT_ID] = eventId
        _uiState.update { it.copy(debugTestEventId = eventId) }
    }

    companion object {
        private const val KEY_DEBUG_EVENT_ID = "debug_test_event_id"
    }
}
