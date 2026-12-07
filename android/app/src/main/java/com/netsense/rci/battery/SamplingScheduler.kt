package com.netsense.rci.battery

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.netsense.rci.BuildConfig
import com.netsense.rci.settings.SettingsStore
import com.netsense.rci.telemetry.BatchUploader
import java.util.concurrent.TimeUnit

/**
 * Schedules constraint-aware periodic WorkManager uploads (minimum 15-minute interval)
 * with exponential backoff and configured BuildConfig endpoint credentials.
 */
object SamplingScheduler {
    private const val UPLOAD_WORK_NAME = "netsense_batch_upload"
    private const val MANUAL_SYNC_WORK_NAME = "netsense_manual_sync"

    fun buildUploadConstraints(wifiOnly: Boolean, chargingOnly: Boolean): Constraints =
        Constraints.Builder()
            .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .setRequiresCharging(chargingOnly)
            .setRequiresBatteryNotLow(true)
            .build()

    fun schedulePeriodicUploads(
        context: Context,
        wifiOnly: Boolean = true,
        chargingOnly: Boolean = false,
    ) {
        val constraints = buildUploadConstraints(wifiOnly = wifiOnly, chargingOnly = chargingOnly)

        val inputData = workDataOf(
            BatchUploader.KEY_INGEST_URL to BuildConfig.INGEST_URL,
            BatchUploader.KEY_SUPABASE_ANON_KEY to BuildConfig.SUPABASE_ANON_KEY,
        )

        val request = PeriodicWorkRequestBuilder<BatchUploader>(15, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .setInputData(inputData)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            UPLOAD_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }

    fun triggerImmediateSync(context: Context, settingsStore: SettingsStore): Boolean {
        if (!settingsStore.recordManualSyncAttempt()) return false
        val settings = settingsStore.load()
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (settings.uploadWifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .build()
        val inputData = workDataOf(
            BatchUploader.KEY_INGEST_URL to BuildConfig.INGEST_URL,
            BatchUploader.KEY_SUPABASE_ANON_KEY to BuildConfig.SUPABASE_ANON_KEY,
        )
        val request = OneTimeWorkRequestBuilder<BatchUploader>()
            .setConstraints(constraints)
            .setInputData(inputData)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            MANUAL_SYNC_WORK_NAME,
            ExistingWorkPolicy.KEEP,
            request,
        )
        return true
    }

    fun cancelUploads(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(UPLOAD_WORK_NAME)
    }
}
