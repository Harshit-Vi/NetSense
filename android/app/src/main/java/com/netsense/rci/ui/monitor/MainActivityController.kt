package com.netsense.rci.ui.monitor

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.netsense.rci.BuildConfig
import com.netsense.rci.battery.SamplingScheduler
import com.netsense.rci.di.AppContainer
import com.netsense.rci.privacy.TimeBucket
import com.netsense.rci.telemetry.CollectionService
import com.netsense.rci.telemetry.CollectionState
import com.netsense.rci.telemetry.PauseReason
import com.netsense.rci.telemetry.StopReason
import com.netsense.rci.telemetry.TelemetryEvent
import com.netsense.rci.telemetry.UploadCoordinator
import com.netsense.rci.telemetry.UploadOutcome
import com.netsense.rci.telemetry.UploadStateMapper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Handles Activity permissions, service lifecycle, and WorkManager upload status sync. */
class MainActivityController(
    private val activity: ComponentActivity,
    private val container: AppContainer,
    private val monitorVm: MonitorViewModel,
    private val launchPermissions: (Array<String>) -> Unit,
) {
    fun refreshPermissionAndStates() {
        val missing = firstMissingPermission()
        val showRecovery = missing != null && missingManifestPermission()?.let {
            !ActivityCompat.shouldShowRequestPermissionRationale(activity, it)
        } == true
        if (missing != null && container.collectionStateStore.current() is CollectionState.Collecting) {
            container.collectionStateStore.markPermissionRequired(missing)
            stopCollectionService()
        }
        monitorVm.syncFromStores(missing, showRecovery, monitorVm.uiState.value.uploadState)
        refreshUploadState()
    }

    fun firstMissingPermission(): String? {
        if (!hasPermission(Manifest.permission.ACCESS_FINE_LOCATION)) return "precise_location"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasPermission(Manifest.permission.POST_NOTIFICATIONS)) return "notifications"
        if (!hasPermission(Manifest.permission.READ_PHONE_STATE)) return "phone_state"
        return null
    }

    private fun missingManifestPermission(): String? = when (firstMissingPermission()) {
        "precise_location" -> Manifest.permission.ACCESS_FINE_LOCATION
        "notifications" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.POST_NOTIFICATIONS else null
        "phone_state" -> Manifest.permission.READ_PHONE_STATE
        else -> null
    }

    private fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(activity, permission) == PackageManager.PERMISSION_GRANTED

    fun requestMissingPermissions() {
        val toRequest = buildList {
            if (!hasPermission(Manifest.permission.ACCESS_FINE_LOCATION)) {
                add(Manifest.permission.ACCESS_FINE_LOCATION)
                add(Manifest.permission.ACCESS_COARSE_LOCATION)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasPermission(Manifest.permission.POST_NOTIFICATIONS)) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            } else if (!hasPermission(Manifest.permission.READ_PHONE_STATE)) {
                add(Manifest.permission.READ_PHONE_STATE)
            }
        }
        if (toRequest.isNotEmpty()) launchPermissions(toRequest.toTypedArray())
    }

    fun openAppSettings() {
        activity.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", activity.packageName, null)))
    }

    fun rescheduleUploadsIfConsented() {
        if (container.consentStore.isCollectionAllowed() && BuildConfig.INGEST_URL.isNotBlank() && BuildConfig.SUPABASE_ANON_KEY.isNotBlank()) {
            val s = container.settingsStore.load()
            SamplingScheduler.schedulePeriodicUploads(activity, wifiOnly = s.uploadWifiOnly, chargingOnly = s.uploadChargingOnly)
        }
    }

    fun onConsentUpdated(monitoringConsented: Boolean) {
        val currentCap = container.consentStore.load().dailyActiveDataCapMb
        container.consentStore.saveConsent(monitoringConsented, false, currentCap, paused = false)
        if (monitoringConsented) {
            if (firstMissingPermission() != null) requestMissingPermissions()
            rescheduleUploadsIfConsented()
        } else {
            onOptOutAndClearLocalQueue()
        }
        refreshPermissionAndStates()
    }

    fun togglePause() {
        val nextPaused = monitorVm.onPauseToggled()
        if (nextPaused) {
            SamplingScheduler.cancelUploads(activity)
            stopCollectionService()
            container.collectionStateStore.markPaused(PauseReason.USER)
        } else if (container.consentStore.load().monitoringConsented) {
            rescheduleUploadsIfConsented()
        }
        refreshPermissionAndStates()
    }

    fun startCollectionService() {
        if (!container.collectionStateStore.beginStarting(container.consentStore.isCollectionAllowed(), firstMissingPermission())) {
            refreshPermissionAndStates()
            return
        }
        ContextCompat.startForegroundService(activity, Intent(activity, CollectionService::class.java))
    }

    fun stopCollectionService() {
        activity.startService(Intent(activity, CollectionService::class.java).setAction(CollectionService.ACTION_STOP))
        container.collectionStateStore.markStopped(StopReason.USER_STOPPED)
    }

    fun onOptOutAndClearLocalQueue() {
        container.consentStore.withdrawConsent()
        SamplingScheduler.cancelUploads(activity)
        stopCollectionService()
        container.sessionRotator.reset()
        CoroutineScope(Dispatchers.IO).launch {
            container.queueManager.clearAllUserRequested()
            withContext(Dispatchers.Main) { refreshPermissionAndStates() }
        }
    }

    fun observeUploadWork() {
        CoroutineScope(Dispatchers.Main).launch {
            WorkManager.getInstance(activity).getWorkInfosForUniqueWorkFlow("netsense_batch_upload").collect { infos ->
                refreshUploadState(isUploading = infos.any { it.state == WorkInfo.State.RUNNING })
            }
        }
    }

    fun refreshUploadState(isUploading: Boolean = false) {
        CoroutineScope(Dispatchers.IO).launch {
            val count = container.queueManager.count()
            val oldestMs = container.queueManager.oldestCreatedAtEpochMs()
            val ageMin = if (oldestMs != null) ((System.currentTimeMillis() - oldestMs) / 60_000L).coerceAtLeast(0L) else 0L
            val lastAck = container.storage.getLong(UploadCoordinator.KEY_LAST_ACK_AT_MS, 0L)
            val lastOutcome = container.storage.getString(UploadCoordinator.KEY_LAST_OUTCOME, null)?.let { runCatching { UploadOutcome.valueOf(it) }.getOrNull() }
            val lastErr = container.storage.getString(UploadCoordinator.KEY_LAST_ERROR_CODE, null)
            val configured = BuildConfig.INGEST_URL.isNotBlank() && BuildConfig.SUPABASE_ANON_KEY.isNotBlank()
            monitorVm.setUploadState(
                UploadStateMapper.resolve(lastOutcome, count, ageMin, isNetworkConnected(), isUploading, lastAck, lastErr, configured)
            )
        }
    }

    fun enqueueDebugTestEvent() {
        if (!BuildConfig.DEBUG) return
        val now = java.time.Instant.now()
        val ev = TelemetryEvent(
            eventTimeBucket = TimeBucket.floorTo15MinutesUtc(now), coarseCellId = "tv2nz4y",
            eventType = "signal_sample", networkType = "4g", deviceSessionId = container.sessionRotator.currentSessionId(),
            signalDbm = -95.0, rsrp = -95, rssi = -85, sinr = 8, measurementMethod = "passive",
        )
        CoroutineScope(Dispatchers.IO).launch {
            container.queueManager.enqueue(ev, consentStore = container.consentStore, nowEpochMs = now.toEpochMilli())
            withContext(Dispatchers.Main) { monitorVm.onDebugEventCreated(ev.eventId); refreshUploadState() }
        }
    }

    private fun isNetworkConnected(): Boolean {
        val cm = activity.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork ?: return false) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}
