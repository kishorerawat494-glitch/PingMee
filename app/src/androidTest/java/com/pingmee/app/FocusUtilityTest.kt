package com.pingmee.app

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.pingmee.app.ui.theme.PingMeeTheme
import com.pingmee.app.ui.utilities.FocusPomodoroScreen
import com.pingmee.app.ui.utilities.FocusTimerState
import com.pingmee.app.ui.utilities.FocusTimerStore
import com.pingmee.app.ui.utilities.PomodoroPreset
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class FocusUtilityTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun mount(owner: String) {
        rule.runOnUiThread {
            rule.activity.setContent {
                PingMeeTheme {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        FocusPomodoroScreen(owner = owner)
                    }
                }
            }
        }
        rule.waitUntil(5_000) {
            runCatching { rule.onNodeWithTag("focus_start_pause").assertIsEnabled() }.isSuccess
        }
    }

    @Test fun resetAndPresetSwitchRequireConfirmation() {
        val owner = "focus-test-" + UUID.randomUUID()
        val context = rule.activity.applicationContext
        try {
            mount(owner)
            rule.onNodeWithTag("focus_start_pause").performScrollTo().performClick()
            rule.waitUntil(5_000) {
                FocusTimerStore.load(context, owner).runId != null &&
                    runCatching { rule.onNodeWithTag("focus_reset").assertIsEnabled() }.isSuccess
            }
            val run = FocusTimerStore.load(context, owner).runId
            rule.onNodeWithTag("focus_reset").performScrollTo().performClick()
            rule.onNodeWithTag("focus_discard_dialog").assertIsDisplayed()
            rule.onNodeWithTag("focus_discard_cancel").performClick()
            assertEquals(run, FocusTimerStore.load(context, owner).runId)

            rule.onNodeWithTag("focus_preset_short_break").performScrollTo().performClick()
            rule.onNodeWithTag("focus_discard_dialog").assertIsDisplayed()
            rule.onNodeWithTag("focus_discard_confirm").performClick()
            rule.waitUntil(5_000) {
                val state = FocusTimerStore.load(context, owner)
                state.runId == null && state.preset == PomodoroPreset.SHORT_BREAK
            }
        } finally {
            FocusTimerStore.clearOwner(context, owner)
        }
    }

    @Test fun historyExpandsAndDeleteRequiresConfirmation() {
        val owner = "focus-test-" + UUID.randomUUID()
        val context = rule.activity.applicationContext
        try {
            repeat(12) {
                val now = System.currentTimeMillis()
                FocusTimerStore.update(context, owner) {
                    FocusTimerState(remainingMs = PomodoroPreset.FOCUS.durationMs - 60_000L)
                }
                FocusTimerStore.logAndReset(context, owner, now)
            }
            val oldest = FocusTimerStore.loadLogs(context, owner).last()
            mount(owner)
            rule.onNodeWithTag("focus_show_more").performScrollTo().performClick()
            rule.onNodeWithTag("focus_delete_" + oldest.id).performScrollTo().performClick()
            rule.onNodeWithTag("focus_delete_dialog").assertIsDisplayed()
            rule.onNodeWithTag("focus_delete_cancel").performClick()
            assertEquals(12, FocusTimerStore.loadLogs(context, owner).size)

            rule.onNodeWithTag("focus_delete_" + oldest.id).performScrollTo().performClick()
            rule.onNodeWithTag("focus_delete_confirm").performClick()
            rule.waitUntil(5_000) { FocusTimerStore.loadLogs(context, owner).size == 11 }
        } finally {
            FocusTimerStore.clearOwner(context, owner)
        }
    }
}
