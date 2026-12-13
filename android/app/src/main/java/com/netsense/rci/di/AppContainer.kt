package com.netsense.rci.di

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.CreationExtras
import com.netsense.rci.BuildConfig
import com.netsense.rci.battery.ConsentStore
import com.netsense.rci.battery.SharedPreferencesConsentStorage
import com.netsense.rci.map.CellSummariesRepository
import com.netsense.rci.map.HttpCellSummariesTransport
import com.netsense.rci.privacy.SessionRotator
import com.netsense.rci.settings.AndroidPreferencesStorage
import com.netsense.rci.settings.SettingsStore
import com.netsense.rci.storage.AppOfflineDatabase
import com.netsense.rci.storage.QueueManager
import com.netsense.rci.telemetry.CollectionStateStore
import com.netsense.rci.ui.insights.InsightsViewModel
import com.netsense.rci.ui.inspector.InspectorViewModel
import com.netsense.rci.ui.map.MapViewModel
import com.netsense.rci.ui.monitor.MonitorViewModel
import com.netsense.rci.ui.settings.SettingsViewModel
import java.io.File
import java.time.Duration

/** Manual DI container for NetSense Android components (OD-5). */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    val storage = SharedPreferencesConsentStorage(appContext)
    val consentStore = ConsentStore(storage)
    val sessionRotator = SessionRotator(Duration.ofMinutes(SessionRotator.DEFAULT_WINDOW_MINUTES), storage)
    val collectionStateStore = CollectionStateStore(storage)
    val settingsStore = SettingsStore(AndroidPreferencesStorage(appContext))
    val dao = AppOfflineDatabase.getInstance(appContext).telemetryDao()
    val queueManager = QueueManager(dao)

    val cellRepository: CellSummariesRepository by lazy {
        val baseSupabaseUrl = BuildConfig.INGEST_URL.substringBefore("/functions/v1").trimEnd('/')
        val transport = if (baseSupabaseUrl.isNotBlank()) {
            HttpCellSummariesTransport(baseSupabaseUrl, BuildConfig.SUPABASE_ANON_KEY)
        } else {
            null
        }
        CellSummariesRepository(
            cacheDir = File(appContext.cacheDir, "cell_summaries"),
            transport = transport,
        )
    }

    val viewModelFactory: ViewModelProvider.Factory = object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
            val savedState = extras.createSavedStateHandle()
            return when {
                modelClass.isAssignableFrom(MonitorViewModel::class.java) ->
                    MonitorViewModel(consentStore, collectionStateStore, savedState) as T
                modelClass.isAssignableFrom(MapViewModel::class.java) ->
                    MapViewModel(cellRepository, savedState) as T
                modelClass.isAssignableFrom(InsightsViewModel::class.java) ->
                    InsightsViewModel(cellRepository, savedState) as T
                modelClass.isAssignableFrom(SettingsViewModel::class.java) ->
                    SettingsViewModel(settingsStore) as T
                modelClass.isAssignableFrom(InspectorViewModel::class.java) ->
                    InspectorViewModel(queueManager) as T
                else -> throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
            }
        }
    }
}
