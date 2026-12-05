package com.netsense.rci.map

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

enum class ConnectivityLevel(val wireValue: String) {
    STRONG("strong"),
    MODERATE("moderate"),
    WEAK("weak"),
    UNKNOWN("unknown");

    fun displayLabel(): String = when (this) {
        STRONG -> "Strong"
        MODERATE -> "Moderate"
        WEAK -> "Weak"
        UNKNOWN -> "Unknown"
    }

    companion object {
        fun fromWire(value: String): ConnectivityLevel =
            entries.firstOrNull { it.wireValue == value } ?: UNKNOWN
    }
}

enum class EvidenceStrength(val wireValue: String) {
    HIGH("high"),
    MEDIUM("medium"),
    LOW("low");

    companion object {
        fun fromWire(value: String): EvidenceStrength =
            entries.firstOrNull { it.wireValue == value } ?: LOW
    }
}

data class ConnectivityCellSummary(
    val contractVersion: String = "1.0",
    val cellId: String,
    val precision: Int,
    val networkType: String,
    val operatorClass: String,
    val level: ConnectivityLevel,
    val levelReason: String,
    val evidenceStrength: EvidenceStrength,
    val observationCount: Int,
    val windowCount: Int,
    val periodStart: String,
    val periodEnd: String,
    val lastWindowEnd: String,
    val rsrpMedian: Double? = null,
    val rsrqMedian: Double? = null,
    val sinrMedian: Double? = null,
    val dropRatio: Double? = null,
    val dropRatioLowerBound: Double? = null,
    val rulesVersion: String,
    val generatedAt: String
) {
    fun toJsonObject(): JsonObject = buildJsonObject {
        put("contract_version", contractVersion)
        put("cell_id", cellId)
        put("precision", precision)
        put("network_type", networkType)
        put("operator_class", operatorClass)
        put("level", level.wireValue)
        put("level_reason", levelReason)
        put("evidence_strength", evidenceStrength.wireValue)
        put("observation_count", observationCount)
        put("window_count", windowCount)
        put("period_start", periodStart)
        put("period_end", periodEnd)
        put("last_window_end", lastWindowEnd)
        put("rsrp_median", rsrpMedian?.let(::JsonPrimitive) ?: JsonNull)
        put("rsrq_median", rsrqMedian?.let(::JsonPrimitive) ?: JsonNull)
        put("sinr_median", sinrMedian?.let(::JsonPrimitive) ?: JsonNull)
        put("drop_ratio", dropRatio?.let(::JsonPrimitive) ?: JsonNull)
        put("drop_ratio_lower_bound", dropRatioLowerBound?.let(::JsonPrimitive) ?: JsonNull)
        put("rules_version", rulesVersion)
        put("generated_at", generatedAt)
    }

    companion object {
        private fun optDoubleOrNull(obj: JsonObject, key: String): Double? =
            obj[key]?.takeUnless { it is JsonNull }?.jsonPrimitive?.doubleOrNull

        fun fromJsonObject(obj: JsonObject): ConnectivityCellSummary = ConnectivityCellSummary(
            contractVersion = obj["contract_version"]?.jsonPrimitive?.contentOrNull ?: "1.0",
            cellId = obj.getValue("cell_id").jsonPrimitive.content,
            precision = obj.getValue("precision").jsonPrimitive.int,
            networkType = obj.getValue("network_type").jsonPrimitive.content,
            operatorClass = obj.getValue("operator_class").jsonPrimitive.content,
            level = ConnectivityLevel.fromWire(obj.getValue("level").jsonPrimitive.content),
            levelReason = obj.getValue("level_reason").jsonPrimitive.content,
            evidenceStrength = EvidenceStrength.fromWire(obj.getValue("evidence_strength").jsonPrimitive.content),
            observationCount = obj.getValue("observation_count").jsonPrimitive.int,
            windowCount = obj.getValue("window_count").jsonPrimitive.int,
            periodStart = obj.getValue("period_start").jsonPrimitive.content,
            periodEnd = obj.getValue("period_end").jsonPrimitive.content,
            lastWindowEnd = obj.getValue("last_window_end").jsonPrimitive.content,
            rsrpMedian = optDoubleOrNull(obj, "rsrp_median"),
            rsrqMedian = optDoubleOrNull(obj, "rsrq_median"),
            sinrMedian = optDoubleOrNull(obj, "sinr_median"),
            dropRatio = optDoubleOrNull(obj, "drop_ratio"),
            dropRatioLowerBound = optDoubleOrNull(obj, "drop_ratio_lower_bound"),
            rulesVersion = obj.getValue("rules_version").jsonPrimitive.content,
            generatedAt = obj.getValue("generated_at").jsonPrimitive.content
        )
    }
}

data class RegionSummary(
    val prefix: String,
    val cellCount: Int,
    val lastWindowEnd: String? = null
)

