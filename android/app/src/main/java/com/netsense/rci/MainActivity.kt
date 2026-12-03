package com.netsense.rci

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.netsense.rci.battery.ConsentStore
import com.netsense.rci.battery.SamplingScheduler
import com.netsense.rci.battery.SharedPreferencesConsentStorage
import com.netsense.rci.privacy.SessionRotator
import com.netsense.rci.storage.AppOfflineDatabase
import com.netsense.rci.storage.QueueManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Duration

/**
 * Entry point managing persistent informed-consent state, precise-location rationale,
 * pause/resume, and awaited local-queue deletion on withdrawal (D-4, D-8).
 */
class MainActivity : AppCompatActivity() {
    private lateinit var consentStore: ConsentStore
    private lateinit var sessionRotator: SessionRotator
    private lateinit var statusView: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val storage = SharedPreferencesConsentStorage(this)
        consentStore = ConsentStore(storage)
        sessionRotator = SessionRotator(Duration.ofMinutes(60), storage = storage)

        val current = consentStore.load()
        val paused = consentStore.isPaused()

        // Ensure leftover queued events are cleared if consent is off at startup.
        if (!current.monitoringConsented) {
            val dao = AppOfflineDatabase.getInstance(this).telemetryDao()
            CoroutineScope(Dispatchers.IO).launch {
                QueueManager(dao).clearAllUserRequested()
            }
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 48, 48, 48)
        }

        val title = TextView(this).apply {
            text = "NetSense Rural Connectivity"
            textSize = 22f
        }
        val disclosure = TextView(this).apply {
            text = "Collects coarse 7-char geohash cells (requires precise location on-device), " +
                "15-min UTC time buckets, and passive radio quality only after explicit consent. " +
                "Never collects raw GPS, contacts, or IMEI/IMSI. Because uploaded events use " +
                "rotating pseudonymous session IDs, already-uploaded rows cannot be retroactively deleted."
            setPadding(0, 16, 0, 24)
        }
        statusView = TextView(this).apply {
            text = formatStatus(current.monitoringConsented, paused, hasPreciseLocation())
            setPadding(0, 0, 0, 24)
        }

        val consentSwitch = Switch(this).apply {
            text = "Enable privacy-preserving passive monitoring"
            contentDescription = "Toggle consent for passive network monitoring"
            isChecked = current.monitoringConsented
        }

        consentSwitch.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked && !hasPreciseLocation()) {
                ActivityCompat.requestPermissions(
                    this,
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION,
                        Manifest.permission.READ_PHONE_STATE,
                    ),
                    REQ_PERMISSIONS,
                )
            }
            onConsentUpdated(isChecked)
        }

        val pauseButton = Button(this).apply {
            text = if (paused) "Resume Collection" else "Pause Collection"
            contentDescription = "Pause or resume telemetry collection"
            setOnClickListener {
                val nextPaused = !consentStore.isPaused()
                consentStore.setPaused(nextPaused)
                if (nextPaused) {
                    SamplingScheduler.cancelUploads(this@MainActivity)
                } else if (consentStore.load().monitoringConsented) {
                    SamplingScheduler.schedulePeriodicUploads(this@MainActivity)
                }
                text = if (nextPaused) "Resume Collection" else "Pause Collection"
                val cfg = consentStore.load()
                statusView.text = formatStatus(cfg.monitoringConsented, nextPaused, hasPreciseLocation())
            }
        }

        val withdrawButton = Button(this).apply {
            text = "Withdraw Consent & Delete Local Queue"
            contentDescription = "Withdraw consent and delete queued local events"
            setOnClickListener {
                consentSwitch.isChecked = false
                onOptOutAndClearLocalQueue()
            }
        }

        root.addView(title)
        root.addView(disclosure)
        root.addView(statusView)
        root.addView(consentSwitch)
        root.addView(pauseButton)
        root.addView(withdrawButton)

        setContentView(ScrollView(this).apply { addView(root) })
    }

    private fun hasPreciseLocation(): Boolean =
        ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED

    fun onConsentUpdated(monitoringConsented: Boolean) {
        val currentCap = consentStore.load().dailyActiveDataCapMb
        consentStore.saveConsent(
            monitoringConsented = monitoringConsented,
            activeTestsOptIn = false,
            dailyActiveDataCapMb = currentCap,
            paused = false,
        )
        if (monitoringConsented) {
            if (BuildConfig.INGEST_URL.isNotBlank() && BuildConfig.SUPABASE_ANON_KEY.isNotBlank()) {
                SamplingScheduler.schedulePeriodicUploads(this)
            }
            statusView.text = formatStatus(monitoringConsented, paused = false, hasPreciseLocation())
        } else {
            onOptOutAndClearLocalQueue()
        }
    }

    fun onOptOutAndClearLocalQueue() {
        consentStore.withdrawConsent()
        SamplingScheduler.cancelUploads(this)
        sessionRotator.reset()
        statusView.text = "Status: Withdrawing consent and clearing local queue..."
        val dao = AppOfflineDatabase.getInstance(this).telemetryDao()
        CoroutineScope(Dispatchers.IO).launch {
            QueueManager(dao).clearAllUserRequested()
            withContext(Dispatchers.Main) {
                statusView.text = "Status: Consent withdrawn; local queue cleared."
            }
        }
    }

    private fun formatStatus(consented: Boolean, paused: Boolean, preciseLoc: Boolean): String =
        when {
            !consented -> "Status: Collection disabled (no consent)."
            !preciseLoc -> "Status: Precise location not granted (collection paused for D-8)."
            paused -> "Status: Collection paused."
            BuildConfig.INGEST_URL.isBlank() -> "Status: Active locally (upload endpoint not configured)."
            else -> "Status: Active (passive monitoring only)."
        }

    companion object {
        private const val REQ_PERMISSIONS = 1001
    }
}
