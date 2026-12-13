package com.netsense.rci

import android.os.Bundle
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
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.netsense.rci.battery.SamplingScheduler
import com.netsense.rci.di.AppContainer
import com.netsense.rci.map.ConnectivityMapScreen
import com.netsense.rci.privacy.SessionRotator
import com.netsense.rci.ui.InsightsScreen
import com.netsense.rci.ui.MoreToolsScreen
import com.netsense.rci.ui.insights.InsightsViewModel
import com.netsense.rci.ui.inspector.InspectorViewModel
import com.netsense.rci.ui.map.MapViewModel
import com.netsense.rci.ui.monitor.MainActivityController
import com.netsense.rci.ui.monitor.MonitorViewModel
import com.netsense.rci.ui.monitor.NetSenseHomeScreen
import com.netsense.rci.ui.settings.SettingsViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Entry point wiring AppContainer, ViewModelProvider ViewModels, and Compose Navigation. */
class MainActivity : ComponentActivity() {
    private lateinit var container: AppContainer
    private lateinit var controller: MainActivityController
    private lateinit var monitorVm: MonitorViewModel
    private lateinit var mapVm: MapViewModel
    private lateinit var insightsVm: InsightsViewModel
    private lateinit var settingsVm: SettingsViewModel
    private lateinit var inspectorVm: InspectorViewModel

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { controller.refreshPermissionAndStates() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        container = AppContainer(this)
        val vmProvider = ViewModelProvider(this, container.viewModelFactory)
        monitorVm = vmProvider[MonitorViewModel::class.java]
        mapVm = vmProvider[MapViewModel::class.java]
        insightsVm = vmProvider[InsightsViewModel::class.java]
        settingsVm = vmProvider[SettingsViewModel::class.java]
        inspectorVm = vmProvider[InspectorViewModel::class.java]
        controller = MainActivityController(this, container, monitorVm) { perms -> permissionLauncher.launch(perms) }
        if (!container.consentStore.load().monitoringConsented) {
            CoroutineScope(Dispatchers.IO).launch { inspectorVm.deleteAllQueued() }
        }
        controller.refreshPermissionAndStates()
        controller.observeUploadWork()
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    val ui by monitorVm.uiState.collectAsState()
                    val userSettings by settingsVm.settings.collectAsState()
                    val collectionState by container.collectionStateStore.state.collectAsState()
                    val navController = rememberNavController()
                    val currentRoute = navController.currentBackStackEntryAsState().value?.destination?.route ?: "monitor"
                    Scaffold(
                        bottomBar = {
                            NavigationBar {
                                listOf(
                                    "monitor" to stringResource(R.string.nav_monitor),
                                    "map" to stringResource(R.string.nav_map),
                                    "insights" to stringResource(R.string.nav_insights),
                                    "more" to stringResource(R.string.nav_more),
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
                        NavHost(navController, startDestination = "monitor", modifier = Modifier.padding(innerPadding)) {
                            composable("monitor") {
                                NetSenseHomeScreen(
                                    ui.consented, ui.paused, collectionState, ui.uploadState, ui.missingPermission, ui.showSettingsRecovery,
                                    controller::onConsentUpdated, controller::requestMissingPermissions, controller::openAppSettings,
                                    controller::startCollectionService, controller::stopCollectionService, controller::togglePause,
                                    controller::onOptOutAndClearLocalQueue, ui.debugTestEventId,
                                    if (BuildConfig.DEBUG) controller::enqueueDebugTestEvent else null,
                                )
                            }
                            composable("map") { ConnectivityMapScreen(repository = container.cellRepository, mapViewModel = mapVm) }
                            composable("insights") { InsightsScreen(repository = container.cellRepository, insightsViewModel = insightsVm) }
                            composable("more") {
                                MoreToolsScreen(
                                    settings = userSettings, collectionState = collectionState, uploadState = ui.uploadState,
                                    queuedEntitiesProvider = { inspectorVm.refresh(); inspectorVm.queued.value },
                                    onDeleteAllQueued = { inspectorVm.deleteAllQueued(); controller.refreshUploadState() },
                                    onUpdateWifiOnly = { enabled -> settingsVm.setWifiOnly(enabled); controller.rescheduleUploadsIfConsented() },
                                    onUpdateChargingOnly = { enabled -> settingsVm.setChargingOnly(enabled); controller.rescheduleUploadsIfConsented() },
                                    onUpdateLowData = { enabled -> settingsVm.setLowDataMode(enabled) },
                                    onTriggerManualSync = {
                                        if (SamplingScheduler.triggerImmediateSync(this@MainActivity, container.settingsStore)) getString(R.string.settings_manual_sync_queued)
                                        else getString(R.string.settings_manual_sync_cooldown, container.settingsStore.remainingCooldownSeconds())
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
        controller.refreshPermissionAndStates()
    }
}
