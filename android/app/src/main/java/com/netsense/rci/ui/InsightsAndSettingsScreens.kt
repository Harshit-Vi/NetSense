package com.netsense.rci.ui

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.netsense.rci.BuildConfig
import com.netsense.rci.map.CellSummariesRepository
import com.netsense.rci.map.ConnectivityLevel
import com.netsense.rci.map.MapLoadState
import com.netsense.rci.settings.UserSettings
import com.netsense.rci.storage.QueuedTelemetryEntity
import com.netsense.rci.telemetry.CollectionState
import com.netsense.rci.telemetry.UploadState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun InsightsScreen(
    repository: CellSummariesRepository,
    prefix: String = "tu9k2",
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var loadState by remember { mutableStateOf<MapLoadState>(MapLoadState.Loading) }

    LaunchedEffect(prefix) {
        loadState = withContext(Dispatchers.IO) {
            repository.loadPrefix(prefix, forceRefresh = true)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Area Insights", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        if (BuildConfig.IS_DEMO_FLAVOR) {
            Text("DEMO DATA — Synthetic fixtures", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
        }

        when (val state = loadState) {
            is MapLoadState.Loading -> Text("Loading public area aggregates...")
            is MapLoadState.Empty -> Text("No public aggregates available for '$prefix' yet (k >= 10 threshold required).")
            is MapLoadState.Error -> Text("Unable to load insights: ${state.message}")
            is MapLoadState.Ready -> {
                val strong = state.cells.count { it.level == ConnectivityLevel.STRONG }
                val moderate = state.cells.count { it.level == ConnectivityLevel.MODERATE }
                val weak = state.cells.count { it.level == ConnectivityLevel.WEAK }
                val unknown = state.cells.count { it.level == ConnectivityLevel.UNKNOWN }
                val totalObs = state.cells.sumOf { it.observationCount }

                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Region: ${state.prefix} (${state.cells.size} cells)", fontWeight = FontWeight.SemiBold)
                        Text("Strong: $strong • Moderate: $moderate • Weak: $weak • Unknown: $unknown")
                        Text("Total observations: $totalObs", style = MaterialTheme.typography.bodySmall)
                        Text("Data as of: ${state.dataAsOf ?: "unknown"}", style = MaterialTheme.typography.bodySmall)
                    }
                }

                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("How to read this", fontWeight = FontWeight.SemiBold)
                        Text(
                            "Levels combine median signal quality and connection drop lower bounds across >=10 distinct contributor sessions. " +
                                "Weak cells indicate handset-observed signal or drop issues, not confirmed tower congestion.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                Button(onClick = {
                    val summaryText = AreaSummaryShareFormatter.format(
                        prefix = state.prefix,
                        cells = state.cells,
                        dataAsOf = state.dataAsOf,
                        isDemoData = state.isDemoData
                    )
                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "NetSense Connectivity Summary (${state.prefix})")
                        putExtra(Intent.EXTRA_TEXT, summaryText)
                    }
                    context.startActivity(Intent.createChooser(sendIntent, "Share area summary"))
                }) {
                    Text("Share area summary")
                }
            }
        }
    }
}

