package com.netsense.rci.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import com.netsense.rci.R
import com.netsense.rci.telemetry.CollectionState
import com.netsense.rci.telemetry.StopReason
import com.netsense.rci.telemetry.UploadState
import com.netsense.rci.ui.monitor.NetSenseHomeScreen
import org.junit.Rule
import org.junit.Test

/**
 * Instrumented Compose UI tests (run via connectedProdDebugAndroidTest on device/emulator).
 */
class ScreenStatesComposeTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun monitorScreenRendersStoppedAndWaitingStates() {
        composeRule.setContent {
            NetSenseHomeScreen(
                consented = true,
                paused = false,
                collectionState = CollectionState.Stopped(StopReason.USER_STOPPED),
                uploadState = UploadState.WaitingForNetwork(queuedCount = 3, oldestAgeMin = 5L),
                missingPermission = null,
                showSettingsRecovery = false,
                onConsentChanged = {},
                onRequestPermissions = {},
                onOpenSettings = {},
                onStartCollection = {},
                onStopCollection = {},
                onTogglePause = {},
                onWithdraw = {},
                debugTestEventId = null,
                onCreateDebugTestEvent = null,
            )
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        for (label in listOf(
            R.string.app_name,
            R.string.status_collection_stopped_user,
            R.string.status_upload_waiting_network,
            R.string.action_start_collection,
        )) {
            composeRule.onNodeWithText(context.getString(label)).performScrollTo().assertIsDisplayed()
        }
    }
}
