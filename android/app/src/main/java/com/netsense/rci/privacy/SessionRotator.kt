package com.netsense.rci.privacy

import com.netsense.rci.battery.ConsentKeyValueStore
import java.security.SecureRandom
import java.time.Duration
import java.time.Instant

/**
 * Generates and rotates pseudonymous session IDs aligned with fixed UTC window boundaries
 * (default 60-minute UTC windows matching analytics/src/rci/config/thresholds.yaml),
 * persisting the anchor when a ConsentKeyValueStore is supplied.
 */
class SessionRotator(
    private val rotationInterval: Duration = Duration.ofMinutes(DEFAULT_WINDOW_MINUTES),
    private val storage: ConsentKeyValueStore? = null,
    private val clock: () -> Instant = { Instant.now() },
) {
    private val random = SecureRandom()
    private val windowSeconds: Long = rotationInterval.seconds.coerceAtLeast(60L)
    private var currentSessionId: String? = storage?.getString(KEY_SESSION_ID, null)
    private var sessionWindowIndex: Long = storage?.getLong(KEY_SESSION_WINDOW_INDEX, -1L) ?: -1L

    @Synchronized
    fun currentSessionId(): String {
        val now = clock()
        val windowIndex = Math.floorDiv(now.epochSecond, windowSeconds)
        if (currentSessionId == null || sessionWindowIndex != windowIndex) {
            val newId = generateSessionId()
            currentSessionId = newId
            sessionWindowIndex = windowIndex
            storage?.putStringSync(KEY_SESSION_ID, newId)
            storage?.putLongSync(KEY_SESSION_WINDOW_INDEX, windowIndex)
        }
        return currentSessionId!!
    }

    @Synchronized
    fun reset() {
        currentSessionId = null
        sessionWindowIndex = -1L
        storage?.putStringSync(KEY_SESSION_ID, null)
        storage?.putLongSync(KEY_SESSION_WINDOW_INDEX, -1L)
    }

    private fun generateSessionId(): String {
        val chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789_-"
        val suffix = buildString(16) {
            repeat(16) {
                append(chars[random.nextInt(chars.length)])
            }
        }
        return "sess_$suffix"
    }

    companion object {
        const val DEFAULT_WINDOW_MINUTES: Long = 60L
        private const val KEY_SESSION_ID = "persisted_session_id"
        private const val KEY_SESSION_WINDOW_INDEX = "persisted_session_window_index"
    }
}