data class CellSummariesResponse(
    val contractVersion: String = "1.0",
    val dataAsOf: String? = null,
    val nextAfterCellId: String? = null,
    val cells: List<ConnectivityCellSummary> = emptyList()
) {
    fun toJsonString(): String = buildJsonObject {
        put("contract_version", contractVersion)
        put("data_as_of", dataAsOf?.let(::JsonPrimitive) ?: JsonNull)
        put("next_after_cell_id", nextAfterCellId?.let(::JsonPrimitive) ?: JsonNull)
        put("cells", buildJsonArray { cells.forEach { add(it.toJsonObject()) } })
    }.toString()

    companion object {
        private val CELL_ID_REGEX = Regex("^[0-9b-hjkmnp-z]{5,7}$")

        fun fromJsonString(raw: String): CellSummariesResponse {
            val obj = Json.parseToJsonElement(raw).jsonObject
            val arr = obj["cells"]?.jsonArray ?: emptyList()
            val list = arr.mapNotNull { el ->
                runCatching { ConnectivityCellSummary.fromJsonObject(el.jsonObject) }
                    .getOrNull()
                    ?.takeIf { CELL_ID_REGEX.matches(it.cellId) && it.precision in 5..7 }
            }
            val dataAsOf = obj["data_as_of"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull
                ?: obj["snapshot_generated_at"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull
            val nextCursor = obj["next_after_cell_id"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull
                ?: obj["next_cursor"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull
            return CellSummariesResponse(
                contractVersion = obj["contract_version"]?.jsonPrimitive?.contentOrNull ?: "1.0",
                dataAsOf = dataAsOf,
                nextAfterCellId = nextCursor,
                cells = list
            )
        }
    }
}

data class RegionsResponse(
    val mode: String = "regions",
    val dataAsOf: String? = null,
    val regions: List<RegionSummary> = emptyList()
) {
    companion object {
        fun fromJsonString(raw: String): RegionsResponse {
            val obj = Json.parseToJsonElement(raw).jsonObject
            val arr = obj["regions"]?.jsonArray ?: emptyList()
            val list = arr.mapNotNull { item ->
                runCatching {
                    val itemObj = item.jsonObject
                    RegionSummary(
                        prefix = itemObj.getValue("prefix").jsonPrimitive.content,
                        cellCount = itemObj.getValue("cell_count").jsonPrimitive.int,
                        lastWindowEnd = itemObj["last_window_end"]
                            ?.takeUnless { it is JsonNull }
                            ?.jsonPrimitive
                            ?.contentOrNull
                    )
                }.getOrNull()
            }
            val dataAsOf = obj["data_as_of"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull
                ?: obj["snapshot_generated_at"]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull
            return RegionsResponse(
                mode = obj["mode"]?.jsonPrimitive?.contentOrNull ?: "regions",
                dataAsOf = dataAsOf,
                regions = list
            )
        }
    }
}

data class MixedPrecisionLayer(
    val visibleCells: List<ConnectivityCellSummary>,
    val suppressedParentCount: Int
)

/**
 * Selects visible cells for mixed-precision rendering (MAP-11):
 * finer geohash-7 cells take precedence over overlapping geohash-5/6 parent cells
 * so coarse cells never obscure fine cells on the same viewport.
 */
object MixedPrecisionLayering {
    fun resolve(cells: List<ConnectivityCellSummary>): MixedPrecisionLayer {
        if (cells.isEmpty()) return MixedPrecisionLayer(emptyList(), 0)
        val fineParents = HashSet<String>()
        for (cell in cells) {
            if (cell.precision >= 6) {
                for (len in 5 until cell.cellId.length) {
                    fineParents.add(cell.cellId.substring(0, len))
                }
            }
        }
        val visible = ArrayList<ConnectivityCellSummary>(cells.size)
        var suppressed = 0
        for (cell in cells) {
            if (cell.precision < 7 && fineParents.contains(cell.cellId)) {
                suppressed++
            } else {
                visible.add(cell)
            }
        }
        return MixedPrecisionLayer(
            visibleCells = visible.sortedWith(compareBy({ it.precision }, { it.cellId })),
            suppressedParentCount = suppressed
        )
    }

    fun humanReason(reason: String): String = when (reason) {
        "insufficient_evidence" -> "Not enough observations yet (below privacy or sample threshold)"
        "stale_evidence" -> "Observations are older than the active freshness window"
        "high_drop_ratio" -> "Frequent connection drops observed in this cell"
        "weak_rsrp" -> "Weak median signal strength (RSRP)"
        "moderate_signal" -> "Moderate signal quality with low drop rate"
        "strong_signal" -> "Strong median signal quality and low drop rate"
        else -> reason.replace('_', ' ').replaceFirstChar { it.uppercase() }
    }
}