@Composable
fun MoreToolsScreen(
    settings: UserSettings,
    collectionState: CollectionState,
    uploadState: UploadState,
    queuedEntitiesProvider: suspend () -> List<QueuedTelemetryEntity>,
    onDeleteAllQueued: suspend () -> Unit,
    onUpdateWifiOnly: (Boolean) -> Unit,
    onUpdateChargingOnly: (Boolean) -> Unit,
    onUpdateLowData: (Boolean) -> Unit,
    onTriggerManualSync: () -> String,
    sessionWindowMinutes: Long,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableStateOf("settings") }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = selectedTab == "settings", onClick = { selectedTab = "settings" }, label = { Text("Settings") })
            FilterChip(selected = selectedTab == "inspector", onClick = { selectedTab = "inspector" }, label = { Text("Inspector") })
            FilterChip(selected = selectedTab == "contribution", onClick = { selectedTab = "contribution" }, label = { Text("Contribution") })
        }

        when (selectedTab) {
            "inspector" -> InspectorPanel(
                queuedEntitiesProvider = queuedEntitiesProvider,
                onDeleteAllQueued = onDeleteAllQueued,
                modifier = Modifier.weight(1f)
            )
            "contribution" -> ContributionPanel(
                collectionState = collectionState,
                uploadState = uploadState,
                sessionWindowMinutes = sessionWindowMinutes,
                modifier = Modifier.weight(1f)
            )
            else -> SettingsPanel(
                settings = settings,
                onUpdateWifiOnly = onUpdateWifiOnly,
                onUpdateChargingOnly = onUpdateChargingOnly,
                onUpdateLowData = onUpdateLowData,
                onTriggerManualSync = onTriggerManualSync,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun InspectorPanel(
    queuedEntitiesProvider: suspend () -> List<QueuedTelemetryEntity>,
    onDeleteAllQueued: suspend () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var entities by remember { mutableStateOf<List<QueuedTelemetryEntity>>(emptyList()) }
    var refreshTick by remember { mutableStateOf(0) }

    LaunchedEffect(refreshTick) {
        entities = withContext(Dispatchers.IO) { queuedEntitiesProvider() }
    }

    Column(modifier = modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Local Telemetry Inspector", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(
            "Inspect every queued event before upload. No raw GPS or hardware IDs are ever stored.",
            style = MaterialTheme.typography.bodySmall
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    val jsonText = TelemetryInspectorHelper.exportQueueJson(entities)
                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "application/json"
                        putExtra(Intent.EXTRA_TEXT, jsonText)
                    }
                    context.startActivity(Intent.createChooser(sendIntent, "Export queued telemetry JSON"))
                },
                enabled = entities.isNotEmpty()
            ) {
                Text("Export JSON")
            }
            OutlinedButton(
                onClick = {
                    scope.launch(Dispatchers.IO) {
                        onDeleteAllQueued()
                        withContext(Dispatchers.Main) { refreshTick++ }
                    }
                },
                enabled = entities.isNotEmpty()
            ) {
                Text("Delete all")
            }
        }

        if (entities.isEmpty()) {
            Text("Offline queue is empty.", style = MaterialTheme.typography.bodyMedium)
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(entities, key = { it.eventId }) { entity ->
                    val decoded = TelemetryInspectorHelper.decode(entity)
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("${decoded.eventType} • Cell ${decoded.cellId}", fontWeight = FontWeight.SemiBold)
                            Text(
                                "Bucket: ${decoded.timeBucket} • Network: ${decoded.networkType.uppercase()} • " +
                                    "RSRP: ${decoded.rsrpDbm ?: "null"}",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                "Event: ${decoded.eventId.take(8)}... • Attempts: ${decoded.attemptCount}",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ContributionPanel(
    collectionState: CollectionState,
    uploadState: UploadState,
    sessionWindowMinutes: Long,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Local Contribution Summary", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Collection state: ${collectionState::class.simpleName}")
                Text("Upload state: ${uploadState::class.simpleName}")
                Text("Session rotation: every $sessionWindowMinutes min (ephemeral, local-only)")
                Text(
                    "NetSense tracks contribution state locally on your device only — there are no server-side user profiles or contributor leaderboards.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun SettingsPanel(
    settings: UserSettings,
    onUpdateWifiOnly: (Boolean) -> Unit,
    onUpdateChargingOnly: (Boolean) -> Unit,
    onUpdateLowData: (Boolean) -> Unit,
    onTriggerManualSync: () -> String,
    modifier: Modifier = Modifier
) {
    var syncStatus by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Sync & Battery Settings", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Upload on Wi-Fi only", modifier = Modifier.weight(1f))
            Switch(checked = settings.uploadWifiOnly, onCheckedChange = onUpdateWifiOnly)
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Upload only while charging", modifier = Modifier.weight(1f))
            Switch(checked = settings.uploadChargingOnly, onCheckedChange = onUpdateChargingOnly)
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Low-data mode (cache-first map)", modifier = Modifier.weight(1f))
            Switch(checked = settings.lowDataMode, onCheckedChange = onUpdateLowData)
        }

        Button(onClick = { syncStatus = onTriggerManualSync() }) {
            Text("Sync Now")
        }
        syncStatus?.let {
            Text(it, style = MaterialTheme.typography.bodySmall)
        }

        Spacer(Modifier.height(4.dp))
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Language & Battery Guidance", fontWeight = FontWeight.SemiBold)
                Text(
                    "App language follows Android per-app language settings (English & Hindi values-hi/ included).",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    "If background monitoring stops on aggressive OEM battery savers, allow unrestricted background activity for NetSense in Android App Info.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}
