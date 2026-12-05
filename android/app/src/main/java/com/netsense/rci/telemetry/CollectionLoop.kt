package com.netsense.rci.telemetry

import com.netsense.rci.battery.ConsentStore
import com.netsense.rci.ml.AdaptiveSampler
import com.netsense.rci.ml.SamplerConfig
import com.netsense.rci.ml.SamplingDecision
import java.time.Instant

/**
 * Pure-JVM collection loop owning sampling cadence, UTC-hour quota resets,
 * bounded priority-event bypass, and idempotent observer registration.
 */
class CollectionLoop(
    private val consentStore: ConsentStore,
    private val collector: TelemetryCollector,
    private val adaptiveSampler: AdaptiveSampler,
    private val locationSource: LocationSource,
    private val radioSource: RadioSource,
    private val batterySource: BatterySource,
    private val hasPreciseLocation: () -> Boolean,
    private val clock: () -> Instant = { Instant.now() },
    private val strategy: SamplingStrategy = SamplingStrategy.ADAPTIVE,
    private val fixedIntervalSeconds: Int = SamplerConfig().normalIntervalSeconds,
    private val maxPriorityEventsPerHour: Int = 12,
    private val dropDebounceMs: Long = 10_000L,
) {
    private var running = false
    private var registered = false
    private var currentHourIndex: Long? = null
    private var priorityEventsInHour = 0
    private var nextScheduledDueMs: Long = 0L
    private var lastDropEventMs: Long = -1L

    var lastDecision: SamplingDecision? = null
        private set
    var wakeupCount: Int = 0
        private set
    var samplingOpCount: Int = 0
        private set
    var capturedEventsCount: Int = 0
        private set
    var bytesQueued: Long = 0L
        private set

    fun isRunning(): Boolean = running

    fun nextIntervalSeconds(): Int = when (strategy) {
        SamplingStrategy.ADAPTIVE -> lastDecision?.nextSamplingIntervalSeconds ?: fixedIntervalSeconds
        SamplingStrategy.FIXED_INTERVAL -> fixedIntervalSeconds
    }

    fun start(listener: RadioEventListener): Boolean {
        if (running) return false
        if (!consentStore.isCollectionAllowed() || !hasPreciseLocation()) return false
        running = true
        if (!registered) {
            radioSource.register(listener)
            registered = true
        }
        nextScheduledDueMs = clock().toEpochMilli()
        return true
    }

    fun stop() {
        running = false
        if (registered) {
            radioSource.unregister()
            registered = false
        }
    }

    suspend fun tick(): TelemetryEvent? {
        if (!consentStore.isCollectionAllowed() || !hasPreciseLocation()) {
            stop()
            return null
        }
        val now = clock()
        rolloverHourIfNeeded(now)
        val nowMs = now.toEpochMilli()
        if (nowMs < nextScheduledDueMs) {
            return null
        }
        wakeupCount += 1
        val event = collectSingle("signal_sample")
        val intervalSec = nextIntervalSeconds().coerceAtLeast(1)
        nextScheduledDueMs = nowMs + intervalSec * 1000L
        return event
    }

    suspend fun onPriorityEvent(eventType: String): TelemetryEvent? {
        require(eventType in PRIORITY_EVENT_TYPES) { "Not a priority event: $eventType" }
        if (!consentStore.isCollectionAllowed() || !hasPreciseLocation()) {
            stop()
            return null
        }
        val now = clock()
        rolloverHourIfNeeded(now)
        val nowMs = now.toEpochMilli()
        if ((eventType == "no_service" || eventType == "network_loss") &&
            lastDropEventMs >= 0L &&
            (nowMs - lastDropEventMs) < dropDebounceMs
        ) {
            return null
        }
        if (priorityEventsInHour >= maxPriorityEventsPerHour) {
            return null
        }
        if (eventType == "no_service" || eventType == "network_loss") {
            lastDropEventMs = nowMs
        }
        priorityEventsInHour += 1
        wakeupCount += 1
        val event = collectSingle(eventType)
        val intervalSec = nextIntervalSeconds().coerceAtLeast(1)
        nextScheduledDueMs = now.toEpochMilli() + intervalSec * 1000L
        return event
    }

    private suspend fun collectSingle(eventType: String): TelemetryEvent? {
        samplingOpCount += 1
        val fix = locationSource.currentFix() ?: return null
        val radio = radioSource.currentMeasurement()
        val transport = radioSource.currentTransportType()
        val battery = batterySource.currentSnapshot()
        // Coordinates are passed directly to Geohash.encode inside collectObservationWithDecision and discarded.
        val outcome = collector.collectObservationWithDecision(
            hasPreciseLocationPermission = hasPreciseLocation(),
            latitude = fix.latitude,
            longitude = fix.longitude,
            networkType = transport,
            radio = radio,
            battery = battery,
            eventType = eventType,
        )
        if (outcome.decision != null) {
            lastDecision = outcome.decision
        }
        val ev = outcome.event
        if (ev != null) {
            capturedEventsCount += 1
            bytesQueued += ev.toJsonObjectString().toByteArray(Charsets.UTF_8).size.toLong()
        }
        return ev
    }

    private fun rolloverHourIfNeeded(now: Instant) {
        val hourIndex = Math.floorDiv(now.epochSecond, 3600L)
        if (currentHourIndex != hourIndex) {
            currentHourIndex = hourIndex
            priorityEventsInHour = 0
            adaptiveSampler.resetHourlyQuota()
        }
    }

    companion object {
        val PRIORITY_EVENT_TYPES = setOf("no_service", "network_loss", "network_transition")
    }
}
