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
        settingsVm = vmProvider[SettingsViewModel::class.java]
        inspectorVm = vmProvider[InspectorViewModel::class.java]
        controller = MainActivityController(this, container, monitorVm) { perms -> permissionLauncher.launch(perms) }

        if (!container.consentStore.load().monitoringConsented) {
            CoroutineScope(Dispatchers.IO).launch { container.queueManager.clearAllUserRequested() }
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
                                    ui.consented, ui.paused, collectionState, ui.uploadState, ui.missingPermission, ui.showSettingsRecovery,
                                    controller::onConsentUpdated, controller::requestMissingPermissions, controller::openAppSettings,
                                    controller::startCollectionService, controller::stopCollectionService, controller::togglePause,
                                    controller::onOptOutAndClearLocalQueue, ui.debugTestEventId,
                                    if (BuildConfig.DEBUG) controller::enqueueDebugTestEvent else null,
                                )
                            }
                            composable("map") {
                                val _mapState by mapVm.uiState.collectAsState()
                                ConnectivityMapScreen(repository = container.cellRepository)
                            }
                            composable("insights") { InsightsScreen(repository = container.cellRepository) }
                            composable("more") {
                                val _queued by inspectorVm.queued.collectAsState()
                                MoreToolsScreen(
                                    settings = userSettings, collectionState = collectionState, uploadState = ui.uploadState,
                                    queuedEntitiesProvider = { container.queueManager.dequeueBatch(100) },
                                    onDeleteAllQueued = { container.queueManager.clearAllUserRequested(); controller.refreshUploadState() },
                                    onUpdateWifiOnly = { enabled -> settingsVm.setWifiOnly(enabled); controller.rescheduleUploadsIfConsented() },
                                    onUpdateChargingOnly = { enabled -> settingsVm.setChargingOnly(enabled); controller.rescheduleUploadsIfConsented() },
                                    onUpdateLowData = { enabled -> settingsVm.setLowDataMode(enabled) },
                                    onTriggerManualSync = {
                                        if (SamplingScheduler.triggerImmediateSync(this@MainActivity, container.settingsStore)) "Manual sync queued."
                                        else "Please wait ${container.settingsStore.remainingCooldownSeconds()}s before syncing again."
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
