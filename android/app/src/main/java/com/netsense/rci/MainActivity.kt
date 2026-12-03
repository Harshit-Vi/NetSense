package com.netsense.rci

import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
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

/**
 * Entry point managing persistent informed-consent state, pause/resume,
 * opt-out with local queue deletion, and active performance-test data-cap controls.
 */
class MainActivity : AppCompatActivity() {
    private lateinit var consentStore: ConsentStore
    private val sessionRotator = SessionRotator()
    private lateinit var statusView: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        consentStore = ConsentStore(SharedPreferencesConsentStorage(this))

        val current = consentStore.load()
        val paused = consentStore.isPaused()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 48, 48, 48)
        }

        val title = TextView(this).apply {
            text = "NetSense Rural Connectivity"
            textSize = 22f
        }
        val disclosure = TextView(this).apply {
            text = "Collects coarse 7-char geohash cells, 15-min UTC time buckets, and signal quality " +
                "only after explicit consent. Never collects raw GPS, contacts, or IMEI/IMSI."
            setPadding(0, 16, 0, 24)
        }
        statusView = TextView(this).apply {
            text = formatStatus(current.monitoringConsented, current.activeTestsOptIn, paused)
            setPadding(0, 0, 0, 24)
        }

        val consentSwitch = Switch(this).apply {
            text = "Enable privacy-preserving passive monitoring"
            contentDescription = "Toggle consent for passive network monitoring"
            isChecked = current.monitoringConsented
        }
        val activeSwitch = Switch(this).apply {
            text = "Opt in to active speed/latency tests (10 MB/day cap)"
            contentDescription = "Toggle opt-in for active performance tests"
            isChecked = current.activeTestsOptIn
            isEnabled = current.monitoringConsented
        }

        consentSwitch.setOnCheckedChangeListener { _, isChecked ->
            activeSwitch.isEnabled = isChecked
            if (!isChecked) activeSwitch.isChecked = false
            onConsentUpdated(isChecked, activeSwitch.isChecked, 10.0)
        }
        activeSwitch.setOnCheckedChangeListener { _, isChecked ->
            onConsentUpdated(consentSwitch.isChecked, isChecked, 10.0)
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
                statusView.text = formatStatus(cfg.monitoringConsented, cfg.activeTestsOptIn, nextPaused)
            }
        }

        val withdrawButton = Button(this).apply {
            text = "Withdraw Consent & Delete Local Queue"
            contentDescription = "Withdraw consent and delete queued local events"
            setOnClickListener {
                consentSwitch.isChecked = false
                activeSwitch.isChecked = false
                activeSwitch.isEnabled = false
                onOptOutAndClearLocalQueue()
            }
        }

        root.addView(title)
        root.addView(disclosure)
        root.addView(statusView)
        root.addView(consentSwitch)
        root.addView(activeSwitch)
        root.addView(pauseButton)
        root.addView(withdrawButton)

        setContentView(ScrollView(this).apply { addView(root) })
    }

    fun onConsentUpdated(
        monitoringConsented: Boolean,
        activeTestsOptIn: Boolean,
        dailyActiveDataCapMb: Double,
    ) {
        consentStore.saveConsent(monitoringConsented, activeTestsOptIn, dailyActiveDataCapMb, paused = false)
        if (monitoringConsented) {
            SamplingScheduler.schedulePeriodicUploads(this)
            statusView.text = formatStatus(monitoringConsented, activeTestsOptIn, paused = false)
        } else {
            onOptOutAndClearLocalQueue()
        }
    }

    fun onOptOutAndClearLocalQueue() {
        consentStore.withdrawConsent()
        SamplingScheduler.cancelUploads(this)
        sessionRotator.reset()
        val dao = AppOfflineDatabase.getInstance(this).telemetryDao()
        CoroutineScope(Dispatchers.IO).launch {
            QueueManager(dao).clearAllUserRequested()
            withContext(Dispatchers.Main) {
                statusView.text = "Status: Consent withdrawn; local queue cleared."
            }
        }
    }

    private fun formatStatus(consented: Boolean, activeOptIn: Boolean, paused: Boolean): String =
        when {
            !consented -> "Status: Collection disabled (no consent)."
            paused -> "Status: Collection paused."
            activeOptIn -> "Status: Active (passive + opt-in active tests, 10 MB/day cap)."
            else -> "Status: Active (passive monitoring only)."
        }
}
