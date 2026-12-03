package com.netsense.rci.storage

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.netsense.rci.telemetry.TelemetryEvent
import java.util.concurrent.TimeUnit

@Database(entities = [QueuedTelemetryEntity::class], version = 1, exportSchema = false)
abstract class AppOfflineDatabase : RoomDatabase() {
    abstract fun telemetryDao(): TelemetryDao

    companion object {
        @Volatile
        private var instance: AppOfflineDatabase? = null

        fun getInstance(context: Context): AppOfflineDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppOfflineDatabase::class.java,
                    "netsense_offline_queue.db",
                ).build().also { instance = it }
            }
    }
}

/**
 * Manages sanitized offline telemetry queueing, 7-day expiry purge, and user opt-out deletion.
 */
class QueueManager(private val dao: TelemetryDao) {
    suspend fun enqueue(event: TelemetryEvent, nowEpochMs: Long = System.currentTimeMillis()) {
        dao.insert(
            QueuedTelemetryEntity(
                eventId = event.eventId,
                payloadJson = event.toJsonObjectString(),
                createdAtEpochMs = nowEpochMs,
            )
        )
    }

    suspend fun dequeueBatch(limit: Int = 100): List<QueuedTelemetryEntity> =
        dao.fetchBatch(limit.coerceIn(1, 100))

    suspend fun ackUploaded(eventIds: List<String>) {
        if (eventIds.isNotEmpty()) {
            dao.deleteByIds(eventIds)
        }
    }

    suspend fun purgeExpired(nowEpochMs: Long = System.currentTimeMillis()): Int {
        val sevenDaysMs = TimeUnit.DAYS.toMillis(7)
        return dao.purgeOlderThan(nowEpochMs - sevenDaysMs)
    }

    suspend fun clearAllUserRequested() {
        dao.clearAll()
    }
}
