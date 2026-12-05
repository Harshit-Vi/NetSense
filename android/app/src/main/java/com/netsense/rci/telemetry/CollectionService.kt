package com.netsense.rci.telemetry

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.netsense.rci.MainActivity
import com.netsense.rci.R
import com.netsense.rci.battery.ConsentStore
import com.netsense.rci.battery.SharedPreferencesConsentStorage
import com.netsense.rci.ml.AdaptiveSampler
import com.netsense.rci.privacy.SessionRotator
import com.netsense.rci.storage.AppOfflineDatabase
import com.netsense.rci.storage.QueueManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.Duration

/**
 * User-started foreground location service (D-14) running CollectionLoop.
 * Persists truthful CollectionStateStore transitions and heartbeats (AND-20..24).
 */
class CollectionService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var loopJob: Job? = null
    private var collectionLoop: CollectionLoop? = null
    private var stateStore: CollectionStateStore? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val storage = SharedPreferencesConsentStorage(this)
        val store = stateStore ?: CollectionStateStore(storage).also { stateStore = it }
        val consentStore = ConsentStore(storage)

        if (intent?.action == ACTION_STOP) {
            store.markStopped(StopReason.USER_STOPPED)
            stopCollectionAndSelf()
            return START_NOT_STICKY
        }

        if (!consentStore.isCollectionAllowed()) {
            store.markPaused(if (consentStore.isPaused()) PauseReason.USER else PauseReason.CONSENT)
            stopCollectionAndSelf()
            return START_NOT_STICKY
        }
        if (!hasPreciseLocation()) {
            store.markPermissionRequired("precise_location")
            stopCollectionAndSelf()
            return START_NOT_STICKY
        }

        store.beginStarting(consentAllowed = true, missingPermission = null)
        ensureNotificationChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        startLoopIfNeeded(storage, consentStore, store)
        return START_STICKY
    }

    private fun startLoopIfNeeded(
        storage: SharedPreferencesConsentStorage,
        consentStore: ConsentStore,
        store: CollectionStateStore,
    ) {
        if (loopJob?.isActive == true) return

        val sampler = AdaptiveSampler()
        val dao = AppOfflineDatabase.getInstance(this).telemetryDao()
        val collector = TelemetryCollector(
            consentStore = consentStore,
            sessionRotator = SessionRotator(Duration.ofMinutes(SessionRotator.DEFAULT_WINDOW_MINUTES), storage),
            adaptiveSampler = sampler,
            queue = QueueManager(dao),
        )
        val loop = CollectionLoop(
            consentStore = consentStore,
            collector = collector,
            adaptiveSampler = sampler,
            locationSource = PlatformLocationSource(this),
            radioSource = PlatformRadioSource(this),
            batterySource = PlatformBatterySource(this),
            hasPreciseLocation = ::hasPreciseLocation,
        )
        collectionLoop = loop

        val radioListener = object : RadioEventListener {
            override fun onSignalChanged() {}

            override fun onNetworkTransition() {
                serviceScope.launch { loop.onPriorityEvent("network_transition") }
            }

            override fun onServiceLost(isNoService: Boolean) {
                val type = if (isNoService) "no_service" else "network_loss"
                serviceScope.launch { loop.onPriorityEvent(type) }
            }
        }

        if (!loop.start(radioListener)) {
            store.markStopped(StopReason.INTERRUPTED)
            stopCollectionAndSelf()
            return
        }

        store.markCollecting()
        loopJob = serviceScope.launch {
            while (isActive && loop.isRunning()) {
                if (!consentStore.isCollectionAllowed()) {
                    store.markPaused(if (consentStore.isPaused()) PauseReason.USER else PauseReason.CONSENT)
                    stopCollectionAndSelf()
                    break
                }
                if (!hasPreciseLocation()) {
                    store.markPermissionRequired("precise_location")
                    stopCollectionAndSelf()
                    break
                }
                val ev = loop.tick()
                store.recordHeartbeat(sampleAtMs = if (ev != null) System.currentTimeMillis() else null)
                val waitSec = loop.nextIntervalSeconds().coerceAtLeast(15)
                delay(waitSec * 1000L)
            }
        }
    }

    private fun hasPreciseLocation(): Boolean =
        ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED

    private fun stopCollectionAndSelf() {
        loopJob?.cancel()
        loopJob = null
        collectionLoop?.stop()
        collectionLoop = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        collectionLoop?.stop()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun ensureNotificationChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        )
        nm.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, CollectionService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(getString(R.string.notification_text))
            .setSmallIcon(R.drawable.ic_notification_sync)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, getString(R.string.notification_action_stop), stopIntent)
            .build()
    }

    companion object {
        const val ACTION_STOP = "com.netsense.rci.action.STOP_COLLECTION"
        private const val CHANNEL_ID = "netsense_collection"
        private const val NOTIFICATION_ID = 4101
    }
}
