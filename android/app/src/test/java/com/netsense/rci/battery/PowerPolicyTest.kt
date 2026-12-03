package com.netsense.rci.battery

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PowerPolicyTest {
    @Test
    fun activeTestsRequireOptInAndDataCapHeadroom() {
        val noOptIn = ConsentAndDataCapConfig(monitoringConsented = true, activeTestsOptIn = false)
        assertFalse(PowerPolicy.canRunActivePerformanceTest(noOptIn, 90, true, false, true))

        val capReached = ConsentAndDataCapConfig(
            monitoringConsented = true,
            activeTestsOptIn = true,
            dailyActiveDataCapMb = 10.0,
            estimatedMbUsedToday = 10.0,
        )
        assertFalse(PowerPolicy.canRunActivePerformanceTest(capReached, 90, true, false, true))

        val eligible = ConsentAndDataCapConfig(
            monitoringConsented = true,
            activeTestsOptIn = true,
            dailyActiveDataCapMb = 10.0,
            estimatedMbUsedToday = 2.0,
        )
        assertTrue(PowerPolicy.canRunActivePerformanceTest(eligible, 80, false, false, true))
    }
}
