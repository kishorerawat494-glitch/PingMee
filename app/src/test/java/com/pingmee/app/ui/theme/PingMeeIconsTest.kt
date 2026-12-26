package com.pingmee.app.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import com.pingmee.app.R
import org.junit.Test

class PingMeeIconsTest {
    @Test fun dateAndTimeControlsAreDistinctFromEventNavigation() {
        val date = PingMeeIcons.drawable("Date")
        assertEquals(PingMeeIcons.drawable("Planner"), date)
        val icons = listOf(date, PingMeeIcons.drawable("Clock"), PingMeeIcons.drawable("Events"))
        icons.forEach { assertNotNull(it) }
        assertEquals(3, icons.toSet().size)
    }

    @Test fun navigationAndSpeakHaveDistinctIcons() {
        val icons = listOf("Home", "Tasks", "Planner", "Occasions", "Speak")
            .map { PingMeeIcons.drawable(it) }
        icons.forEach { assertNotNull(it) }
        assertEquals(5, icons.toSet().size)
    }

    @Test fun approvedNavigationArtworkIsFullColorAndSeparateFromControls() {
        val expected = mapOf(
            "Home" to R.drawable.pm_nav_home,
            "Tasks" to R.drawable.pm_nav_tasks,
            "Planner" to R.drawable.pm_nav_planner,
            "Occasions" to R.drawable.pm_nav_events,
            "Speak" to R.drawable.pm_nav_voice,
        )
        expected.forEach { (key, resource) ->
            val icon = PingMeeIcons.navigationAction(key)
            assertEquals(resource, icon.resource)
            assertTrue(icon.fullColor)
            assertNotSame(PingMeeIcons.action(key), icon)
        }
        assertSame(PingMeeIcons.navigationAction("Occasions"), PingMeeIcons.navigationAction("Events"))
        assertEquals(5, expected.values.toSet().size)
        assertEquals(R.drawable.pm_line_planner, PingMeeIcons.drawable("Date"))
        assertEquals(R.drawable.pm_line_mic, PingMeeIcons.drawable("Microphone"))
    }

    @Test fun aliasesUseTheSameArtwork() {
        for ((alias, key) in listOf("Microphone" to "Speak", "Event" to "Events",
            "Occasions" to "Events", "Checklists" to "Tasks")) {
            assertEquals(PingMeeIcons.drawable(key), PingMeeIcons.drawable(alias))
        }
    }

    @Test fun eventRowsUseBundledFullColorArtworkWithoutChangingNavigation() {
        val catalog = PingMeeIcons
        fun row(category: String, kind: String? = null) = catalog.action(catalog.reminderKey(category, kind))
        assertEquals(R.drawable.pm_category_birthday, row("Birthday").resource)
        assertEquals(R.drawable.pm_category_work_anniversary, row("Anniversary", "Work").resource)
        assertEquals(R.drawable.pm_category_wedding_anniversary, row("Anniversary", "Personal").resource)
        assertEquals(R.drawable.pm_category_event, row("Event", "Other").resource)
        assertTrue(row("Birthday").fullColor)
        assertNotSame(catalog.action("Occasions"), row("Event"))
        assertEquals(4, setOf(row("Birthday").resource, row("Anniversary").resource,
            row("Anniversary", "Work").resource, row("Event").resource).size)
    }

    @Test fun allBundledKeysHaveDistinctStaticResources() {
        val icons = ReminderIconKeys.keys.map { PingMeeIcons.action("category:$it") }
        icons.forEach { assertNotNull(it.resource); assertTrue(it.fullColor) }
        assertEquals(100, icons.map { it.resource }.toSet().size)
        assertEquals(R.drawable.pm_category_task, PingMeeIcons.drawable("category:unknown"))
    }

    @Test fun sharedControlsNeverSilentlyUseTheFallbackBell() {
        for (key in listOf("Utilities", "Family", "Quick Notes", "Habits", "Focus Mode", "Calculator",
            "Expenses", "Play", "Pause", "Camera", "Alarm", "Appearance", "Language", "Lock", "Delete", "Repeat")) {
            assertNotSame(key, PingMeeIcons.Notifications, PingMeeIcons.action(key))
        }
        assertSame(PingMeeIcons.action("Speak"), PingMeeIcons.action("Microphone"))
        assertSame(PingMeeIcons.action("Expenses"), PingMeeIcons.action("Wallet"))
    }

    @Test fun unmappedCategoriesKeepTheirKeyAndUseTheFallbackBell() {
        assertSame(PingMeeIcons.Notifications, PingMeeIcons.action("Unmapped category"))
        assertNull(PingMeeIcons.drawable("Unmapped category"))
        assertEquals("Unmapped category", PingMeeIcons.glyph("Unmapped category"))
    }
}
