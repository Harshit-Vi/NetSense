package com.netsense.rci.battery

import com.netsense.rci.telemetry.BatchUploader
import com.netsense.rci.telemetry.UploadOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private class InMemoryConsentStorage : ConsentKeyValueStore {
    private val booleans = mutableMapOf<String, Boolean>()
    private val floats = mutableMapOf<String, Float>()

    override fun getBoolean(key: String, defaultValue: Boolean): Boolean =
        booleans[key] ?: defaultValue

    override fun putBoolean(key: String, value: Boolean) {
        booleans[key] = value
    }

    override fun getFloat(key: String, defaultValue: Float): Float =
        floats[key] ?: defaultValue

    override fun putFloat(key: String, value: Float) {
        floats[key] = value
    }
}

class ConsentAndUploaderTest {
    @Test
    fun consentStoreDefaultsOffAndPersistsAcrossRestarts() {
        val backing = InMemoryConsentStorage()
        val store1 = ConsentStore(backing)
        assertFalse(store1.load().monitoringConsented)
        assertFalse(store1.load().activeTestsOptIn)

        store1.saveConsent(monitoringConsented = true, activeTestsOptIn = true, dailyActiveDataCapMb = 15.0)
        val store2 = ConsentStore(backing)
        assertTrue(store2.load().monitoringConsented)
        assertTrue(store2.load().activeTestsOptIn)
        assertEquals(15.0, store2.load().dailyActiveDataCapMb, 0.01)

        store2.withdrawConsent()
        val store3 = ConsentStore(backing)
        assertFalse(store3.load().monitoringConsented)
        assertFalse(store3.load().activeTestsOptIn)
        assertTrue(store3.isPaused())
    }

    @Test
    fun uploaderClassifiesPermanentVsTransientHttpResponses() {
        assertEquals(UploadOutcome.SUCCESS, BatchUploader.classifyUploadResponse(200))
        assertEquals(UploadOutcome.PERMANENT_CLIENT_ERROR, BatchUploader.classifyUploadResponse(400))
        assertEquals(UploadOutcome.PERMANENT_CLIENT_ERROR, BatchUploader.classifyUploadResponse(413))
        assertEquals(UploadOutcome.TRANSIENT_RETRY, BatchUploader.classifyUploadResponse(429))
        assertEquals(UploadOutcome.TRANSIENT_RETRY, BatchUploader.classifyUploadResponse(503))
        assertEquals(UploadOutcome.TRANSIENT_RETRY, BatchUploader.classifyUploadResponse(-1))
    }
}
