package com.netsense.rci.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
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
        composeRule.onNodeWithText("NetSense").assertIsDisplayed()
        composeRule.onNodeWithText("Start Collection").assertIsDisplayed()
    }
}
