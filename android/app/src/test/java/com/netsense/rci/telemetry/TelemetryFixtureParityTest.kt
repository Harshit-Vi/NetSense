package com.netsense.rci.telemetry

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

class TelemetryFixtureParityTest {
    @Test(expected = IllegalArgumentException::class)
    fun rejectsNaNSignalDbm() {
        TelemetryEvent(
            eventTimeBucket = "2026-10-03T10:00:00Z",
            coarseCellId = "tv2nz4y",
            eventType = "signal_sample",
            networkType = "4g",
            signalDbm = Double.NaN,
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsOutOfRangeRsrp() {
        TelemetryEvent(
            eventTimeBucket = "2026-10-03T10:00:00Z",
            coarseCellId = "tv2nz4y",
            eventType = "signal_sample",
            networkType = "4g",
            rsrp = -10,
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidSessionIdPattern() {
        TelemetryEvent(
            eventTimeBucket = "2026-10-03T10:00:00Z",
            coarseCellId = "tv2nz4y",
            eventType = "signal_sample",
            networkType = "4g",
            deviceSessionId = "bad",
        )
    }

    @Test
    fun validatesSharedTelemetryFixturesFromSchemasExamples() {
        val examplesDir = File("../../schemas/examples")
        assertTrue("Expected schemas/examples at ${examplesDir.absolutePath}", examplesDir.exists())

        val validFiles = examplesDir.listFiles { f ->
            f.name.startsWith("valid_") &&
                f.name.endsWith(".json") &&
                f.name != "valid_diagnostic_result.json"
        }?.sortedBy { it.name } ?: emptyList()
        assertTrue(validFiles.size >= 3)

        val allowedKeys = setOf(
            "event_id", "event_time_bucket", "coarse_cell_id", "event_type", "network_type",
            "operator_class", "device_session_id", "signal_dbm", "rsrp", "rssi", "sinr",
            "download_speed_mbps", "upload_speed_mbps", "latency_ms", "packet_loss_pct",
            "jitter_ms", "measurement_duration_ms", "measurement_method", "measurement_quality",
        )

        fun parseAndValidate(file: File): TelemetryEvent {
            val obj = Json.parseToJsonElement(file.readText()).jsonObject
            val unknownKeys = obj.keys - allowedKeys
            require(unknownKeys.isEmpty()) { "Unknown keys in ${file.name}: $unknownKeys" }
            return TelemetryEvent(
                eventId = obj["event_id"]!!.jsonPrimitive.content,
                eventTimeBucket = obj["event_time_bucket"]!!.jsonPrimitive.content,
                coarseCellId = obj["coarse_cell_id"]!!.jsonPrimitive.content,
                eventType = obj["event_type"]!!.jsonPrimitive.content,
                networkType = obj["network_type"]!!.jsonPrimitive.content,
                operatorClass = obj["operator_class"]?.jsonPrimitive?.content,
                deviceSessionId = obj["device_session_id"]?.jsonPrimitive?.content,
                signalDbm = obj["signal_dbm"]?.jsonPrimitive?.doubleOrNull,
                rsrp = obj["rsrp"]?.jsonPrimitive?.intOrNull,
                rssi = obj["rssi"]?.jsonPrimitive?.intOrNull,
                sinr = obj["sinr"]?.jsonPrimitive?.intOrNull,
                downloadSpeedMbps = obj["download_speed_mbps"]?.jsonPrimitive?.doubleOrNull,
                uploadSpeedMbps = obj["upload_speed_mbps"]?.jsonPrimitive?.doubleOrNull,
                latencyMs = obj["latency_ms"]?.jsonPrimitive?.doubleOrNull,
                packetLossPct = obj["packet_loss_pct"]?.jsonPrimitive?.doubleOrNull,
                jitterMs = obj["jitter_ms"]?.jsonPrimitive?.doubleOrNull,
                measurementDurationMs = obj["measurement_duration_ms"]?.jsonPrimitive?.intOrNull,
                measurementMethod = obj["measurement_method"]?.jsonPrimitive?.content,
                measurementQuality = obj["measurement_quality"]?.jsonPrimitive?.content,
            )
        }

        for (vf in validFiles) {
            parseAndValidate(vf)
        }

        val invalidFiles = examplesDir.listFiles { f ->
            f.name.startsWith("invalid_") && f.name.endsWith(".json")
        }?.sortedBy { it.name } ?: emptyList()
        assertTrue(invalidFiles.size >= 3)

        for (inf in invalidFiles) {
            try {
                parseAndValidate(inf)
                fail("Expected ${inf.name} to be rejected")
            } catch (_: Exception) {
                // Expected rejection (IllegalArgumentException, NullPointerException on missing required, or SerializationException)
            }
        }
    }

    @Test
    fun kotlinEnumParityMatchesTelemetrySchema() {
        val schemaFile = File("../../schemas/telemetry_event.schema.json")
        assertTrue("Expected schema at ${schemaFile.absolutePath}", schemaFile.exists())
        val props = Json.parseToJsonElement(schemaFile.readText()).jsonObject["properties"]!!.jsonObject
        val schemaEventTypes = props["event_type"]!!.jsonObject["enum"]!!.jsonArray.map { it.jsonPrimitive.content }.toSet()
        val schemaNetworkTypes = props["network_type"]!!.jsonObject["enum"]!!.jsonArray.map { it.jsonPrimitive.content }.toSet()

        assertEquals(schemaEventTypes, TelemetryEvent.ALLOWED_EVENT_TYPES)
        assertEquals(schemaNetworkTypes, TelemetryEvent.ALLOWED_NETWORK_TYPES)
    }

    @Test
    fun omittedOptionalMeasurementsSerializeAsAbsentNotZeroOrEmpty() {
        val event = TelemetryEvent(
            eventTimeBucket = "2026-10-03T10:00:00Z",
            coarseCellId = "tv2nz4y",
            eventType = "signal_sample",
            networkType = "4g",
        )
        val obj = Json.parseToJsonElement(event.toJsonObjectString()).jsonObject
        for (optionalKey in listOf("rsrp", "rssi", "sinr", "signal_dbm", "download_speed_mbps", "latency_ms", "operator_class")) {
            assertFalse("Optional key $optionalKey must be omitted when null", obj.containsKey(optionalKey))
        }
    }
}
