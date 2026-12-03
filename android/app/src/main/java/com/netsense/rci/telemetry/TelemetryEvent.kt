package com.netsense.rci.telemetry

import java.util.UUID

/**
 * Canonical Kotlin representation of schemas/telemetry_event.schema.json.
 * Missing measurements must remain null; wifi events must not carry cellular radio fields.
 */
data class TelemetryEvent(
    val eventId: String = UUID.randomUUID().toString(),
    val eventTimeBucket: String,
    val coarseCellId: String,
    val eventType: String,
    val networkType: String,
    val operatorClass: String? = null,
    val deviceSessionId: String? = null,
    val signalDbm: Double? = null,
    val rsrp: Int? = null,
    val rssi: Int? = null,
    val sinr: Int? = null,
    val downloadSpeedMbps: Double? = null,
    val uploadSpeedMbps: Double? = null,
    val latencyMs: Double? = null,
    val packetLossPct: Double? = null,
    val jitterMs: Double? = null,
    val measurementDurationMs: Int? = null,
    val measurementMethod: String? = null,
    val measurementQuality: String? = null,
) {
    init {
        require(GEOHASH7_REGEX.matches(coarseCellId)) { "Invalid coarse_cell_id: $coarseCellId" }
        require(TIME_BUCKET_REGEX.matches(eventTimeBucket)) {
            "Invalid 15m UTC event_time_bucket: $eventTimeBucket"
        }
        require(eventType in ALLOWED_EVENT_TYPES) { "Invalid event_type: $eventType" }
        require(networkType in ALLOWED_NETWORK_TYPES) { "Invalid network_type: $networkType" }
        if (networkType == "wifi") {
            require(rsrp == null && rssi == null && sinr == null) {
                "wifi events must not carry cellular radio fields (rsrp, rssi, sinr)"
            }
        }
    }

    fun toJsonObjectString(): String {
        val fields = linkedMapOf<String, String>(
            "event_id" to quote(eventId),
            "event_time_bucket" to quote(eventTimeBucket),
            "coarse_cell_id" to quote(coarseCellId),
            "event_type" to quote(eventType),
            "network_type" to quote(networkType),
        )
        operatorClass?.let { fields["operator_class"] = quote(it) }
        deviceSessionId?.let { fields["device_session_id"] = quote(it) }
        signalDbm?.let { fields["signal_dbm"] = it.toString() }
        rsrp?.let { fields["rsrp"] = it.toString() }
        rssi?.let { fields["rssi"] = it.toString() }
        sinr?.let { fields["sinr"] = it.toString() }
        downloadSpeedMbps?.let { fields["download_speed_mbps"] = it.toString() }
        uploadSpeedMbps?.let { fields["upload_speed_mbps"] = it.toString() }
        latencyMs?.let { fields["latency_ms"] = it.toString() }
        packetLossPct?.let { fields["packet_loss_pct"] = it.toString() }
        jitterMs?.let { fields["jitter_ms"] = it.toString() }
        measurementDurationMs?.let { fields["measurement_duration_ms"] = it.toString() }
        measurementMethod?.let { fields["measurement_method"] = quote(it) }
        measurementQuality?.let { fields["measurement_quality"] = quote(it) }
        return fields.entries.joinToString(prefix = "{", postfix = "}") { (k, v) -> "\"$k\":$v" }
    }

    private fun quote(value: String): String =
        "\"${value.replace("\\", "\\\\").replace("\"", "\\\"")}\""

    companion object {
        private val GEOHASH7_REGEX = Regex("^[0-9b-hjkmnp-z]{7}$")
        private val TIME_BUCKET_REGEX = Regex("^\\d{4}-\\d{2}-\\d{2}T\\d{2}:(00|15|30|45):00Z$")
        val ALLOWED_EVENT_TYPES = setOf(
            "signal_sample",
            "network_loss",
            "no_service",
            "network_transition",
            "performance_sample",
        )
        val ALLOWED_NETWORK_TYPES = setOf("unknown", "2g", "3g", "4g", "5g", "wifi")
    }
}
