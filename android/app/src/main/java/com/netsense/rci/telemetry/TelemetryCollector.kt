package com.netsense.rci.telemetry

import com.netsense.rci.battery.BatterySnapshot
import com.netsense.rci.battery.ConsentStore
import com.netsense.rci.ml.AdaptiveSampler
import com.netsense.rci.ml.RadioSampleSnapshot
import com.netsense.rci.ml.SamplerFeatureExtractor
import com.netsense.rci.ml.SamplingDecision
import com.netsense.rci.privacy.Geohash
import com.netsense.rci.privacy.SessionRotator
import com.netsense.rci.privacy.TimeBucket
import com.netsense.rci.storage.TelemetryQueueSink
import java.time.Instant

data class CollectionOutcome(
    val event: TelemetryEvent?,
    val decision: SamplingDecision?,
)

/**
 * End-to-end on-device observation pipeline:
 * consent & precise-location gate -> geohash(7) + 15m UTC bucket + rotating session
 * -> adaptive sampler -> Room offline queue. Raw coordinates are never stored or logged.
 */
class TelemetryCollector(
    private val consentStore: ConsentStore,
    private val sessionRotator: SessionRotator,
    private val adaptiveSampler: AdaptiveSampler,
    private val queue: TelemetryQueueSink,
    private val clock: () -> Instant = { Instant.now() },
) {
    private val recentWindow = ArrayDeque<RadioSampleSnapshot>(10)
    var skippedNoSignalCount: Int = 0
        private set

    suspend fun collectObservation(
        hasPreciseLocationPermission: Boolean,
        latitude: Double?,
        longitude: Double?,
        networkType: String,
        radio: RadioMeasurement,
        battery: BatterySnapshot,
        eventType: String = "signal_sample",
    ): TelemetryEvent? = collectObservationWithDecision(
        hasPreciseLocationPermission = hasPreciseLocationPermission,
        latitude = latitude,
        longitude = longitude,
        networkType = networkType,
        radio = radio,
        battery = battery,
        eventType = eventType,
    ).event

    suspend fun collectObservationWithDecision(
        hasPreciseLocationPermission: Boolean,
        latitude: Double?,
        longitude: Double?,
        networkType: String,
        radio: RadioMeasurement,
        battery: BatterySnapshot,
        eventType: String = "signal_sample",
    ): CollectionOutcome {
        // D-8 & consent invariant: collect nothing without consent, unpaused state, and precise location.
        if (!consentStore.isCollectionAllowed() || !hasPreciseLocationPermission) {
            return CollectionOutcome(null, null)
        }
        if (latitude == null || longitude == null) {
            return CollectionOutcome(null, null)
        }
        if (radio.isRadioIntentionallyDisabled && (eventType == "no_service" || eventType == "network_loss")) {
            return CollectionOutcome(null, null)
        }
        val isWifi = networkType == "wifi"
        // AND-11: do not emit signal_sample without at least one valid signal metric (rsrp, rssi, sinr).
        if (eventType == "signal_sample" && (isWifi || (radio.rsrp == null && radio.rssi == null && radio.sinr == null))) {
            skippedNoSignalCount += 1
            return CollectionOutcome(null, null)
        }

        val cellId = Geohash.encode(latitude, longitude, Geohash.DEFAULT_PRECISION)
        val now = clock()
        val timeBucket = TimeBucket.floorTo15MinutesUtc(now)
        val sessionId = sessionRotator.currentSessionId()

        val snapshot = RadioSampleSnapshot(
            rsrpDbm = if (isWifi) null else radio.rsrp,
            sinrDb = if (isWifi) null else radio.sinr,
            networkType = networkType,
            isFailureEvent = eventType == "no_service" || eventType == "network_loss",
            isTransitionEvent = eventType == "network_transition",
        )
        if (recentWindow.size >= 10) recentWindow.removeFirst()
        recentWindow.addLast(snapshot)

        val features = SamplerFeatureExtractor.extract(
            window = recentWindow.toList(),
            batteryPct = battery.levelPct,
            isCharging = battery.isCharging,
            isPowerSaveMode = battery.isPowerSaveMode,
        )
        val decision = adaptiveSampler.evaluate(features)
        adaptiveSampler.recordSampleCollected()

        val event = TelemetryEvent(
            eventTimeBucket = timeBucket,
            coarseCellId = cellId,
            eventType = eventType,
            networkType = networkType,
            deviceSessionId = sessionId,
            signalDbm = if (isWifi) null else radio.signalDbm,
            rsrp = if (isWifi) null else radio.rsrp,
            rssi = if (isWifi) null else radio.rssi,
            sinr = if (isWifi) null else radio.sinr,
            measurementMethod = "passive",
        )

        val enqueued = queue.enqueue(event, consentStore = consentStore, nowEpochMs = now.toEpochMilli())
        return CollectionOutcome(if (enqueued) event else null, decision)
    }
}
