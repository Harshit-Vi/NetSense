package com.netsense.rci.telemetry

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.netsense.rci.battery.ConsentStore
import com.netsense.rci.battery.SharedPreferencesConsentStorage
import com.netsense.rci.storage.AppOfflineDatabase
import com.netsense.rci.storage.QueueManager
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

enum class UploadOutcome {
    SUCCESS,
    PERMANENT_CLIENT_ERROR,
    TRANSIENT_RETRY,
}

/**
 * WorkManager worker that purges expired local events and uploads sanitized batches (<= 100).
 * Never logs telemetry payloads or coordinates.
 */
class BatchUploader(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val consentStore = ConsentStore(SharedPreferencesConsentStorage(applicationContext))
        val dao = AppOfflineDatabase.getInstance(applicationContext).telemetryDao()
        val queue = QueueManager(dao)

        if (!consentStore.load().monitoringConsented) {
            queue.clearAllUserRequested()
            return Result.success()
        }
        if (consentStore.isPaused()) {
            return Result.success()
        }

        val endpoint = inputData.getString(KEY_INGEST_URL) ?: return Result.success()
        val anonKey = inputData.getString(KEY_SUPABASE_ANON_KEY) ?: ""

        queue.purgeExpired()

        val batch = queue.dequeueBatch(limit = 100)
        if (batch.isEmpty()) return Result.success()

        val body = batch.joinToString(prefix = "{\"events\":[", postfix = "]}") { it.payloadJson }
        val statusCode = postJson(endpoint, anonKey, body)

        return when (classifyUploadResponse(statusCode)) {
            UploadOutcome.SUCCESS -> {
                queue.ackUploaded(batch.map { it.eventId })
                Result.success()
            }
            UploadOutcome.PERMANENT_CLIENT_ERROR -> {
                // Drop permanently invalid payloads so they do not block future batches.
                queue.ackUploaded(batch.map { it.eventId })
                Result.success()
            }
            UploadOutcome.TRANSIENT_RETRY -> Result.retry()
        }
    }

    private fun postJson(endpoint: String, anonKey: String, jsonBody: String): Int {
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 10_000
            readTimeout = 15_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            if (anonKey.isNotEmpty()) {
                setRequestProperty("apikey", anonKey)
                setRequestProperty("Authorization", "Bearer $anonKey")
            }
        }
        return try {
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(jsonBody) }
            conn.responseCode
        } catch (_: Exception) {
            -1
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        const val KEY_INGEST_URL = "ingest_url"
        const val KEY_SUPABASE_ANON_KEY = "supabase_anon_key"

        fun classifyUploadResponse(statusCode: Int): UploadOutcome = when {
            statusCode in 200..299 -> UploadOutcome.SUCCESS
            statusCode in listOf(400, 413, 422) -> UploadOutcome.PERMANENT_CLIENT_ERROR
            else -> UploadOutcome.TRANSIENT_RETRY
        }
    }
}
