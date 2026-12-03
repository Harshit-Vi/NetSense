package com.netsense.rci.storage

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "queued_telemetry")
data class QueuedTelemetryEntity(
    @PrimaryKey val eventId: String,
    val payloadJson: String,
    val createdAtEpochMs: Long,
    val attemptCount: Int = 0,
)
