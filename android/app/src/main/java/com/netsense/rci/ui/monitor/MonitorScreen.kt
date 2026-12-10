package com.netsense.rci.ui.monitor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.netsense.rci.BuildConfig
import com.netsense.rci.R
import com.netsense.rci.telemetry.CollectionState
import com.netsense.rci.telemetry.StopReason
import com.netsense.rci.telemetry.UploadState

@Composable
fun NetSenseHomeScreen(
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
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() },
        )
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
                        Button(onClick = onRequestPermissions, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                            Text(stringResource(R.string.action_grant_permissions))
                        }
                        if (showSettingsRecovery) {
                            OutlinedButton(onClick = onOpenSettings, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                                Text(stringResource(R.string.action_open_settings))
                            }
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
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
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) {
                Text(
                    stringResource(
                        if (isRunning) R.string.action_stop_collection else R.string.action_start_collection,
                    ),
                )
            }
            OutlinedButton(
                onClick = onTogglePause,
                enabled = consented,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) {
                Text(
                    stringResource(
                        if (paused) R.string.action_resume_collection else R.string.action_pause_collection,
                    ),
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))
        OutlinedButton(onClick = onWithdraw, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
            Text(stringResource(R.string.action_withdraw_consent))
        }

        if (onCreateDebugTestEvent != null) {
            OutlinedButton(
                onClick = onCreateDebugTestEvent,
                enabled = consented,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) {
                Text("Create test event (Debug)")
            }
            debugTestEventId?.let { uuid ->
                Text(text = "Debug event_id: $uuid", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
fun formatCollectionLabel(state: CollectionState): String = when (state) {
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
fun formatUploadLabel(state: UploadState): String = when (state) {
    UploadState.Idle -> stringResource(R.string.status_upload_idle)
    is UploadState.WaitingForNetwork -> stringResource(R.string.status_upload_waiting_network)
    is UploadState.Queued -> stringResource(R.string.status_upload_queued, state.count, state.oldestAgeMin)
    is UploadState.Uploading -> stringResource(R.string.status_upload_uploading)
    is UploadState.Synced -> stringResource(R.string.status_upload_synced)
    is UploadState.UploadError -> stringResource(R.string.status_upload_error, state.code)
    UploadState.ConfigurationError -> stringResource(R.string.status_upload_config_error)
}
