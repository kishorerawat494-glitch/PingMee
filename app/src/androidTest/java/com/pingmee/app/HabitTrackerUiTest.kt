package com.pingmee.app

import android.content.Context
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import com.pingmee.app.ui.theme.PingMeeTheme
import com.pingmee.app.ui.utilities.HabitTrackerScreen
import com.pingmee.app.ui.utilities.markLinkedHabitsCompleted
import java.text.NumberFormat
import java.time.LocalDate
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Rule
import org.junit.Test

class HabitTrackerUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun lazyHistoryShowsLinkedHabitAndUpdatesProgressAfterLocalAndExternalCheckIns() {
        val owner = "habit-ui-test-${UUID.randomUUID()}"
        val key = "habits_$owner"
        val prefs = rule.activity.getSharedPreferences("pingmee_p2_utilities", Context.MODE_PRIVATE)
        val day = LocalDate.now()
        val total = 55
        val fixtures = JSONArray()
        repeat(total) { index ->
            fixtures.put(JSONObject()
                .put("id", "h-$index")
                .put("title", "Habit $index")
                .put("category", "Health")
                .put("completedDays", JSONArray())
                .put("linkedReminderId", if (index == 0 || index == total - 1) "test-reminder" else JSONObject.NULL))
        }
        prefs.edit().putString(key, fixtures.toString()).commit()
        try {
            rule.runOnUiThread {
                rule.activity.setContent {
                    PingMeeTheme(dark = false) { HabitTrackerScreen(owner) }
                }
            }
            rule.waitUntil(timeoutMillis = 5_000L) {
                rule.onAllNodesWithTag("habit_progress").fetchSemanticsNodes().isNotEmpty()
            }
            val numbers = NumberFormat.getIntegerInstance(rule.activity.resources.configuration.locales[0])
            fun progress(done: Int) = "${numbers.format(done)} / ${numbers.format(total)}"
            rule.onNodeWithTag("habit_progress").assertTextContains(progress(0))
            // Three header/date items precede the true lazy habit items.
            rule.onNodeWithTag("habit_list").performScrollToIndex(total + 2)
            rule.onNodeWithTag("habit_linked_h-54").assertIsDisplayed()
            rule.onNodeWithTag("habit_done_h-54").performClick()
            rule.waitUntil(timeoutMillis = 5_000L) {
                val saved = JSONArray(prefs.getString(key, "[]") ?: "[]")
                (0 until saved.length()).any {
                    val row = saved.getJSONObject(it)
                    row.optString("id") == "h-54" &&
                        row.optJSONArray("completedDays")?.optString(0) == day.toString()
                }
            }
            rule.onNodeWithTag("habit_list").performScrollToIndex(0)
            rule.onNodeWithTag("habit_progress").assertTextContains(progress(1))
            // A reminder completion from outside the screen must refresh the same owner's progress.
            rule.runOnIdle {
                markLinkedHabitsCompleted(rule.activity, owner, "test-reminder", day)
            }
            rule.waitUntil(timeoutMillis = 5_000L) {
                val saved = JSONArray(prefs.getString(key, "[]") ?: "[]")
                (0 until saved.length()).count {
                    saved.getJSONObject(it).optJSONArray("completedDays")?.optString(0) == day.toString()
                } == 2
            }
            rule.onNodeWithTag("habit_progress").assertTextContains(progress(2))
        } finally {
            prefs.edit().remove(key).commit()
        }
    }
}
