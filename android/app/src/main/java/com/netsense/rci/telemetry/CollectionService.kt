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
 * Stops immediately on pause, consent withdrawal, permission revocation, or Stop action.
 */
class CollectionService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var loopJob: Job? = null
    private var collectionLoop: CollectionLoop? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopCollectionAndSelf()
            return START_NOT_STICKY
        }

        val storage = SharedPreferencesConsentStorage(this)
        val consentStore = ConsentStore(storage)
        if (!consentStore.isCollectionAllowed() || !hasPreciseLocation()) {
            stopCollectionAndSelf()
            return START_NOT_STICKY
        }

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

        startLoopIfNeeded(storage, consentStore)
        return START_STICKY
    }

    private fun startLoopIfNeeded(
        storage: SharedPreferencesConsentStorage,
        consentStore: ConsentStore,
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
            override fun onSignalChanged() {
                // Handled by scheduled tick cadence
            }

            override fun onNetworkTransition() {
                serviceScope.launch { loop.onPriorityEvent("network_transition") }
            }

            override fun onServiceLost(isNoService: Boolean) {
                val type = if (isNoService) "no_service" else "network_loss"
                serviceScope.launch { loop.onPriorityEvent(type) }
            }
        }

        if (!loop.start(radioListener)) {
            stopCollectionAndSelf()
            return
        }

        loopJob = serviceScope.launch {
            while (isActive && loop.isRunning()) {
                if (!consentStore.isCollectionAllowed() || !hasPreciseLocation()) {
                    stopCollectionAndSelf()
                    break
                }
                loop.tick()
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
            "NetSense Passive Monitoring",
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
            .setContentTitle("NetSense monitoring active")
            .setContentText("Collecting privacy-reduced connectivity metrics")
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, "Stop", stopIntent)
            .build()
    }

    companion object {
        const val ACTION_STOP = "com.netsense.rci.action.STOP_COLLECTION"
        private const val CHANNEL_ID = "netsense_collection"
        private const val NOTIFICATION_ID = 4101
    }
}
