package com.netsense.rci.telemetry

import com.netsense.rci.battery.ConsentKeyValueStore
import com.netsense.rci.battery.ConsentStore
import com.netsense.rci.storage.TelemetryQueueSink
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.min
import kotlin.random.Random

enum class UploadOutcome {
    SUCCESS,
    SKIPPED_UNCONSENTED,
    SKIPPED_PAUSED,
    NOT_CONFIGURED,
    CONFIG_ERROR,
    TRANSIENT_RETRY,
}

data class IngestHttpResponse(
    val statusCode: Int,
    val body: String = "",
    val retryAfterSeconds: Long? = null,
)

data class UploadResult(
    val outcome: UploadOutcome,
    val acknowledgedCount: Int = 0,
    val rejectedDroppedCount: Int = 0,
    val backoffDelaySeconds: Long = 0,
    val message: String = "",
)

interface IngestApi {
    fun postBatch(endpoint: String, anonKey: String, jsonBody: String): IngestHttpResponse
}

/**
 * Pure JVM-testable upload coordinator enforcing consent checks, partial rejected[] handling,
 * 401/403/404 config stops, 429 Retry-After, and jittered exponential backoff.
 */
class UploadCoordinator(
    private val ingestApi: IngestApi,
    private val queue: TelemetryQueueSink,
    private val consentStore: ConsentStore,
    private val random: Random = Random.Default,
    private val maxAttempts: Int = 5,
    private val backoffStore: ConsentKeyValueStore? = null,
    private val nowMsClock: () -> Long = { System.currentTimeMillis() },
) {
    suspend fun uploadPendingBatch(endpoint: String, anonKey: String): UploadResult {
        if (!consentStore.load().monitoringConsented) {
            queue.clearAllUserRequested()
            backoffStore?.putLongSync(KEY_NEXT_ATTEMPT_AT_MS, 0L)
            return UploadResult(UploadOutcome.SKIPPED_UNCONSENTED, message = "Consent not granted")
        }
        if (consentStore.isPaused()) {
            return UploadResult(UploadOutcome.SKIPPED_PAUSED, message = "Collection paused")
        }
        val nowMs = nowMsClock()
        val nextAttemptAtMs = backoffStore?.getLong(KEY_NEXT_ATTEMPT_AT_MS, 0L) ?: 0L
        if (nextAttemptAtMs > nowMs) {
            val remainingSec = ((nextAttemptAtMs - nowMs + 999L) / 1000L).coerceAtLeast(1L)
            return UploadResult(
                outcome = UploadOutcome.TRANSIENT_RETRY,
                backoffDelaySeconds = remainingSec,
                message = "Upload deferred until nextAttemptAtMs",
            )
        }
        if (endpoint.isBlank() || anonKey.isBlank()) {
            return UploadResult(
                UploadOutcome.NOT_CONFIGURED,
                message = "INGEST_URL or SUPABASE_ANON_KEY not configured",
            )
        }

        queue.purgeExpired()
        val batch = queue.dequeueBatch(limit = 100)
        if (batch.isEmpty()) {
            return UploadResult(UploadOutcome.SUCCESS, message = "Queue empty")
        }

        val body = batch.joinToString(prefix = "{\"events\":[", postfix = "]}") { it.payloadJson }
        val response = try {
            ingestApi.postBatch(endpoint, anonKey, body)
        } catch (_: Exception) {
            IngestHttpResponse(statusCode = -1)
        }

        return when {
            response.statusCode in 200..299 -> {
                val rejectedIndices = parseRejectedIndicesStrict(response.body)
                if (rejectedIndices == null) {
                    val ids = batch.map { it.eventId }
                    val maxAttemptInBatch = batch.maxOfOrNull { it.attemptCount } ?: 0
                    queue.recordAttemptAndDropExhausted(ids, maxAttempts = maxAttempts)
                    val delaySeconds = computeBackoffSeconds(maxAttemptInBatch) + random.nextLong(1L, 6L)
                    backoffStore?.putLongSync(KEY_NEXT_ATTEMPT_AT_MS, nowMs + delaySeconds * 1000L)
                    backoffStore?.putStringSync(KEY_LAST_OUTCOME, UploadOutcome.TRANSIENT_RETRY.name)
                    backoffStore?.putStringSync(KEY_LAST_ERROR_CODE, "malformed_2xx_response")
                    return UploadResult(
                        outcome = UploadOutcome.TRANSIENT_RETRY,
                        backoffDelaySeconds = delaySeconds,
                        message = "Malformed 2xx ingest response (missing rejected array)",
                    )
                }
                val allIds = batch.map { it.eventId }
                // Both accepted/duplicate events and permanently rejected events are removed from queue.
                queue.ackUploaded(allIds)
                backoffStore?.putLongSync(KEY_NEXT_ATTEMPT_AT_MS, 0L)
                backoffStore?.putLongSync(KEY_LAST_ACK_AT_MS, nowMs)
                backoffStore?.putStringSync(KEY_LAST_OUTCOME, UploadOutcome.SUCCESS.name)
                backoffStore?.putStringSync(KEY_LAST_ERROR_CODE, null)
                UploadResult(
                    outcome = UploadOutcome.SUCCESS,
                    acknowledgedCount = allIds.size - rejectedIndices.size,
                    rejectedDroppedCount = rejectedIndices.size,
                )
            }
            response.statusCode in setOf(401, 403, 404) -> {
                backoffStore?.putStringSync(KEY_LAST_OUTCOME, UploadOutcome.CONFIG_ERROR.name)
                backoffStore?.putStringSync(KEY_LAST_ERROR_CODE, "http_${response.statusCode}")
                UploadResult(
                    outcome = UploadOutcome.CONFIG_ERROR,
                    message = "Upload rejected with HTTP ${response.statusCode}",
                )
            }
            response.statusCode in setOf(400, 413, 422) -> {
                val ids = batch.map { it.eventId }
                queue.ackUploaded(ids)
                UploadResult(
                    outcome = UploadOutcome.SUCCESS,
                    rejectedDroppedCount = ids.size,
                    message = "Dropped permanently invalid batch (HTTP ${response.statusCode})",
                )
            }
            else -> {
                val ids = batch.map { it.eventId }
                val maxAttemptInBatch = batch.maxOfOrNull { it.attemptCount } ?: 0
                queue.recordAttemptAndDropExhausted(ids, maxAttempts = maxAttempts)
                val baseDelay = response.retryAfterSeconds ?: computeBackoffSeconds(maxAttemptInBatch)
                val jitter = random.nextLong(1L, 6L)
                val delaySeconds = baseDelay + jitter
                backoffStore?.putLongSync(KEY_NEXT_ATTEMPT_AT_MS, nowMs + delaySeconds * 1000L)
                backoffStore?.putStringSync(KEY_LAST_OUTCOME, UploadOutcome.TRANSIENT_RETRY.name)
                backoffStore?.putStringSync(
                    KEY_LAST_ERROR_CODE,
                    if (response.statusCode == 429) "rate_limited" else "transient_${response.statusCode}",
                )
                UploadResult(
                    outcome = UploadOutcome.TRANSIENT_RETRY,
                    backoffDelaySeconds = delaySeconds,
                    message = "Transient failure (HTTP ${response.statusCode})",
                )
            }
        }
    }

    private fun computeBackoffSeconds(attempt: Int): Long {
        val exp = 30L shl attempt.coerceIn(0, 5)
        return min(exp, 900L)
    }

    companion object {
        const val KEY_NEXT_ATTEMPT_AT_MS = "next_upload_attempt_at_ms"
        const val KEY_LAST_ACK_AT_MS = "last_upload_ack_at_ms"
        const val KEY_LAST_OUTCOME = "last_upload_outcome"
        const val KEY_LAST_ERROR_CODE = "last_upload_error_code"

        fun parseRejectedIndicesStrict(responseBody: String): Set<Int>? {
            if (responseBody.isBlank()) return null
            return try {
                val root = Json.parseToJsonElement(responseBody).jsonObject
                val rejectedArr = root["rejected"]?.jsonArray ?: return null
                rejectedArr.mapNotNull { it.jsonObject["index"]?.jsonPrimitive?.intOrNull }.toSet()
            } catch (_: Exception) {
                null
            }
        }

        fun parseRejectedIndices(responseBody: String): Set<Int> =
            parseRejectedIndicesStrict(responseBody) ?: emptySet()
    }
}
