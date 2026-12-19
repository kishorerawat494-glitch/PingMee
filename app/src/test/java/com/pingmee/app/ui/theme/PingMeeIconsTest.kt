package com.pingmee.app.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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

    @Test fun unmappedCategoriesKeepTheirKeyForNativeDrawing() {
        assertNull(PingMeeIcons.drawable("Unmapped category"))
        assertEquals("Unmapped category", PingMeeIcons.glyph("Unmapped category"))
    }
}
