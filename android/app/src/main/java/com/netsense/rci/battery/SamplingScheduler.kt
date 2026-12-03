package com.netsense.rci.battery

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.netsense.rci.telemetry.BatchUploader
import java.util.concurrent.TimeUnit

/**
 * Schedules constraint-aware periodic WorkManager uploads (minimum 15-minute interval)
 * with exponential backoff on transient failures.
 */
object SamplingScheduler {
    private const val UPLOAD_WORK_NAME = "netsense_batch_upload"

    fun schedulePeriodicUploads(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .setRequiresBatteryNotLow(true)
            .build()

        val request = PeriodicWorkRequestBuilder<BatchUploader>(15, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            UPLOAD_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }

    fun cancelUploads(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(UPLOAD_WORK_NAME)
    }
}
