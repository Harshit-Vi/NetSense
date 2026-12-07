package com.netsense.rci.telemetry

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.netsense.rci.BuildConfig
import com.netsense.rci.battery.ConsentStore
import com.netsense.rci.battery.SamplingScheduler
import com.netsense.rci.battery.SharedPreferencesConsentStorage
import com.netsense.rci.settings.AndroidPreferencesStorage
import com.netsense.rci.settings.SettingsStore
import com.netsense.rci.storage.AppOfflineDatabase
import com.netsense.rci.storage.QueueManager
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

/**
 * WorkManager worker delegating upload semantics to UploadCoordinator.
 * Never logs telemetry payloads or coordinates.
 */
class BatchUploader(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val storage = SharedPreferencesConsentStorage(applicationContext)
        val consentStore = ConsentStore(storage)
        val dao = AppOfflineDatabase.getInstance(applicationContext).telemetryDao()
        val queue = QueueManager(dao)

        val endpoint = inputData.getString(KEY_INGEST_URL)?.takeIf { it.isNotBlank() }
            ?: BuildConfig.INGEST_URL
        val anonKey = inputData.getString(KEY_SUPABASE_ANON_KEY)?.takeIf { it.isNotBlank() }
            ?: BuildConfig.SUPABASE_ANON_KEY

        val coordinator = UploadCoordinator(
            ingestApi = HttpUrlConnectionIngestApi(),
            queue = queue,
            consentStore = consentStore,
            backoffStore = storage,
        )
        val result = coordinator.uploadPendingBatch(endpoint, anonKey)
        return when (result.outcome) {
            UploadOutcome.SUCCESS,
            UploadOutcome.SKIPPED_UNCONSENTED,
            UploadOutcome.SKIPPED_PAUSED -> Result.success()
            UploadOutcome.NOT_CONFIGURED,
            UploadOutcome.CONFIG_ERROR -> Result.failure()
            UploadOutcome.TRANSIENT_RETRY -> {
                scheduleDelayedRetry(endpoint, anonKey, result.backoffDelaySeconds)
                Result.success()
            }
        }
    }

    private fun scheduleDelayedRetry(endpoint: String, anonKey: String, delaySeconds: Long) {
        val settings = SettingsStore(AndroidPreferencesStorage(applicationContext)).load()
        val constraints = SamplingScheduler.buildUploadConstraints(
            wifiOnly = settings.uploadWifiOnly,
            chargingOnly = settings.uploadChargingOnly,
        )
        val request = OneTimeWorkRequestBuilder<BatchUploader>()
            .setConstraints(constraints)
            .setInitialDelay(delaySeconds.coerceAtLeast(1L), TimeUnit.SECONDS)
            .setInputData(
                workDataOf(
                    KEY_INGEST_URL to endpoint,
                    KEY_SUPABASE_ANON_KEY to anonKey,
                )
            )
            .build()
        WorkManager.getInstance(applicationContext).enqueueUniqueWork(
            DELAYED_RETRY_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    private class HttpUrlConnectionIngestApi : IngestApi {
        override fun postBatch(
            endpoint: String,
            anonKey: String,
            jsonBody: String,
        ): IngestHttpResponse {
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = 15_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("apikey", anonKey)
                setRequestProperty("Authorization", "Bearer $anonKey")
            }
            return try {
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(jsonBody) }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
                val retryAfter = conn.getHeaderField("Retry-After")?.toLongOrNull()
                IngestHttpResponse(statusCode = code, body = body, retryAfterSeconds = retryAfter)
            } finally {
                conn.disconnect()
            }
        }
    }

    companion object {
        const val KEY_INGEST_URL = "ingest_url"
        const val KEY_SUPABASE_ANON_KEY = "supabase_anon_key"
        private const val DELAYED_RETRY_WORK_NAME = "netsense_delayed_retry_upload"
    }
}
