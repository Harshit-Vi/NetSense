package com.netsense.rci.ui.inspector

import androidx.lifecycle.ViewModel
import com.netsense.rci.storage.QueuedTelemetryEntity
import com.netsense.rci.storage.TelemetryQueueSink
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** ViewModel for Local Telemetry Inspector queue inspection and wipe operations. */
class InspectorViewModel(
    private val queue: TelemetryQueueSink,
) : ViewModel() {
    private val _queued = MutableStateFlow<List<QueuedTelemetryEntity>>(emptyList())
    val queued: StateFlow<List<QueuedTelemetryEntity>> = _queued.asStateFlow()

    suspend fun refresh() {
        _queued.value = queue.dequeueBatch(100)
    }

    suspend fun deleteAllQueued() {
        queue.clearAllUserRequested()
        _queued.value = emptyList()
    }
}
