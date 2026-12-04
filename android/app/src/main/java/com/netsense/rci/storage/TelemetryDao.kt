package com.netsense.rci.storage

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface TelemetryDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(entity: QueuedTelemetryEntity)

    @Query("SELECT * FROM queued_telemetry ORDER BY createdAtEpochMs ASC LIMIT :limit")
    suspend fun fetchBatch(limit: Int = 100): List<QueuedTelemetryEntity>

    @Query("SELECT COUNT(*) FROM queued_telemetry")
    suspend fun count(): Int

    @Query("SELECT MIN(createdAtEpochMs) FROM queued_telemetry")
    suspend fun oldestCreatedAt(): Long?

    @Query(
        "DELETE FROM queued_telemetry WHERE eventId IN " +
            "(SELECT eventId FROM queued_telemetry ORDER BY createdAtEpochMs ASC LIMIT :excess)"
    )
    suspend fun deleteOldest(excess: Int)

    @Query("UPDATE queued_telemetry SET attemptCount = attemptCount + 1 WHERE eventId IN (:eventIds)")
    suspend fun incrementAttempts(eventIds: List<String>)

    @Query("DELETE FROM queued_telemetry WHERE attemptCount >= :maxAttempts")
    suspend fun dropExhausted(maxAttempts: Int): Int

    @Query("DELETE FROM queued_telemetry WHERE eventId IN (:eventIds)")
    suspend fun deleteByIds(eventIds: List<String>)

    @Query("DELETE FROM queued_telemetry WHERE createdAtEpochMs < :cutoffEpochMs")
    suspend fun purgeOlderThan(cutoffEpochMs: Long): Int

    @Query("DELETE FROM queued_telemetry")
    suspend fun clearAll()
}
