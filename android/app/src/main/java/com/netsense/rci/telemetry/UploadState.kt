package com.netsense.rci.telemetry

sealed class UploadState {
    data object Idle : UploadState()
    data class WaitingForNetwork(val queuedCount: Int, val oldestAgeMin: Long) : UploadState()
    data class Queued(val count: Int, val oldestAgeMin: Long) : UploadState()
    data class Uploading(val count: Int) : UploadState()
    data class Synced(val lastAckAtMs: Long) : UploadState()
    data class UploadError(val code: String, val isRateLimited: Boolean = false) : UploadState()
    data object ConfigurationError : UploadState()
}

object UploadStateMapper {
    fun resolve(
        outcome: UploadOutcome?,
        queueCount: Int,
        oldestAgeMin: Long,
        isNetworkConnected: Boolean,
        isUploading: Boolean,
        lastAckAtMs: Long,
        lastErrorCode: String?,
        isConfigured: Boolean,
    ): UploadState {
        if (!isConfigured || outcome == UploadOutcome.NOT_CONFIGURED || outcome == UploadOutcome.CONFIG_ERROR) {
            return UploadState.ConfigurationError
        }
        if (outcome == UploadOutcome.SKIPPED_UNCONSENTED || outcome == UploadOutcome.SKIPPED_PAUSED) {
            return UploadState.Idle
        }
        if (isUploading && queueCount > 0) {
            return UploadState.Uploading(queueCount)
        }
        if (outcome == UploadOutcome.TRANSIENT_RETRY && queueCount > 0) {
            return if (!isNetworkConnected) {
                UploadState.WaitingForNetwork(queueCount, oldestAgeMin)
            } else {
                UploadState.UploadError(
                    code = lastErrorCode ?: "transient",
                    isRateLimited = lastErrorCode == "rate_limited",
                )
            }
        }
        if (queueCount > 0) {
            return if (!isNetworkConnected) {
                UploadState.WaitingForNetwork(queueCount, oldestAgeMin)
            } else {
                UploadState.Queued(queueCount, oldestAgeMin)
            }
        }
        // Synced ONLY when queue is empty after a confirmed acknowledgement (AND-31).
        return if (lastAckAtMs > 0L) UploadState.Synced(lastAckAtMs) else UploadState.Idle
    }
}
