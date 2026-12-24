package com.pingmee.app

import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.pingmee.app.data.GUEST_OWNER
import com.pingmee.app.data.QuickNote
import com.pingmee.app.ui.theme.PingMeeTheme
import com.pingmee.app.ui.utilities.NoteEditor
import org.junit.Rule
import org.junit.Test

class NoteEditorRegressionTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun checklistRequiresNameAndEnforcesCharacterLimit() {
        val dao = (rule.activity.application as PingMeeApp).notes
        rule.runOnUiThread {
            rule.activity.setContent {
                PingMeeTheme(dark = false) {
                    NoteEditor(null, emptyList(), null, GUEST_OWNER, dao,
                        startChecklist = true, onDismiss = {})
                }
            }
        }
        rule.onNodeWithTag("util_note_editor_content").performScrollTo().performTextReplacement("Milk")
        rule.onNodeWithTag("util_note_editor_save").assertIsNotEnabled()
        rule.onNodeWithText(rule.activity.getString(R.string.util_note_title_required)).assertIsDisplayed()
        rule.onNodeWithTag("util_note_editor_title").performScrollTo().performTextReplacement("Groceries")
        rule.onNodeWithTag("util_note_editor_save").assertIsEnabled()
        rule.onNodeWithTag("util_note_editor_content").performScrollTo().performTextReplacement("x".repeat(501))
        rule.onNodeWithTag("util_note_editor_save").assertIsNotEnabled()
    }

    @Test fun staleEditorPreservesDraftAndReloadsLatest() {
        val dao = (rule.activity.application as PingMeeApp).notes
        val source = mutableStateOf(QuickNote("note-id", "Title", "Initial", false, "", null, 1L, GUEST_OWNER))
        rule.runOnUiThread {
            rule.activity.setContent {
                PingMeeTheme(dark = false) {
                    NoteEditor(source.value, emptyList(), null, GUEST_OWNER, dao, onDismiss = {})
                }
            }
        }
        rule.onNodeWithTag("util_note_editor_content").performScrollTo().performTextReplacement("Unsaved draft")
        rule.runOnIdle { source.value = source.value.copy(content = "Latest cloud value", updatedAt = 2L) }
        rule.onNodeWithTag("util_note_editor_save").assertIsNotEnabled()
        rule.onNodeWithTag("util_note_editor_content").performScrollTo().assertTextContains("Unsaved draft")
        rule.onNodeWithTag("util_note_copy_draft").performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag("util_note_reload_latest").performScrollTo().performClick()
        rule.onNodeWithTag("util_note_editor_content").performScrollTo().assertTextContains("Latest cloud value")
        rule.onNodeWithTag("util_note_editor_save").assertIsEnabled()
    }
}
