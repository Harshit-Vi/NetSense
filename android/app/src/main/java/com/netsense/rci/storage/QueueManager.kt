package com.netsense.rci.storage

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.netsense.rci.battery.ConsentStore
import com.netsense.rci.telemetry.TelemetryEvent
import java.util.concurrent.TimeUnit

@Database(entities = [QueuedTelemetryEntity::class], version = 2, exportSchema = true)
abstract class AppOfflineDatabase : RoomDatabase() {
    abstract fun telemetryDao(): TelemetryDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE queued_telemetry ADD COLUMN attemptCount INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        @Volatile
        private var instance: AppOfflineDatabase? = null

        fun getInstance(context: Context): AppOfflineDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppOfflineDatabase::class.java,
                    "netsense_offline_queue.db",
                ).addMigrations(MIGRATION_1_2).build().also { instance = it }
            }
    }
}

interface TelemetryQueueSink {
    suspend fun enqueue(
        event: TelemetryEvent,
        consentStore: ConsentStore? = null,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): Boolean

    suspend fun dequeueBatch(limit: Int = 100): List<QueuedTelemetryEntity>
    suspend fun ackUploaded(eventIds: List<String>)
    suspend fun recordAttemptAndDropExhausted(eventIds: List<String>, maxAttempts: Int = 5)
    suspend fun purgeExpired(nowEpochMs: Long = System.currentTimeMillis()): Int
    suspend fun clearAllUserRequested()
    suspend fun count(): Int = 0
    suspend fun oldestCreatedAtEpochMs(): Long? = null
}

/**
 * Manages bounded offline telemetry queueing (max 1000 rows), 7-day expiry purge,
 * attempt caps, and synchronous opt-out deletion.
 */
class QueueManager(
    private val dao: TelemetryDao,
    private val maxQueueRows: Int = 1000,
) : TelemetryQueueSink {
    override suspend fun enqueue(
        event: TelemetryEvent,
        consentStore: ConsentStore?,
        nowEpochMs: Long,
    ): Boolean {
        if (consentStore != null && !consentStore.isCollectionAllowed()) {
            return false
        }
        val currentCount = dao.count()
        if (currentCount >= maxQueueRows) {
            dao.deleteOldest((currentCount - maxQueueRows) + 1)
        }
        dao.insert(
            QueuedTelemetryEntity(
                eventId = event.eventId,
                payloadJson = event.toJsonObjectString(),
                createdAtEpochMs = nowEpochMs,
                attemptCount = 0,
            )
        )
        return true
    }

    override suspend fun dequeueBatch(limit: Int): List<QueuedTelemetryEntity> =
        dao.fetchBatch(limit.coerceIn(1, 100))

    override suspend fun ackUploaded(eventIds: List<String>) {
        if (eventIds.isNotEmpty()) {
            dao.deleteByIds(eventIds)
        }
    }

    override suspend fun recordAttemptAndDropExhausted(eventIds: List<String>, maxAttempts: Int) {
        if (eventIds.isNotEmpty()) {
            dao.incrementAttempts(eventIds)
            dao.dropExhausted(maxAttempts)
        }
    }

    override suspend fun purgeExpired(nowEpochMs: Long): Int {
        val sevenDaysMs = TimeUnit.DAYS.toMillis(7)
        return dao.purgeOlderThan(nowEpochMs - sevenDaysMs)
    }

    override suspend fun clearAllUserRequested() {
        dao.clearAll()
    }

    override suspend fun count(): Int = dao.count()

    override suspend fun oldestCreatedAtEpochMs(): Long? = dao.oldestCreatedAt()
}
