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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.netsense.rci.battery.ConsentStore
import com.netsense.rci.battery.SamplingScheduler
import com.netsense.rci.battery.SharedPreferencesConsentStorage
import com.netsense.rci.map.CellSummariesRepository
import com.netsense.rci.map.ConnectivityMapScreen
import com.netsense.rci.map.HttpCellSummariesTransport
import com.netsense.rci.privacy.SessionRotator
import com.netsense.rci.privacy.TimeBucket
import com.netsense.rci.settings.AndroidPreferencesStorage
import com.netsense.rci.settings.SettingsStore
import com.netsense.rci.settings.UserSettings
import com.netsense.rci.storage.AppOfflineDatabase
import com.netsense.rci.storage.QueueManager
import com.netsense.rci.telemetry.CollectionService
import com.netsense.rci.telemetry.CollectionState
import com.netsense.rci.telemetry.CollectionStateStore
import com.netsense.rci.telemetry.PauseReason
import com.netsense.rci.telemetry.StopReason
import com.netsense.rci.telemetry.TelemetryEvent
import com.netsense.rci.telemetry.UploadCoordinator
import com.netsense.rci.telemetry.UploadOutcome
import com.netsense.rci.telemetry.UploadState
import com.netsense.rci.telemetry.UploadStateMapper
import com.netsense.rci.ui.InsightsScreen
import com.netsense.rci.ui.MoreToolsScreen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Duration

/**
 * Entry point using Jetpack Compose + persisted CollectionStateStore / UploadStateMapper
 * and Activity Result API permission sequencing (AND-01..07, AND-20..33).
 */
class MainActivity : ComponentActivity() {
    private lateinit var storage: SharedPreferencesConsentStorage
    private lateinit var consentStore: ConsentStore
    private lateinit var sessionRotator: SessionRotator
    private lateinit var collectionStateStore: CollectionStateStore
    private lateinit var settingsStore: SettingsStore
    private lateinit var cellRepository: CellSummariesRepository

    private val uploadStateFlow = MutableStateFlow<UploadState>(UploadState.Idle)
    private var consentedUi by mutableStateOf(false)
    private var pausedUi by mutableStateOf(false)
    private var missingPermUi by mutableStateOf<String?>(null)
    private var showSettingsRecoveryUi by mutableStateOf(false)
    private var debugTestEventIdUi by mutableStateOf<String?>(null)
    private var userSettingsUi by mutableStateOf(UserSettings())

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        refreshPermissionAndStates()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        storage = SharedPreferencesConsentStorage(this)
        consentStore = ConsentStore(storage)
        sessionRotator = SessionRotator(Duration.ofMinutes(SessionRotator.DEFAULT_WINDOW_MINUTES), storage)
        collectionStateStore = CollectionStateStore(storage)
        settingsStore = SettingsStore(AndroidPreferencesStorage(this))
        userSettingsUi = settingsStore.load()

        val baseSupabaseUrl = BuildConfig.INGEST_URL.substringBefore("/functions/v1").trimEnd('/')
        val transport = if (baseSupabaseUrl.isNotBlank()) {
            HttpCellSummariesTransport(baseSupabaseUrl, BuildConfig.SUPABASE_ANON_KEY)
        } else {
            null
        }
        cellRepository = CellSummariesRepository(
            cacheDir = java.io.File(cacheDir, "cell_summaries"),
            transport = transport
        )

        val current = consentStore.load()
        consentedUi = current.monitoringConsented
        pausedUi = consentStore.isPaused()
        if (!current.monitoringConsented) {
            val dao = AppOfflineDatabase.getInstance(this).telemetryDao()
            CoroutineScope(Dispatchers.IO).launch {
                QueueManager(dao).clearAllUserRequested()
            }
        }

        refreshPermissionAndStates()
        observeUploadWork()

        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    val collectionState by collectionStateStore.state.collectAsState()
                    val uploadState by uploadStateFlow.collectAsState()
                    val navController = rememberNavController()
                    val navBackStackEntry by navController.currentBackStackEntryAsState()
                    val currentRoute = navBackStackEntry?.destination?.route ?: "monitor"
                    val dao = remember { AppOfflineDatabase.getInstance(this@MainActivity).telemetryDao() }

