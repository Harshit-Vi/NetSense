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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.netsense.rci.BuildConfig
import com.netsense.rci.R
import com.netsense.rci.map.CellSummariesRepository
import com.netsense.rci.map.ConnectivityLevel
import com.netsense.rci.map.MapLoadState
import com.netsense.rci.settings.UserSettings
import com.netsense.rci.storage.QueuedTelemetryEntity
import com.netsense.rci.telemetry.CollectionState
import com.netsense.rci.telemetry.UploadState
import com.netsense.rci.ui.insights.InsightsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun InsightsScreen(
    repository: CellSummariesRepository,
    insightsViewModel: InsightsViewModel? = null,
    prefix: String = insightsViewModel?.uiState?.collectAsState()?.value?.prefix ?: "tu9k2",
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
        Text(stringResource(R.string.insights_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        if (BuildConfig.IS_DEMO_FLAVOR) {
            Text("DEMO DATA — Synthetic fixtures", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
        }

        when (val state = loadState) {
            is MapLoadState.Loading -> Text(stringResource(R.string.insights_loading))
            is MapLoadState.Empty -> Text(stringResource(R.string.insights_empty, prefix))
            is MapLoadState.Error -> Text(stringResource(R.string.insights_error, state.message))
            is MapLoadState.Ready -> {
                val strong = state.cells.count { it.level == ConnectivityLevel.STRONG }
                val moderate = state.cells.count { it.level == ConnectivityLevel.MODERATE }
                val weak = state.cells.count { it.level == ConnectivityLevel.WEAK }
                val unknown = state.cells.count { it.level == ConnectivityLevel.UNKNOWN }
                val totalObs = state.cells.sumOf { it.observationCount }

                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(R.string.insights_region_summary, state.prefix, state.cells.size), fontWeight = FontWeight.SemiBold)
                        Text(stringResource(R.string.insights_level_counts, strong, moderate, weak, unknown))
                        Text(stringResource(R.string.insights_total_observations, totalObs), style = MaterialTheme.typography.bodySmall)
                        Text(stringResource(R.string.insights_data_as_of, state.dataAsOf ?: "unknown"), style = MaterialTheme.typography.bodySmall)
                    }
                }

                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(R.string.insights_how_to_read_title), fontWeight = FontWeight.SemiBold)
                        Text(
                            stringResource(R.string.insights_how_to_read_body),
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
                    Text(stringResource(R.string.insights_share_button))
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
            FilterChip(selected = selectedTab == "settings", onClick = { selectedTab = "settings" }, label = { Text(stringResource(R.string.more_tab_settings)) })
            FilterChip(selected = selectedTab == "inspector", onClick = { selectedTab = "inspector" }, label = { Text(stringResource(R.string.more_tab_inspector)) })
            FilterChip(selected = selectedTab == "contribution", onClick = { selectedTab = "contribution" }, label = { Text(stringResource(R.string.more_tab_contribution)) })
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
        Text(stringResource(R.string.inspector_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(
            stringResource(R.string.inspector_subtitle),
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
                Text(stringResource(R.string.inspector_export_json))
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
                Text(stringResource(R.string.inspector_delete_all))
            }
        }

        if (entities.isEmpty()) {
            Text(stringResource(R.string.inspector_empty), style = MaterialTheme.typography.bodyMedium)
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(entities, key = { it.eventId }) { entity ->
                    val decoded = TelemetryInspectorHelper.decode(entity)
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(stringResource(R.string.inspector_item_title, decoded.eventType, decoded.cellId), fontWeight = FontWeight.SemiBold)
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
        Text(stringResource(R.string.contribution_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.contribution_collection_state, collectionState::class.simpleName ?: "Unknown"))
                Text(stringResource(R.string.contribution_upload_state, uploadState::class.simpleName ?: "Unknown"))
                Text(stringResource(R.string.contribution_session_rotation, sessionWindowMinutes))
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
        Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(stringResource(R.string.settings_wifi_only), modifier = Modifier.weight(1f))
            Switch(checked = settings.uploadWifiOnly, onCheckedChange = onUpdateWifiOnly)
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(stringResource(R.string.settings_charging_only), modifier = Modifier.weight(1f))
            Switch(checked = settings.uploadChargingOnly, onCheckedChange = onUpdateChargingOnly)
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(stringResource(R.string.settings_low_data), modifier = Modifier.weight(1f))
            Switch(checked = settings.lowDataMode, onCheckedChange = onUpdateLowData)
        }

        Button(onClick = { syncStatus = onTriggerManualSync() }) {
            Text(stringResource(R.string.settings_sync_now))
        }
        syncStatus?.let {
            Text(it, style = MaterialTheme.typography.bodySmall)
        }

        Spacer(Modifier.height(4.dp))
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.settings_guidance_title), fontWeight = FontWeight.SemiBold)
                Text(
                    stringResource(R.string.settings_guidance_language),
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    stringResource(R.string.settings_guidance_battery),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}
