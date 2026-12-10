package com.netsense.rci

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.netsense.rci.battery.SamplingScheduler
import com.netsense.rci.di.AppContainer
import com.netsense.rci.map.ConnectivityMapScreen
import com.netsense.rci.privacy.SessionRotator
import com.netsense.rci.privacy.TimeBucket
import com.netsense.rci.telemetry.CollectionService
import com.netsense.rci.telemetry.CollectionState
import com.netsense.rci.telemetry.PauseReason
import com.netsense.rci.telemetry.StopReason
import com.netsense.rci.telemetry.TelemetryEvent
import com.netsense.rci.telemetry.UploadCoordinator
import com.netsense.rci.telemetry.UploadOutcome
import com.netsense.rci.telemetry.UploadStateMapper
import com.netsense.rci.ui.InsightsScreen
import com.netsense.rci.ui.MoreToolsScreen
import com.netsense.rci.ui.monitor.MonitorViewModel
import com.netsense.rci.ui.monitor.NetSenseHomeScreen
import com.netsense.rci.ui.settings.SettingsViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Entry point wiring AppContainer, ViewModels and Compose Navigation.
 */
class MainActivity : ComponentActivity() {
    private lateinit var container: AppContainer
    private lateinit var monitorVm: MonitorViewModel
    private lateinit var settingsVm: SettingsViewModel

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { refreshPermissionAndStates() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        container = AppContainer(this)
        monitorVm = MonitorViewModel(container.consentStore, container.collectionStateStore)
        settingsVm = SettingsViewModel(container.settingsStore)

        if (!container.consentStore.load().monitoringConsented) {
            CoroutineScope(Dispatchers.IO).launch { container.queueManager.clearAllUserRequested() }
        }

        refreshPermissionAndStates()
        observeUploadWork()

        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    val ui by monitorVm.uiState.collectAsState()
                    val userSettings by settingsVm.settings.collectAsState()
                    val collectionState by container.collectionStateStore.state.collectAsState()
                    val navController = rememberNavController()
                    val navBackStackEntry by navController.currentBackStackEntryAsState()
                    val currentRoute = navBackStackEntry?.destination?.route ?: "monitor"

                    Scaffold(
                        bottomBar = {
                            NavigationBar {
                                listOf("monitor" to "Monitor", "map" to "Map", "insights" to "Insights", "more" to "More")
                                    .forEach { (route, label) ->
                                        NavigationBarItem(
                                            selected = currentRoute == route,
                                            onClick = {
                                                navController.navigate(route) {
                                                    popUpTo("monitor") { saveState = true }
                                                    launchSingleTop = true
                                                    restoreState = true
                                                }
                                            },
                                            icon = { Text(label.take(1)) },
                                            label = { Text(label) },
                                        )
                                    }
                            }
                        },
                    ) { innerPadding ->
                        NavHost(navController, startDestination = "monitor", modifier = Modifier.padding(innerPadding)) {
                            composable("monitor") {
                                NetSenseHomeScreen(
                                    consented = ui.consented,
                                    paused = ui.paused,
                                    collectionState = collectionState,
                                    uploadState = ui.uploadState,
                                    missingPermission = ui.missingPermission,
                                    showSettingsRecovery = ui.showSettingsRecovery,
                                    onConsentChanged = ::onConsentUpdated,
                                    onRequestPermissions = ::requestMissingPermissions,
                                    onOpenSettings = ::openAppSettings,
                                    onStartCollection = ::startCollectionService,
                                    onStopCollection = ::stopCollectionService,
                                    onTogglePause = ::togglePause,
                                    onWithdraw = ::onOptOutAndClearLocalQueue,
                                    debugTestEventId = ui.debugTestEventId,
                                    onCreateDebugTestEvent = if (BuildConfig.DEBUG) ::enqueueDebugTestEvent else null,
                                )
                            }
                            composable("map") { ConnectivityMapScreen(repository = container.cellRepository) }
                            composable("insights") { InsightsScreen(repository = container.cellRepository) }
                            composable("more") {
                                MoreToolsScreen(
                                    settings = userSettings,
                                    collectionState = collectionState,
                                    uploadState = ui.uploadState,
                                    queuedEntitiesProvider = { container.queueManager.dequeueBatch(100) },
                                    onDeleteAllQueued = {
                                        container.queueManager.clearAllUserRequested()
                                        refreshUploadState()
                                    },
                                    onUpdateWifiOnly = { enabled -> settingsVm.setWifiOnly(enabled); rescheduleUploadsIfConsented() },
                                    onUpdateChargingOnly = { enabled -> settingsVm.setChargingOnly(enabled); rescheduleUploadsIfConsented() },
                                    onUpdateLowData = { enabled -> settingsVm.setLowDataMode(enabled) },
                                    onTriggerManualSync = {
                                        if (SamplingScheduler.triggerImmediateSync(this@MainActivity, container.settingsStore)) {
                                            "Manual sync queued."
                                        } else {
                                            "Please wait ${container.settingsStore.remainingCooldownSeconds()}s before syncing again."
                                        }
                                    },
                                    sessionWindowMinutes = SessionRotator.DEFAULT_WINDOW_MINUTES,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        container.collectionStateStore.reconcile(serviceRunning = false)
        refreshPermissionAndStates()
    }

    private fun refreshPermissionAndStates() {
        val missing = firstMissingPermission()
        val showRecovery = missing != null && missingManifestPermission()?.let {
            !ActivityCompat.shouldShowRequestPermissionRationale(this, it)
        } == true
        if (missing != null && container.collectionStateStore.current() is CollectionState.Collecting) {
            container.collectionStateStore.markPermissionRequired(missing)
            stopCollectionService()
        }
        monitorVm.syncFromStores(missing, showRecovery, monitorVm.uiState.value.uploadState)
        refreshUploadState()
    }

    private fun firstMissingPermission(): String? {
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
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    private fun requestMissingPermissions() {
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
        if (toRequest.isNotEmpty()) permissionLauncher.launch(toRequest.toTypedArray())
    }

    private fun openAppSettings() {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
    }

    private fun rescheduleUploadsIfConsented() {
        if (container.consentStore.isCollectionAllowed() && BuildConfig.INGEST_URL.isNotBlank() && BuildConfig.SUPABASE_ANON_KEY.isNotBlank()) {
            val s = container.settingsStore.load()
            SamplingScheduler.schedulePeriodicUploads(this, wifiOnly = s.uploadWifiOnly, chargingOnly = s.uploadChargingOnly)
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

    private fun togglePause() {
        val nextPaused = monitorVm.onPauseToggled()
        if (nextPaused) {
            SamplingScheduler.cancelUploads(this)
            stopCollectionService()
            container.collectionStateStore.markPaused(PauseReason.USER)
        } else if (container.consentStore.load().monitoringConsented) {
            rescheduleUploadsIfConsented()
        }
        refreshPermissionAndStates()
    }

    private fun startCollectionService() {
        if (!container.collectionStateStore.beginStarting(container.consentStore.isCollectionAllowed(), firstMissingPermission())) {
            refreshPermissionAndStates()
            return
        }
        ContextCompat.startForegroundService(this, Intent(this, CollectionService::class.java))
    }

    private fun stopCollectionService() {
        startService(Intent(this, CollectionService::class.java).setAction(CollectionService.ACTION_STOP))
        container.collectionStateStore.markStopped(StopReason.USER_STOPPED)
    }

    fun onOptOutAndClearLocalQueue() {
        container.consentStore.withdrawConsent()
        SamplingScheduler.cancelUploads(this)
        stopCollectionService()
        container.sessionRotator.reset()
        CoroutineScope(Dispatchers.IO).launch {
            container.queueManager.clearAllUserRequested()
            withContext(Dispatchers.Main) { refreshPermissionAndStates() }
        }
    }

    private fun observeUploadWork() {
        CoroutineScope(Dispatchers.Main).launch {
            WorkManager.getInstance(this@MainActivity).getWorkInfosForUniqueWorkFlow("netsense_batch_upload").collect { infos ->
                refreshUploadState(isUploading = infos.any { it.state == WorkInfo.State.RUNNING })
            }
        }
    }

    private fun refreshUploadState(isUploading: Boolean = false) {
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

    private fun enqueueDebugTestEvent() {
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
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork ?: return false) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}
