package com.netsense.rci.telemetry

import com.netsense.rci.battery.ConsentKeyValueStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class StopReason {
    NEVER_STARTED,
    USER_STOPPED,
    INTERRUPTED,
}

enum class PauseReason {
    CONSENT,
    USER,
    BATTERY,
}

sealed class CollectionState {
    data class Stopped(val reason: StopReason) : CollectionState()
    data class Starting(val startedAtMs: Long) : CollectionState()
    data class Collecting(val lastSampleAtMs: Long?, val lastHeartbeatAtMs: Long) : CollectionState()
    data class Paused(val reason: PauseReason) : CollectionState()
    data class PermissionRequired(val missing: String) : CollectionState()
    data class Error(val code: String) : CollectionState()
}

/**
 * Single persisted source of truth for collection lifecycle state (AND-20..24).
 * Written only by CollectionService, consent handlers, and permission handlers.
 */
class CollectionStateStore(
    private val storage: ConsentKeyValueStore,
    private val nowMsClock: () -> Long = { System.currentTimeMillis() },
    private val startTimeoutMs: Long = 30_000L,
    private val heartbeatExpiryMultiplier: Long = 3L,
) {
    private val _state = MutableStateFlow(loadPersisted())
    val state: StateFlow<CollectionState> = _state.asStateFlow()

    @Synchronized
    fun current(): CollectionState = _state.value

    @Synchronized
    fun beginStarting(consentAllowed: Boolean, missingPermission: String?): Boolean {
        if (!consentAllowed) {
            persist(CollectionState.Paused(PauseReason.CONSENT))
            return false
        }
        if (missingPermission != null) {
            persist(CollectionState.PermissionRequired(missingPermission))
            return false
        }
        val cur = _state.value
        if (cur is CollectionState.Starting || cur is CollectionState.Collecting) {
            return false // idempotent start
        }
        persist(CollectionState.Starting(nowMsClock()))
        return true
    }

    @Synchronized
    fun markCollecting(sampleAtMs: Long? = null) {
        val now = nowMsClock()
        val prevSample = (_state.value as? CollectionState.Collecting)?.lastSampleAtMs
        persist(CollectionState.Collecting(sampleAtMs ?: prevSample, lastHeartbeatAtMs = now))
    }

    @Synchronized
    fun recordHeartbeat(sampleAtMs: Long? = null) {
        val now = nowMsClock()
        val prevSample = (_state.value as? CollectionState.Collecting)?.lastSampleAtMs
        persist(CollectionState.Collecting(sampleAtMs ?: prevSample, lastHeartbeatAtMs = now))
    }

    @Synchronized
    fun markPaused(reason: PauseReason) {
        persist(CollectionState.Paused(reason))
    }

    @Synchronized
    fun markPermissionRequired(missing: String) {
        persist(CollectionState.PermissionRequired(missing))
    }

    @Synchronized
    fun markStopped(reason: StopReason) {
        persist(CollectionState.Stopped(reason))
    }

    @Synchronized
    fun markError(code: String) {
        persist(CollectionState.Error(code))
    }

    @Synchronized
    fun reconcile(serviceRunning: Boolean, expectedIntervalMs: Long = 300_000L): CollectionState {
        val cur = _state.value
        val now = nowMsClock()
        val updated = when (cur) {
            is CollectionState.Starting -> {
                if (!serviceRunning && now - cur.startedAtMs > startTimeoutMs) {
                    CollectionState.Error("StartTimeout")
                } else {
                    cur
                }
            }
            is CollectionState.Collecting -> {
                val maxSilence = (expectedIntervalMs.coerceAtLeast(15_000L)) * heartbeatExpiryMultiplier
                if (!serviceRunning && (now - cur.lastHeartbeatAtMs > maxSilence || cur.lastHeartbeatAtMs <= 0L)) {
                    CollectionState.Stopped(StopReason.INTERRUPTED)
                } else {
                    cur
                }
            }
            else -> cur
        }
        if (updated != cur) {
            persist(updated)
        }
        return updated
    }

    private fun persist(next: CollectionState) {
        when (next) {
            is CollectionState.Stopped -> {
                storage.putStringSync(KEY_TYPE, TYPE_STOPPED)
                storage.putStringSync(KEY_DETAIL, next.reason.name)
            }
            is CollectionState.Starting -> {
                storage.putStringSync(KEY_TYPE, TYPE_STARTING)
                storage.putLongSync(KEY_STARTED_AT_MS, next.startedAtMs)
            }
            is CollectionState.Collecting -> {
                storage.putStringSync(KEY_TYPE, TYPE_COLLECTING)
                storage.putLongSync(KEY_LAST_SAMPLE_MS, next.lastSampleAtMs ?: -1L)
                storage.putLongSync(KEY_LAST_HEARTBEAT_MS, next.lastHeartbeatAtMs)
            }
            is CollectionState.Paused -> {
                storage.putStringSync(KEY_TYPE, TYPE_PAUSED)
                storage.putStringSync(KEY_DETAIL, next.reason.name)
            }
            is CollectionState.PermissionRequired -> {
                storage.putStringSync(KEY_TYPE, TYPE_PERMISSION)
                storage.putStringSync(KEY_DETAIL, next.missing)
            }
            is CollectionState.Error -> {
                storage.putStringSync(KEY_TYPE, TYPE_ERROR)
                storage.putStringSync(KEY_DETAIL, next.code)
            }
        }
        _state.value = next
    }

    private fun loadPersisted(): CollectionState {
        return when (storage.getString(KEY_TYPE, TYPE_STOPPED)) {
            TYPE_STARTING -> CollectionState.Starting(storage.getLong(KEY_STARTED_AT_MS, 0L))
            TYPE_COLLECTING -> {
                val sample = storage.getLong(KEY_LAST_SAMPLE_MS, -1L).takeIf { it > 0L }
                val hb = storage.getLong(KEY_LAST_HEARTBEAT_MS, 0L)
                CollectionState.Collecting(sample, hb)
            }
            TYPE_PAUSED -> {
                val reason = runCatching {
                    PauseReason.valueOf(storage.getString(KEY_DETAIL, PauseReason.USER.name) ?: PauseReason.USER.name)
                }.getOrDefault(PauseReason.USER)
                CollectionState.Paused(reason)
            }
            TYPE_PERMISSION -> {
                val missing = storage.getString(KEY_DETAIL, "precise_location") ?: "precise_location"
                CollectionState.PermissionRequired(missing)
            }
            TYPE_ERROR -> {
                val code = storage.getString(KEY_DETAIL, "Unknown") ?: "Unknown"
                CollectionState.Error(code)
            }
            else -> {
                val reason = runCatching {
                    StopReason.valueOf(storage.getString(KEY_DETAIL, StopReason.NEVER_STARTED.name) ?: StopReason.NEVER_STARTED.name)
                }.getOrDefault(StopReason.NEVER_STARTED)
                CollectionState.Stopped(reason)
            }
        }
    }

    companion object {
        private const val KEY_TYPE = "collection_state_type"
        private const val KEY_DETAIL = "collection_state_detail"
        private const val KEY_STARTED_AT_MS = "collection_started_at_ms"
        private const val KEY_LAST_SAMPLE_MS = "collection_last_sample_ms"
        private const val KEY_LAST_HEARTBEAT_MS = "collection_last_heartbeat_ms"

        private const val TYPE_STOPPED = "STOPPED"
        private const val TYPE_STARTING = "STARTING"
        private const val TYPE_COLLECTING = "COLLECTING"
        private const val TYPE_PAUSED = "PAUSED"
        private const val TYPE_PERMISSION = "PERMISSION"
        private const val TYPE_ERROR = "ERROR"
    }
}
