package com.pingmee.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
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

    @Test fun guestPlanningAndSpeakFallback() {
        find(R.string.tour_continue).performClick()
        find(R.string.tour_skip).performClick()
        if (BuildConfig.PINGMEE_SUPABASE_URL.isNotEmpty()) {
            find(R.string.auth_trial).performScrollTo().performClick()
        }
        find(R.string.pm_at_a_glance).assertIsDisplayed()
        find(R.string.nav_tasks).performClick()
        find(R.string.pm_search_reminders).assertIsDisplayed()
        find(R.string.nav_planner).performClick()
        find(R.string.pm_month).assertIsDisplayed()
        find(R.string.nav_events).performClick()
        rule.onNodeWithText("+ " + label(R.string.pm_birthday)).performClick()
        find(R.string.pm_cancel).performClick()
        find(R.string.nav_home).performClick()
        find(R.string.pm_notes).performClick()
        find(R.string.pm_add_note).assertIsDisplayed()
        find(R.string.nav_home).performClick()
        find(R.string.pm_utilities).performClick()
        find(R.string.util_tools).performClick()
        find(R.string.util_units).assertIsDisplayed()
        find(R.string.nav_speak).performClick()
        if (BuildConfig.PINGMEE_SUPABASE_URL.isEmpty()) find(R.string.voice_unavailable).assertExists()
        find(R.string.voice_type).performClick()
        find(R.string.pm_save).assertIsNotEnabled()
        rule.onAllNodes(hasSetTextAction() and hasAnyAncestor(isDialog())).onFirst().performTextInput("QA reminder")
        find(R.string.pm_save).performClick()
        find(R.string.nav_tasks).performClick()
        find(R.string.pm_all).performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("QA reminder").fetchSemanticsNodes().isNotEmpty()
        }
    }
}
