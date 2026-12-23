package com.pingmee.app.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertNotSame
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

    @Test fun aliasesUseTheSameArtwork() {
        for ((alias, key) in listOf("Microphone" to "Speak", "Event" to "Events",
            "Occasions" to "Events", "Checklists" to "Tasks")) {
            assertEquals(PingMeeIcons.drawable(key), PingMeeIcons.drawable(alias))
        }
    }

    @Test fun eventRowsUseTheSameActionsAsTheirHomeAndEditorRepresentations() {
        val catalog = PingMeeIcons
        fun row(category: String, kind: String? = null) = catalog.action(catalog.reminderKey(category, kind))
        assertSame(catalog.action("Birthdays"), row("Birthday"))
        assertSame(catalog.action("Work"), row("Anniversary", "Work"))
        assertSame(catalog.action("Wedding Anniversary"), row("Anniversary", "Personal"))
        assertSame(catalog.action("Date"), row("Event", "Other"))
        assertNotSame(catalog.action("Occasions"), row("Event"))
        assertEquals(4, setOf(row("Birthday"), row("Anniversary"), row("Anniversary", "Work"), row("Event")).size)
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
