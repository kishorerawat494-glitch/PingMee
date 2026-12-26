package com.pingmee.app.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Test

class PingMeeBackdropTest {
    @Test fun allMainAndUtilityDestinationsUseTheirApprovedBackdrop() {
        val expected = mapOf(
            "Home" to PageBackdrop.HOME,
            "Tasks" to PageBackdrop.TASKS,
            "Planner" to PageBackdrop.PLANNER,
            "Occasions" to PageBackdrop.EVENTS,
            "Inbox" to PageBackdrop.INBOX,
            "Notes" to PageBackdrop.NOTES,
            "Calculator" to PageBackdrop.CALCULATOR,
            "Habits" to PageBackdrop.HABITS,
            "Focus" to PageBackdrop.FOCUS,
            "Expenses" to PageBackdrop.EXPENSES,
        )
        expected.forEach { (route, background) ->
            assertEquals(background, backdropForNavigation(route))
        }
        assertEquals(expected.size, expected.values.toSet().size)
        assertEquals(PageBackdrop.EVENTS, backdropForNavigation("Events"))
        assertEquals(PageBackdrop.TODO, backdropForNavigation("Notes", checklistOnly = true))
        assertEquals(PageBackdrop.HOME, backdropForNavigation("unknown"))
    }
}
