package com.pingmee.app.ui.utilities

import com.pingmee.app.data.Reminder
import com.pingmee.app.data.finishReminderOccurrence
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HabitTrackerTest {
    @Test fun selectingTodayFollowsMidnightButHistoricalDayRemainsSelected() {
        val day = LocalDate.of(2026, 12, 24)
        val next = day.plusDays(1)
        assertEquals(next.toString(), selectedHabitDayAfterDateChange(day.toString(), day, next))
        assertEquals(day.minusDays(2).toString(), selectedHabitDayAfterDateChange(day.minusDays(2).toString(), day, next))
        assertEquals(next.minusDays(6).toString(), selectedHabitDayAfterDateChange(day.minusDays(6).toString(), day, next))
        assertEquals(next.toString(), selectedHabitDayAfterDateChange("invalid", day, next))
    }

    @Test fun habitSnapshotCacheOnlyReusesExactOwnerAndRawContents() {
        val cache = HabitSnapshotCache()
        val items = listOf(HabitItem("id", "Walk", "Fitness", emptySet()))
        cache.remember("owner-a", "raw-a", items)
        assertTrue(cache.current("owner-a", "raw-a") === items)
        assertEquals(null, cache.current("owner-a", "external-update"))
        assertEquals(null, cache.current("owner-b", "raw-a"))
        assertEquals(null, cache.current("owner-a", null))
        cache.remember("owner-a", null, emptyList())
        assertEquals(emptyList<HabitItem>(), cache.current("owner-a", null))
        cache.remember("owner-b", "raw-a", items)
        assertEquals(null, cache.current("owner-a", "raw-a"))
    }

    @Test fun progressCountsOnlyTodayAndHandlesEmptyHabits() {
        val day = LocalDate.of(2026, 12, 24)
        val items = listOf(
            HabitItem("a", "Walk", "Fitness", setOf(day.toString())),
            HabitItem("b", "Read", "Study", setOf(day.minusDays(1).toString())),
            HabitItem("c", "Water", "Health", emptySet()),
        )
        assertEquals(1, completedHabitsOn(items, day))
        assertEquals(1, completedHabitsOn(items, day.minusDays(1)))
        assertEquals(0, completedHabitsOn(emptyList(), day))
    }


    @Test fun linkedTaskTicksOnlyMatchingHabitsAndIsIdempotent() {
        val first = HabitItem("a", "Walk", "Fitness", emptySet(), "reminder")
        val second = HabitItem("b", "Read", "Study", emptySet(), "other")
        val third = HabitItem("c", "Stretch", "Fitness", emptySet(), "reminder")
        val fourth = HabitItem("d", "Cook", "Health", emptySet())
        val date = LocalDate.of(2026, 12, 20)
        val ticked = completeLinkedHabits(listOf(first, second, third, fourth), "reminder", date)
        assertEquals(
            listOf(first.copy(completedDays = setOf(date.toString())), second,
                third.copy(completedDays = setOf(date.toString())), fourth),
            ticked,
        )
        assertEquals(ticked, completeLinkedHabits(ticked, "reminder", date))
        assertEquals(ticked, completeLinkedHabits(ticked, "", date.plusDays(1)))
    }

    @Test fun streakUsesCompletionDayAcrossMidnightAndBreaksAfterMissedDay() {
        val date = LocalDate.of(2026, 12, 20)
        val habit = HabitItem("a", "Walk", "Fitness", setOf(date.minusDays(1).toString()), "reminder")
        val beforeMidnight = completeLinkedHabits(listOf(habit), "reminder", date).single()
        val midnight = date.plusDays(1)
        assertEquals(2, calculateStreak(beforeMidnight.completedDays, midnight))
        val afterMidnight = completeLinkedHabits(listOf(beforeMidnight), "reminder", midnight).single()
        assertEquals(3, calculateStreak(afterMidnight.completedDays, midnight))
        assertEquals(0, calculateStreak(afterMidnight.completedDays, midnight.plusDays(2)))
    }

    @Test fun finishTicksLinkedHabitsForOneTimeAndDailyRecurringButNotSnooze() = runBlocking {
        val baseDue = Instant.parse("2026-12-20T09:00:00Z").toEpochMilli()
        fun sample(id: String, repeatRule: String) = Reminder(
            id = id,
            title = "Habit reminder",
            dueAt = baseDue,
            anchorAt = baseDue,
            zone = "UTC",
            category = "Fitness",
            priority = "Normal",
            repeatRule = repeatRule,
            notes = "",
            announcementText = "Habit reminder",
            languageTag = "en",
            owner = "owner-1",
        )

        val ticked = mutableListOf<Pair<String, String>>()
        val persisted = mutableListOf<Reminder>()
        val cleared = mutableListOf<String>()
        val scheduled = mutableListOf<String>()
        val notices = mutableListOf<String>()

        assertTrue(
            finishReminderOccurrence(
                reminder = sample("once-1", "Once"),
                now = baseDue,
                snooze = false,
                persist = { persisted += it },
                clear = { cleared += it.id },
                schedule = { scheduled += it.id },
                scheduleEventNotice = { notices += it.id },
                markLinkedHabits = { owner, id, _ -> ticked += owner to id },
            ),
        )
        assertTrue(persisted.last().done)
        assertEquals(listOf("owner-1" to "once-1"), ticked)
        assertEquals(listOf("once-1"), notices)

        assertTrue(
            finishReminderOccurrence(
                reminder = sample("daily-1", "Daily"),
                now = baseDue,
                snooze = false,
                persist = { persisted += it },
                clear = { cleared += it.id },
                schedule = { scheduled += it.id },
                scheduleEventNotice = { notices += it.id },
                markLinkedHabits = { owner, id, _ -> ticked += owner to id },
            ),
        )
        assertFalse(persisted.last().done)
        assertEquals(listOf("owner-1" to "once-1", "owner-1" to "daily-1"), ticked)
        assertEquals(listOf("daily-1"), scheduled)

        assertTrue(
            finishReminderOccurrence(
                reminder = sample("snooze-1", "Daily"),
                now = baseDue,
                snooze = true,
                persist = { persisted += it },
                clear = { cleared += it.id },
                schedule = { scheduled += it.id },
                scheduleEventNotice = { notices += it.id },
                markLinkedHabits = { owner, id, _ -> ticked += owner to id },
            ),
        )
        assertEquals(listOf("owner-1" to "once-1", "owner-1" to "daily-1"), ticked)

        assertTrue(
            finishReminderOccurrence(
                reminder = sample("err-1", "Once"),
                now = baseDue,
                snooze = false,
                persist = { persisted += it },
                clear = { cleared += it.id },
                schedule = { scheduled += it.id },
                scheduleEventNotice = { notices += it.id },
                markLinkedHabits = { _, _, _ -> throw IllegalStateException("storage failure") },
            ),
        )
        assertEquals(listOf("once-1", "daily-1", "snooze-1", "err-1"), cleared)

        var cancelled = false
        try {
            finishReminderOccurrence(
                reminder = sample("cancel-1", "Once"),
                now = baseDue,
                snooze = false,
                persist = { },
                clear = { },
                schedule = { },
                scheduleEventNotice = { },
                markLinkedHabits = { _, _, _ -> throw CancellationException("cancelled") },
            )
        } catch (_: CancellationException) {
            cancelled = true
        }
        assertTrue(cancelled)
    }

    @Test fun habitDaysRetainMoreThan365DaysAndPreserveExplicitCompletedDate() {
        val today = LocalDate.of(2026, 12, 23)
        val days = (0L..420L).map { today.minusDays(it).toString() }.toSet()
        val retained = pruneHabitDays(days)
        assertEquals(MAX_HABIT_DAYS, retained.size)
        assertTrue(MAX_HABIT_DAYS >= 365)
        assertTrue(calculateStreak(retained, today) >= 365)
        assertTrue(today.toString() in retained)
        assertFalse(today.minusDays(420L).toString() in retained)

        val yesterday = today.minusDays(1)
        val habit = HabitItem("h1", "Read", "Study", emptySet(), "rem-1")
        val updated = completeLinkedHabits(listOf(habit), "rem-1", completedDate = yesterday).single()
        assertEquals(setOf(yesterday.toString()), updated.completedDays)
    }
}