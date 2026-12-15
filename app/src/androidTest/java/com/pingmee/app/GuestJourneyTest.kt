package com.pingmee.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.SemanticsNodeInteraction
import com.pingmee.app.data.UserPrefs
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class GuestJourneyTest {
    @get:Rule(order = 0) val microphone = androidx.test.rule.GrantPermissionRule.grant(android.Manifest.permission.RECORD_AUDIO)
    @get:Rule(order = 1) val rule = createAndroidComposeRule<MainActivity>()

    private fun label(id: Int) = rule.activity.getString(id)

    private fun find(id: Int): SemanticsNodeInteraction {
        val matches = rule.onAllNodesWithText(label(id))
        rule.waitUntil(15_000) { matches.fetchSemanticsNodes().isNotEmpty() }
        return matches.onLast()
    }

    private fun findTag(tag: String): SemanticsNodeInteraction {
        rule.waitUntil(15_000) { rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
        return rule.onNodeWithTag(tag)
    }

    private fun preferences(): UserPrefs.Settings =
        runBlocking { (rule.activity.application as PingMeeApp).prefs.settings.first() }

    @Test fun guestPlanningAndSpeakFallback() {
        find(R.string.setup_terms_accept).performClick()
        find(R.string.tour_continue).performClick()
        find(R.string.setup_not_now).performClick()
        find(R.string.setup_use_approx).performClick()
        find(R.string.setup_speak_skip).performClick()
        find(R.string.setup_start_using).performClick()
        find(R.string.tour_skip).performClick()
        if (BuildConfig.PINGMEE_SUPABASE_URL.isNotEmpty()) {
            findTag("auth_continue_guest").performScrollTo().assertIsDisplayed()
            assertNull(preferences().guestTrialEndsAt)
            // Returning to an interrupted welcome must still offer Guest without spending trial time.
            rule.activityRule.scenario.recreate()
            findTag("auth_continue_guest").performScrollTo().assertIsEnabled().performClick()
        }
        // Assert Home, not a heading removed by the redesign.
        findTag("home_inbox_button").assertIsDisplayed()
        rule.waitUntil(15_000) { preferences().guestTrialEndsAt != null }
        val deadline = requireNotNull(preferences().guestTrialEndsAt)
        assertTrue(deadline > System.currentTimeMillis())
        assertNull(preferences().activeAuthId)
        rule.activityRule.scenario.recreate()
        findTag("home_inbox_button").assertIsDisplayed()
        assertEquals(deadline, preferences().guestTrialEndsAt)
        findTag("nav_tab_tasks").performClick()
        find(R.string.pm_search_reminders).assertIsDisplayed()
        findTag("nav_tab_planner").performClick()
        find(R.string.pm_month).assertIsDisplayed()
        findTag("nav_tab_occasions").performClick()
        rule.onNodeWithText("+ " + label(R.string.pm_birthday)).performClick()
        find(R.string.pm_cancel).performClick()

        // Notes CRUD via stable tags (avoids fragile text ambiguity and off-screen scroll timeouts)
        findTag("nav_tab_home").performClick()
        findTag("home_tile_notes").performScrollTo().performClick()
        findTag("util_notes_search").assertIsDisplayed()
        findTag("notes_add_fab").assertIsDisplayed().assertIsEnabled().performClick()
        findTag("util_note_editor_title").performTextInput("Guest Note")
        findTag("util_note_editor_content").performTextInput("Initial note body")
        findTag("util_note_editor_save").assertIsEnabled().performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("Guest Note").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("Guest Note").assertIsDisplayed()
        rule.onNodeWithText("Initial note body").assertIsDisplayed()

        find(R.string.pm_edit).performClick()
        findTag("util_note_editor_content").performTextReplacement("Updated note body")
        findTag("util_note_editor_save").performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("Updated note body").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("Updated note body").assertIsDisplayed()

        find(R.string.pm_edit).performClick()
        findTag("util_note_editor_delete").performClick()
        findTag("util_note_editor_confirm_delete").performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("Guest Note").fetchSemanticsNodes().isEmpty()
        }
        rule.onNodeWithText("Guest Note").assertDoesNotExist()

        // To-do checklist create + toggle via Utilities menu
        findTag("nav_tab_home").performClick()
        findTag("home_tile_utilities").performScrollTo().performClick()
        findTag("util_menu_todo").performClick()
        findTag("notes_add_fab").assertIsDisplayed().assertIsEnabled().performClick()
        findTag("util_note_editor_title").performTextInput("Shopping List")
        findTag("util_note_editor_content").performTextInput("Milk\nBread")
        findTag("util_note_editor_save").assertIsEnabled().performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("Shopping List").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("Milk").performClick()

        // Utilities calculator check
        findTag("nav_tab_home").performClick()
        findTag("home_tile_utilities").performScrollTo().performClick()
        findTag("util_menu_calculator").performClick()
        find(R.string.util_units).assertIsDisplayed()

        // Speak manual fallback check
        findTag("nav_tab_speak").performClick()
        if (BuildConfig.PINGMEE_SUPABASE_URL.isEmpty()) find(R.string.voice_unavailable).assertExists()
        find(R.string.voice_type).performClick()
        find(R.string.pm_save).assertIsNotEnabled()
        rule.onAllNodes(hasSetTextAction() and hasAnyAncestor(isDialog())).onFirst().performTextInput("QA reminder")
        find(R.string.pm_save).performClick()
        findTag("nav_tab_tasks").performClick()
        find(R.string.pm_all).performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("QA reminder").fetchSemanticsNodes().isNotEmpty()
        }
    }
}
