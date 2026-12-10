package com.pingmee.app.ui.data

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class HabitsRepositoryTest {
    private fun date(day: Int) = LocalDate.of(2026, 12, day)
    private val mondays = Habit("legacy-id", "Read", date(1), setOf(DayOfWeek.MONDAY),
        setOf(date(7), date(14)), null)

    @Test fun weeklyCheckInsCarryAcrossUnscheduledDaysAndPendingDueDate() {
        assertEquals(HabitStreak(2, 2), mondays.streak(date(15)))
        assertEquals(HabitStreak(2, 2), mondays.streak(date(21)))
        assertEquals(HabitStreak(0, 2), mondays.streak(date(22)))
        assertFalse(mondays.scheduled(date(20)))
    }

    @Test fun archiveStopsScheduleAndRetainsHistory() {
        val archived = mondays.copy(archivedOn = date(15))
        assertFalse(archived.scheduled(date(21)))
        assertEquals(HabitStreak(2, 2), archived.streak(date(29)))
    }

    @Test fun dailyCheckInsUseLocalCalendarRatherThanElapsed24Hours() {
        val zone = ZoneId.of("America/New_York")
        val last = Instant.parse("2026-03-09T03:30:00Z").atZone(zone).toLocalDate()
        assertEquals(LocalDate.of(2026, 3, 8), last)
        val daily = mondays.copy(start = last.minusDays(1), days = DayOfWeek.values().toSet(),
            completed = setOf(last, last.minusDays(1)))
        assertEquals(HabitStreak(2, 2), daily.streak(last.plusDays(1)))
    }

    @Test fun legacyWireRetainsIdentifiersScheduleAndCheckIns() {
        val raw = """[{"id":42,"title":"Evening walk","start":"2026-12-01","days":[0,3],"completed":["2026-12-02"],"archivedOn":"2026-12-03","extra":true}]"""
        val decoded = HabitCodec.decode(raw)
        val row = decoded.rows.single()
        assertEquals(raw, decoded.raw)
        assertEquals("42", row.id)
        assertEquals(setOf(DayOfWeek.SUNDAY, DayOfWeek.WEDNESDAY), row.days)
        assertEquals(setOf(date(2)), row.completed)
        assertEquals(date(3), row.archivedOn)
        assertEquals("[0,3]", HabitCodec.schedule(row.days).toString())
    }

    @Test(expected = IllegalArgumentException::class)
    fun partialSnapshotIsRejected() {
        HabitCodec.decode("""[{"id":"x","title":"Walk","start":"2026-12-01","days":[],"completed":[]}]""")
    }
}