                    Scaffold(
                        bottomBar = {
                            NavigationBar {
                                listOf(
                                    "monitor" to "Monitor",
                                    "map" to "Map",
                                    "insights" to "Insights",
                                    "more" to "More",
                                ).forEach { (route, label) ->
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
                        NavHost(
                            navController = navController,
                            startDestination = "monitor",
                            modifier = Modifier.padding(innerPadding),
                        ) {
                            composable("monitor") {
                                NetSenseHomeScreen(
                                    consented = consentedUi,
                                    paused = pausedUi,
                                    collectionState = collectionState,
                                    uploadState = uploadState,
                                    missingPermission = missingPermUi,
                                    showSettingsRecovery = showSettingsRecoveryUi,
                                    onConsentChanged = ::onConsentUpdated,
                                    onRequestPermissions = ::requestMissingPermissions,
                                    onOpenSettings = ::openAppSettings,
                                    onStartCollection = ::startCollectionService,
                                    onStopCollection = ::stopCollectionService,
                                    onTogglePause = ::togglePause,
                                    onWithdraw = ::onOptOutAndClearLocalQueue,
                                    debugTestEventId = debugTestEventIdUi,
                                    onCreateDebugTestEvent = if (BuildConfig.DEBUG) ::enqueueDebugTestEvent else null,
                                )
                            }
                            composable("map") {
                                ConnectivityMapScreen(repository = cellRepository)
                            }
                            composable("insights") {
                                InsightsScreen(repository = cellRepository)
                            }
                            composable("more") {
                                MoreToolsScreen(
                                    settings = userSettingsUi,
                                    collectionState = collectionState,
                                    uploadState = uploadState,
                                    queuedEntitiesProvider = { QueueManager(dao).dequeueBatch(100) },
                                    onDeleteAllQueued = {
                                        QueueManager(dao).clearAllUserRequested()
                                        refreshUploadState()
                                    },
                                    onUpdateWifiOnly = { enabled ->
                                        settingsStore.setUploadWifiOnly(enabled)
                                        userSettingsUi = settingsStore.load()
                                        rescheduleUploadsIfConsented()
                                    },
                                    onUpdateChargingOnly = { enabled ->
                                        settingsStore.setUploadChargingOnly(enabled)
                                        userSettingsUi = settingsStore.load()
                                        rescheduleUploadsIfConsented()
                                    },
                                    onUpdateLowData = { enabled ->
                                        settingsStore.setLowDataMode(enabled)
                                        userSettingsUi = settingsStore.load()
                                    },
                                    onTriggerManualSync = {
                                        if (SamplingScheduler.triggerImmediateSync(this@MainActivity, settingsStore)) {
                                            "Manual sync queued."
                                        } else {
                                            "Please wait ${settingsStore.remainingCooldownSeconds()}s before syncing again."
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
        collectionStateStore.reconcile(serviceRunning = false)
        refreshPermissionAndStates()
    }

    private fun refreshPermissionAndStates() {
        val missing = firstMissingPermission()
        missingPermUi = missing
        showSettingsRecoveryUi = missing != null && missingManifestPermission()?.let {
            !ActivityCompat.shouldShowRequestPermissionRationale(this, it)
        } == true
        if (missing != null && collectionStateStore.current() is CollectionState.Collecting) {
            collectionStateStore.markPermissionRequired(missing)
            stopCollectionService()
        }
        refreshUploadState()
    }

    private fun firstMissingPermission(): String? {
        if (!hasPermission(Manifest.permission.ACCESS_FINE_LOCATION)) return "precise_location"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !hasPermission(Manifest.permission.POST_NOTIFICATIONS)
        ) {
            return "notifications"
        }
        if (!hasPermission(Manifest.permission.READ_PHONE_STATE)) return "phone_state"
        return null
    }

    private fun missingManifestPermission(): String? = when (firstMissingPermission()) {
        "precise_location" -> Manifest.permission.ACCESS_FINE_LOCATION
        "notifications" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.POST_NOTIFICATIONS
        } else {
            null
        }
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
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                !hasPermission(Manifest.permission.POST_NOTIFICATIONS)
            ) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            } else if (!hasPermission(Manifest.permission.READ_PHONE_STATE)) {
                add(Manifest.permission.READ_PHONE_STATE)
            }
        }
        if (toRequest.isNotEmpty()) {
            permissionLauncher.launch(toRequest.toTypedArray())
        }
    }

    private fun openAppSettings() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", packageName, null),
        )
        startActivity(intent)
    }

    private fun rescheduleUploadsIfConsented() {
        if (consentStore.isCollectionAllowed() && BuildConfig.INGEST_URL.isNotBlank() && BuildConfig.SUPABASE_ANON_KEY.isNotBlank()) {
            val s = settingsStore.load()
            SamplingScheduler.schedulePeriodicUploads(
                this,
                wifiOnly = s.uploadWifiOnly,
                chargingOnly = s.uploadChargingOnly,
            )
        }
    }

    fun onConsentUpdated(monitoringConsented: Boolean) {
        val currentCap = consentStore.load().dailyActiveDataCapMb
        consentStore.saveConsent(
            monitoringConsented = monitoringConsented,
            activeTestsOptIn = false,
            dailyActiveDataCapMb = currentCap,
            paused = false,
        )
        consentedUi = monitoringConsented
        pausedUi = false
        if (monitoringConsented) {
            if (firstMissingPermission() != null) {
                requestMissingPermissions()
            }
            if (BuildConfig.INGEST_URL.isNotBlank() && BuildConfig.SUPABASE_ANON_KEY.isNotBlank()) {
                val s = settingsStore.load()
                SamplingScheduler.schedulePeriodicUploads(
                    this,
                    wifiOnly = s.uploadWifiOnly,
                    chargingOnly = s.uploadChargingOnly,
                )
            }
        } else {
            onOptOutAndClearLocalQueue()
        }
        refreshUploadState()
    }

    private fun togglePause() {
        val nextPaused = !consentStore.isPaused()
        consentStore.setPaused(nextPaused)
        pausedUi = nextPaused
        if (nextPaused) {
            SamplingScheduler.cancelUploads(this)
            stopCollectionService()
            collectionStateStore.markPaused(PauseReason.USER)
        } else if (consentStore.load().monitoringConsented) {
            val s = settingsStore.load()
            SamplingScheduler.schedulePeriodicUploads(
                this,
                wifiOnly = s.uploadWifiOnly,
                chargingOnly = s.uploadChargingOnly,
            )
            collectionStateStore.markStopped(StopReason.USER_STOPPED)
        }
        refreshUploadState()
    }

    private fun startCollectionService() {
        val missing = firstMissingPermission()
        if (!collectionStateStore.beginStarting(consentStore.isCollectionAllowed(), missing)) {
            refreshPermissionAndStates()
            return
        }
        val intent = Intent(this, CollectionService::class.java)
        ContextCompat.startForegroundService(this, intent)
    }

    private fun stopCollectionService() {
        val intent = Intent(this, CollectionService::class.java).setAction(CollectionService.ACTION_STOP)
        startService(intent)
        collectionStateStore.markStopped(StopReason.USER_STOPPED)
    }

    fun onOptOutAndClearLocalQueue() {
        consentStore.withdrawConsent()
        consentedUi = false
        pausedUi = false
        SamplingScheduler.cancelUploads(this)
        stopCollectionService()
        sessionRotator.reset()
        val dao = AppOfflineDatabase.getInstance(this).telemetryDao()
        CoroutineScope(Dispatchers.IO).launch {
            QueueManager(dao).clearAllUserRequested()
            withContext(Dispatchers.Main) {
                refreshUploadState()
            }
        }
    }

    private fun observeUploadWork() {
        CoroutineScope(Dispatchers.Main).launch {
            WorkManager.getInstance(this@MainActivity)
                .getWorkInfosForUniqueWorkFlow("netsense_batch_upload")
                .collect { infos ->
                    val uploading = infos.any { it.state == WorkInfo.State.RUNNING }
                    refreshUploadState(isUploading = uploading)
                }
        }
    }

    private fun refreshUploadState(isUploading: Boolean = false) {
        val dao = AppOfflineDatabase.getInstance(this).telemetryDao()
        CoroutineScope(Dispatchers.IO).launch {
            val queue = QueueManager(dao)
            val count = queue.count()
            val oldestMs = queue.oldestCreatedAtEpochMs()
            val ageMin = if (oldestMs != null) {
                ((System.currentTimeMillis() - oldestMs) / 60_000L).coerceAtLeast(0L)
            } else {
                0L
            }
            val lastAck = storage.getLong(UploadCoordinator.KEY_LAST_ACK_AT_MS, 0L)
            val lastOutcome = storage.getString(UploadCoordinator.KEY_LAST_OUTCOME, null)
                ?.let { runCatching { UploadOutcome.valueOf(it) }.getOrNull() }
            val lastErr = storage.getString(UploadCoordinator.KEY_LAST_ERROR_CODE, null)
            val configured = BuildConfig.INGEST_URL.isNotBlank() && BuildConfig.SUPABASE_ANON_KEY.isNotBlank()

            val resolved = UploadStateMapper.resolve(
                outcome = lastOutcome,
                queueCount = count,
                oldestAgeMin = ageMin,
                isNetworkConnected = isNetworkConnected(),
                isUploading = isUploading,
                lastAckAtMs = lastAck,
                lastErrorCode = lastErr,
                isConfigured = configured,
            )
            uploadStateFlow.value = resolved
        }
    }

    private fun enqueueDebugTestEvent() {
        if (!BuildConfig.DEBUG) return
        val now = java.time.Instant.now()
        val ev = TelemetryEvent(
            eventTimeBucket = TimeBucket.floorTo15MinutesUtc(now),
            coarseCellId = "tv2nz4y",
            eventType = "signal_sample",
            networkType = "4g",
            deviceSessionId = sessionRotator.currentSessionId(),
            signalDbm = -95.0,
            rsrp = -95,
            rssi = -85,
            sinr = 8,
            measurementMethod = "passive",
        )
        val dao = AppOfflineDatabase.getInstance(this).telemetryDao()
        CoroutineScope(Dispatchers.IO).launch {
            QueueManager(dao).enqueue(ev, consentStore = consentStore, nowEpochMs = now.toEpochMilli())
            withContext(Dispatchers.Main) {
                debugTestEventIdUi = ev.eventId
                refreshUploadState()
            }
        }
    }

    private fun isNetworkConnected(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}

@Composable
private fun NetSenseHomeScreen(
    consented: Boolean,
    paused: Boolean,
    collectionState: CollectionState,
    uploadState: UploadState,
    missingPermission: String?,
    showSettingsRecovery: Boolean,
    onConsentChanged: (Boolean) -> Unit,
    onRequestPermissions: () -> Unit,
    onOpenSettings: () -> Unit,
    onStartCollection: () -> Unit,
    onStopCollection: () -> Unit,
    onTogglePause: () -> Unit,
    onWithdraw: () -> Unit,
    debugTestEventId: String?,
    onCreateDebugTestEvent: (() -> Unit)?,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(text = stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall)
        if (BuildConfig.IS_DEMO_FLAVOR) {
            Text(text = "DEMO DATA", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error)
        }
        Text(text = stringResource(R.string.consent_disclosure), style = MaterialTheme.typography.bodyMedium)

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(text = formatCollectionLabel(collectionState), style = MaterialTheme.typography.titleSmall)
                Text(text = formatUploadLabel(uploadState), style = MaterialTheme.typography.bodySmall)
            }
        }

