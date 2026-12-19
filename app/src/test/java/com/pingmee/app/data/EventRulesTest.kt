package com.pingmee.app.data

import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class EventRulesTest {
    private fun at(date: String) = Instant.parse(date).toEpochMilli()
    private val now = at("2026-12-01T00:00:00Z")
    private fun item(id: String, kind: String, anchor: String, subtype: String? = null) =
        Reminder(id, id, at(anchor), at(anchor), "UTC", kind, "Normal", EventRules.defaultRepeat(kind),
            "", id, "en", eventCategory = subtype)

    @Test fun fourFiltersUseNextOccurrenceAndRetainAnniversarySubtypes() {
        val items = listOf(
            item("work", "Anniversary", "2020-01-01T09:00:00Z", "Work"),
            item("birthday", "Birthday", "2000-12-06T18:00:00Z"),
            item("wedding", "Anniversary", "2022-12-06T13:00:00Z", "Personal"),
            item("other", "Event", "2026-12-07T10:00:00Z", "Other").copy(dueAt = now),
            item("ordinary", "Other", "2026-12-02T10:00:00Z"),
            item("done", "Event", "2026-12-02T10:00:00Z").copy(done = true),
        )
        fun ids(tab: String, query: String = "") = EventRules.rows(items, tab, query, now).map { it.reminder.id }
        assertEquals(listOf("All", "Birthday", "Anniversary", "Event"), EventRules.filters)
        assertEquals(listOf("wedding", "birthday", "other", "work"), ids("All"))
        assertEquals(listOf("wedding", "work"), ids("Anniversary"))
        assertEquals(listOf("birthday"), ids("Birthday"))
        assertEquals(listOf("other"), ids("Event"))
        assertTrue(ids("Event", "birthday").isEmpty())
        assertEquals(at("2027-01-01T09:00:00Z"), EventRules.rows(items,"All","",now).last().occurrence)
    }

    @Test fun newEventRulesPreserveExistingRepeatsAndOrdinaryTasks() {
        for (type in listOf("Birthday", "Anniversary", "Event")) {
            assertEquals(listOf("Yearly", "Once"), EventRules.options(type, null))
            assertFalse(EventRules.validNewRepeat(type, "Semiannual"))
            assertFalse(EventRules.validNewRepeat(type, "Monthly"))
            assertEquals(if (type == "Event") "Once" else "Yearly", EventRules.defaultRepeat(type))
        }
        val old = item("legacy", "Event", "2024-01-01T09:00:00Z").copy(repeatRule = "Monthly")
        assertTrue("Monthly" in EventRules.options("Event", old))
        assertEquals("Event", EventRules.categoryForEditor("Other", true))
        assertTrue(EventRules.validNewRepeat(EventRules.categoryForEditor("Other", false), "Weekly"))
    }
}
