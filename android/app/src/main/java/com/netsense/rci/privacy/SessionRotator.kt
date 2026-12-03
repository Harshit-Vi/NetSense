package com.netsense.rci.privacy

import java.security.SecureRandom
import java.time.Duration
import java.time.Instant

/**
 * Generates and rotates pseudonymous session IDs without persistent hardware identifiers.
 * Rotation interval defaults to 60 minutes to align with hourly aggregation windows.
 */
class SessionRotator(
    private val rotationInterval: Duration = Duration.ofMinutes(60),
    private val clock: () -> Instant = { Instant.now() },
) {
    private val random = SecureRandom()
    private var currentSessionId: String? = null
    private var sessionCreatedAt: Instant? = null

    @Synchronized
    fun currentSessionId(): String {
        val now = clock()
        val created = sessionCreatedAt
        if (currentSessionId == null || created == null || Duration.between(created, now) >= rotationInterval) {
            currentSessionId = generateSessionId()
            sessionCreatedAt = now
        }
        return currentSessionId!!
    }

    @Synchronized
    fun reset() {
        currentSessionId = null
        sessionCreatedAt = null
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
}