        if (missingPermission != null) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val rationaleRes = when (missingPermission) {
                        "notifications" -> R.string.rationale_notifications
                        "phone_state" -> R.string.rationale_phone_state
                        else -> R.string.rationale_location
                    }
                    Text(text = stringResource(rationaleRes), style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onRequestPermissions) {
                            Text(stringResource(R.string.action_grant_permissions))
                        }
                        if (showSettingsRecovery) {
                            OutlinedButton(onClick = onOpenSettings) {
                                Text(stringResource(R.string.action_open_settings))
                            }
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.consent_toggle_label),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
            )
            Switch(checked = consented, onCheckedChange = onConsentChanged)
        }

        val isRunning = collectionState is CollectionState.Collecting || collectionState is CollectionState.Starting
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = if (isRunning) onStopCollection else onStartCollection,
                enabled = consented && !paused && missingPermission == null,
            ) {
                Text(
                    stringResource(
                        if (isRunning) R.string.action_stop_collection else R.string.action_start_collection,
                    ),
                )
            }
            OutlinedButton(onClick = onTogglePause, enabled = consented) {
                Text(
                    stringResource(
                        if (paused) R.string.action_resume_collection else R.string.action_pause_collection,
                    ),
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))
        OutlinedButton(onClick = onWithdraw) {
            Text(stringResource(R.string.action_withdraw_consent))
        }

        if (onCreateDebugTestEvent != null) {
            OutlinedButton(onClick = onCreateDebugTestEvent, enabled = consented) {
                Text("Create test event (Debug)")
            }
            debugTestEventId?.let { uuid ->
                Text(text = "Debug event_id: $uuid", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun formatCollectionLabel(state: CollectionState): String = when (state) {
    is CollectionState.Stopped -> when (state.reason) {
        StopReason.NEVER_STARTED -> stringResource(R.string.status_collection_stopped_never)
        StopReason.USER_STOPPED -> stringResource(R.string.status_collection_stopped_user)
        StopReason.INTERRUPTED -> stringResource(R.string.status_collection_stopped_interrupted)
    }
    is CollectionState.Starting -> stringResource(R.string.status_collection_starting)
    is CollectionState.Collecting -> stringResource(R.string.status_collection_collecting)
    is CollectionState.Paused -> stringResource(R.string.status_collection_paused)
    is CollectionState.PermissionRequired -> stringResource(R.string.status_collection_permission_required, state.missing)
    is CollectionState.Error -> stringResource(R.string.status_collection_error, state.code)
}

@Composable
private fun formatUploadLabel(state: UploadState): String = when (state) {
    UploadState.Idle -> stringResource(R.string.status_upload_idle)
    is UploadState.WaitingForNetwork -> stringResource(R.string.status_upload_waiting_network)
    is UploadState.Queued -> stringResource(R.string.status_upload_queued, state.count, state.oldestAgeMin)
    is UploadState.Uploading -> stringResource(R.string.status_upload_uploading)
    is UploadState.Synced -> stringResource(R.string.status_upload_synced)
    is UploadState.UploadError -> stringResource(R.string.status_upload_error, state.code)
    UploadState.ConfigurationError -> stringResource(R.string.status_upload_config_error)
}
