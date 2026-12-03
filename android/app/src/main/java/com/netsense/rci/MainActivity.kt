package com.netsense.rci

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.netsense.rci.battery.ConsentAndDataCapConfig
import com.netsense.rci.battery.SamplingScheduler
import com.netsense.rci.privacy.SessionRotator
import com.netsense.rci.storage.AppOfflineDatabase
import com.netsense.rci.storage.QueueManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Entry point managing informed-consent state, opt-out, local queue deletion,
 * and active performance-test data-cap controls.
 */
class MainActivity : AppCompatActivity() {
    private var consentConfig = ConsentAndDataCapConfig()
    private val sessionRotator = SessionRotator()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
    }

    fun onConsentUpdated(
        monitoringConsented: Boolean,
        activeTestsOptIn: Boolean,
        dailyActiveDataCapMb: Double,
    ) {
        consentConfig = consentConfig.copy(
            monitoringConsented = monitoringConsented,
            activeTestsOptIn = activeTestsOptIn,
            dailyActiveDataCapMb = dailyActiveDataCapMb,
        )
        if (monitoringConsented) {
            SamplingScheduler.schedulePeriodicUploads(this)
        } else {
            onOptOutAndClearLocalQueue()
        }
    }

    fun onOptOutAndClearLocalQueue() {
        SamplingScheduler.cancelUploads(this)
        sessionRotator.reset()
        val dao = AppOfflineDatabase.getInstance(this).telemetryDao()
        CoroutineScope(Dispatchers.IO).launch {
            QueueManager(dao).clearAllUserRequested()
        }
    }
}
