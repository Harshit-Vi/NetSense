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
        require(UUID_V4_REGEX.matches(eventId)) { "Invalid UUID v4 event_id: $eventId" }
        require(GEOHASH7_REGEX.matches(coarseCellId)) { "Invalid coarse_cell_id: $coarseCellId" }
        require(TIME_BUCKET_REGEX.matches(eventTimeBucket)) {
            "Invalid 15m UTC event_time_bucket: $eventTimeBucket"
        }
        require(eventType in ALLOWED_EVENT_TYPES) { "Invalid event_type: $eventType" }
        require(networkType in ALLOWED_NETWORK_TYPES) { "Invalid network_type: $networkType" }

        operatorClass?.let {
            require(OPERATOR_CLASS_REGEX.matches(it)) { "Invalid operator_class: $it" }
        }
        deviceSessionId?.let {
            require(SESSION_ID_REGEX.matches(it)) { "Invalid device_session_id: $it" }
        }
        signalDbm?.let {
            require(it.isFinite() && it in -140.0..0.0) { "signal_dbm out of range: $it" }
        }
        rsrp?.let { require(it in -140..-40) { "rsrp out of range: $it" } }
        rssi?.let { require(it in -140..0) { "rssi out of range: $it" } }
        sinr?.let { require(it in -30..50) { "sinr out of range: $it" } }

        if (networkType == "wifi") {
            require(rsrp == null && rssi == null && sinr == null) {
                "wifi events must not carry cellular radio fields (rsrp, rssi, sinr)"
            }
        }

        downloadSpeedMbps?.let {
            require(it.isFinite() && it in 0.0..10000.0) { "download_speed_mbps out of range: $it" }
        }
        uploadSpeedMbps?.let {
            require(it.isFinite() && it in 0.0..10000.0) { "upload_speed_mbps out of range: $it" }
        }
        latencyMs?.let {
            require(it.isFinite() && it in 0.0..60000.0) { "latency_ms out of range: $it" }
        }
        packetLossPct?.let {
            require(it.isFinite() && it in 0.0..100.0) { "packet_loss_pct out of range: $it" }
        }
        jitterMs?.let {
            require(it.isFinite() && it in 0.0..10000.0) { "jitter_ms out of range: $it" }
        }
        measurementDurationMs?.let {
            require(it in 1..300000) { "measurement_duration_ms out of range: $it" }
        }
        measurementMethod?.let {
            require(it in ALLOWED_METHODS) { "Invalid measurement_method: $it" }
        }
        measurementQuality?.let {
            require(it in ALLOWED_QUALITIES) { "Invalid measurement_quality: $it" }
        }
    }

    fun toJsonObjectString(): String {
        val fields = linkedMapOf(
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
        private val UUID_V4_REGEX =
            Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-4[0-9a-fA-F]{3}-[89abAB][0-9a-fA-F]{3}-[0-9a-fA-F]{12}$")
        private val GEOHASH7_REGEX = Regex("^[0-9b-hjkmnp-z]{7}$")
        private val TIME_BUCKET_REGEX = Regex("^\\d{4}-\\d{2}-\\d{2}T\\d{2}:(00|15|30|45):00Z$")
        private val OPERATOR_CLASS_REGEX = Regex("^[a-z0-9_]{1,32}$")
        private val SESSION_ID_REGEX = Regex("^[A-Za-z0-9_-]{8,64}$")
        val ALLOWED_EVENT_TYPES = setOf(
            "signal_sample",
            "network_loss",
            "no_service",
            "network_transition",
            "performance_sample",
        )
        val ALLOWED_NETWORK_TYPES = setOf("unknown", "2g", "3g", "4g", "5g", "wifi")
        val ALLOWED_METHODS = setOf("passive", "active")
        val ALLOWED_QUALITIES = setOf("low", "medium", "high")
    }
}
