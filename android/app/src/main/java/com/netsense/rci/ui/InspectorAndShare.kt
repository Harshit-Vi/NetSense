package com.netsense.rci.ui

import com.netsense.rci.map.ConnectivityCellSummary
import com.netsense.rci.map.ConnectivityLevel
import com.netsense.rci.storage.QueuedTelemetryEntity
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class DecodedInspectorItem(
    val eventId: String,
    val eventType: String,
    val cellId: String,
    val timeBucket: String,
    val networkType: String,
    val rsrpDbm: Int?,
    val attemptCount: Int,
    val rawPayloadJson: String
)

object TelemetryInspectorHelper {
    fun decode(entity: QueuedTelemetryEntity): DecodedInspectorItem {
        return runCatching {
            val obj = Json.parseToJsonElement(entity.payloadJson).jsonObject
            DecodedInspectorItem(
                eventId = obj["event_id"]?.jsonPrimitive?.contentOrNull ?: entity.eventId,
                eventType = obj["event_type"]?.jsonPrimitive?.contentOrNull ?: "unknown",
                cellId = obj["cell_id"]?.jsonPrimitive?.contentOrNull ?: "unknown",
                timeBucket = obj["time_bucket"]?.jsonPrimitive?.contentOrNull ?: "unknown",
                networkType = obj["network_type"]?.jsonPrimitive?.contentOrNull ?: "unknown",
                rsrpDbm = obj["rsrp_dbm"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.intOrNull,
                attemptCount = entity.attemptCount,
                rawPayloadJson = entity.payloadJson
            )
        }.getOrElse {
            DecodedInspectorItem(
                eventId = entity.eventId,
                eventType = "unparsed",
                cellId = "unknown",
                timeBucket = "unknown",
                networkType = "unknown",
                rsrpDbm = null,
                attemptCount = entity.attemptCount,
                rawPayloadJson = entity.payloadJson
            )
        }
    }

    fun exportQueueJson(entities: List<QueuedTelemetryEntity>): String {
        val arr = buildJsonArray {
            entities.forEach { entity ->
                runCatching { Json.parseToJsonElement(entity.payloadJson) }.getOrNull()?.let { add(it) }
            }
        }
        return arr.toString()
    }
}

/**
 * Formats a privacy-safe plain-text summary from public cell aggregates (RPT-03).
 * Never emits precise coordinates, session IDs, or device identifiers.
 */
object AreaSummaryShareFormatter {
    fun format(
        prefix: String,
        cells: List<ConnectivityCellSummary>,
        dataAsOf: String?,
        isDemoData: Boolean = false
    ): String {
        val strong = cells.count { it.level == ConnectivityLevel.STRONG }
        val moderate = cells.count { it.level == ConnectivityLevel.MODERATE }
        val weak = cells.count { it.level == ConnectivityLevel.WEAK }
        val unknown = cells.count { it.level == ConnectivityLevel.UNKNOWN }
        val totalObs = cells.sumOf { it.observationCount }
        val rulesVersion = cells.firstOrNull()?.rulesVersion ?: "conn-rules-v1"

        return buildString {
            if (isDemoData) appendLine("[DEMO DATA - SYNTHETIC FIXTURES]")
            appendLine("NetSense Area Connectivity Summary (Prefix: $prefix)")
            appendLine("Cells summarized: ${cells.size} (Observations: $totalObs)")
            appendLine("Levels -> Strong: $strong | Moderate: $moderate | Weak: $weak | Unknown: $unknown")
            appendLine("Data as of: ${dataAsOf ?: "unknown"} | Rules: $rulesVersion")
            appendLine("Caveat: Crowdsourced handset observations only; reflects k>=10 privacy-protected aggregates, not confirmed tower congestion.")
        }.trim()
    }
}
