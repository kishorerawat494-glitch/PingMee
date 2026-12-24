package com.pingmee.app

import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.pingmee.app.alarm.AlarmScheduleReceipt
import com.pingmee.app.data.GUEST_OWNER
import com.pingmee.app.data.SpeakDraft
import com.pingmee.app.speak.GeminiLiveSession
import com.pingmee.app.ui.speak.SpeakConfirmDialog
import com.pingmee.app.ui.speak.SpeakDraftEditor
import com.pingmee.app.ui.speak.SpeakResultSheet
import com.pingmee.app.ui.speak.completedSpeakDraftRow
import com.pingmee.app.ui.theme.PingMeeTheme
import com.pingmee.app.ui.navigation.reminderClockFormatter
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.DecimalStyle
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SpeakConfirmationResultTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun rejectThenAcceptShowsOnlyVerifiedResult() {
        val request = mutableStateOf<GeminiLiveSession.ShiftConfirmation?>(GeminiLiveSession.ShiftConfirmation("Move Morning walk to 18:30"))
        val running = mutableStateOf(true)
        val receipt = mutableStateOf<GeminiLiveSession.SpeakReceipt?>(null)
        val result = mutableStateOf<GeminiLiveSession.ResultRow?>(null)
        val due = LocalDateTime.now().plusDays(1).withHour(18).withMinute(30).withSecond(0).withNano(0)
        rule.runOnUiThread {
            rule.activity.setContent {
                PingMeeTheme(dark = false) {
                    request.value?.let { SpeakConfirmDialog(it) }
                    if (!running.value && request.value == null && (result.value != null || receipt.value != null)) {
                        SpeakResultSheet(listOfNotNull(result.value), receipt.value, "24h", onDismiss = { result.value = null; receipt.value = null })
                    }
                }
            }
        }
        val rejected = requireNotNull(request.value)
        rule.onNodeWithText("Move Morning walk to 18:30").assertIsDisplayed()
        rule.onNodeWithTag("speak_confirm_reject").performClick()
        assertEquals(false, kotlinx.coroutines.runBlocking { kotlinx.coroutines.withTimeout(5_000L) { rejected.answer.await() } })
        val declined = rule.activity.getString(R.string.voice_receipt_declined)
        rule.runOnIdle {
            request.value = null; running.value = false
            receipt.value = GeminiLiveSession.SpeakReceipt(rule.activity.getString(R.string.speak_badge_cancelled), declined, emptyList())
        }
        rule.onNodeWithTag("speak_confirm_dialog").assertDoesNotExist()
        rule.onNodeWithTag("speak_result_sheet").assertIsDisplayed()
        rule.onNodeWithText(declined).assertIsDisplayed()
        rule.onNodeWithText(rule.activity.getString(R.string.voice_receipt_saved, 1)).assertDoesNotExist()
        rule.onNodeWithTag("speak_result_alarm").assertDoesNotExist()
        rule.onNodeWithTag("speak_result_dismiss").performScrollTo().performClick()
        rule.onNodeWithTag("speak_result_sheet").assertDoesNotExist()

        val accepted = GeminiLiveSession.ShiftConfirmation("Move Morning walk to 18:30")
        rule.runOnIdle { request.value = accepted; running.value = true }
        rule.onNodeWithTag("speak_confirm_accept").performClick()
        assertEquals(true, kotlinx.coroutines.runBlocking { kotlinx.coroutines.withTimeout(5_000L) { accepted.answer.await() } })
        rule.runOnIdle {
            request.value = null
            result.value = GeminiLiveSession.ResultRow("example", "Morning walk", AlarmScheduleReceipt.EXACT,
                due.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), "update")
        }
        rule.onNodeWithTag("speak_result_sheet").assertDoesNotExist()
        rule.runOnIdle { running.value = false }
        rule.onNodeWithTag("speak_result_sheet").assertIsDisplayed()
        rule.onNodeWithText("Morning walk").assertIsDisplayed()
        rule.onNodeWithTag("speak_result_due").assertTextContains(due.format(reminderClockFormatter(rule.activity.resources.configuration.locales[0], true)), substring = true)
        rule.onNodeWithTag("speak_result_due").assertTextContains(due.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(rule.activity.resources.configuration.locales[0]).withDecimalStyle(DecimalStyle.of(rule.activity.resources.configuration.locales[0]))), substring = true)
        rule.onNodeWithTag("speak_result_alarm").assertIsDisplayed()
        rule.onNodeWithText(rule.activity.getString(R.string.alarm_exact_saved)).assertIsDisplayed()
        rule.onNodeWithTag("speak_result_dismiss").performScrollTo().performClick()
        rule.onNodeWithTag("speak_result_sheet").assertDoesNotExist()
    }

    @Test fun draftEditorCompletionShowsDueTimeAndFailedAlarmTruthfully() {
        val due = LocalDateTime.now().plusDays(2).withHour(17).withMinute(20).withSecond(0).withNano(0)
        val draft = SpeakDraft("draft-id", GUEST_OWNER, "Call bank", "", "en-IN", System.currentTimeMillis())
        val editing = mutableStateOf(true)
        val row = mutableStateOf<GeminiLiveSession.ResultRow?>(null)
        rule.runOnUiThread {
            rule.activity.setContent {
                PingMeeTheme(dark = false) {
                    if (editing.value) SpeakDraftEditor(
                        draft = draft, owner = GUEST_OWNER, timeFormatMode = "24h", saving = false, errorRes = 0,
                        onClearError = {}, onDismiss = { editing.value = false },
                        onSave = { title, _, whenLocal ->
                            row.value = completedSpeakDraftRow(draft.id, title, AlarmScheduleReceipt.FAILED, whenLocal)
                            editing.value = false
                        },
                        initialDateTime = due,
                    )
                    row.value?.let { SpeakResultSheet(listOf(it), null, "24h", onDismiss = { row.value = null }) }
                }
            }
        }
        rule.onNodeWithTag("speak_draft_save").performClick()
        rule.onNodeWithTag("speak_result_sheet").assertIsDisplayed()
        rule.onNodeWithText("Call bank").assertIsDisplayed()
        rule.onNodeWithTag("speak_result_due").assertTextContains(due.format(reminderClockFormatter(rule.activity.resources.configuration.locales[0], true)), substring = true)
        assertEquals(due.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), row.value?.dueAt)
        rule.onNodeWithText(rule.activity.getString(R.string.speak_result_no_alert)).assertIsDisplayed()
        rule.onNodeWithTag("speak_result_dismiss").performScrollTo().performClick()
        rule.onNodeWithTag("speak_result_sheet").assertDoesNotExist()
    }
}
