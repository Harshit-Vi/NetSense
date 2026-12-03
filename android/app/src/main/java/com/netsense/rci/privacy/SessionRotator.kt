package com.netsense.rci.privacy

import com.netsense.rci.battery.ConsentKeyValueStore
import java.security.SecureRandom
import java.time.Duration
import java.time.Instant

/**
 * Generates and rotates pseudonymous session IDs aligned with the 60-min aggregation window,
 * persisting the anchor when a ConsentKeyValueStore is supplied.
 */
class SessionRotator(
    private val rotationInterval: Duration = Duration.ofMinutes(60),
    private val storage: ConsentKeyValueStore? = null,
    private val clock: () -> Instant = { Instant.now() },
) {
    private val random = SecureRandom()
    private var currentSessionId: String? = storage?.getString(KEY_SESSION_ID, null)
    private var sessionCreatedAt: Instant? = storage?.getLong(KEY_SESSION_CREATED_MS, -1L)
        ?.takeIf { it > 0L }
        ?.let { Instant.ofEpochMilli(it) }

    @Synchronized
    fun currentSessionId(): String {
        val now = clock()
        val created = sessionCreatedAt
        if (currentSessionId == null || created == null || Duration.between(created, now) >= rotationInterval) {
            val newId = generateSessionId()
            currentSessionId = newId
            sessionCreatedAt = now
            storage?.putStringSync(KEY_SESSION_ID, newId)
            storage?.putLongSync(KEY_SESSION_CREATED_MS, now.toEpochMilli())
        }
        return currentSessionId!!
    }

    @Synchronized
    fun reset() {
        currentSessionId = null
        sessionCreatedAt = null
        storage?.putStringSync(KEY_SESSION_ID, null)
        storage?.putLongSync(KEY_SESSION_CREATED_MS, -1L)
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
        private const val KEY_SESSION_ID = "persisted_session_id"
        private const val KEY_SESSION_CREATED_MS = "persisted_session_created_ms"
    }
}
