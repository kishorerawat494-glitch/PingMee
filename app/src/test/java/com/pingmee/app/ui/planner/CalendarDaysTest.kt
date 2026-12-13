package com.pingmee.app.ui.planner

import com.pingmee.app.data.WallClockCalculator
import java.time.DayOfWeek.*
import java.time.LocalDate
import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class CalendarDaysTest {
    @Test fun weekCrossesYearBoundary() {
        val days = calendarDays(LocalDate.parse("2027-01-01"), MONDAY, false)
        assertEquals(7, days.size)
        assertEquals("2026-12-28", days.first().toString())
        assertEquals("2027-01-03", days.last().toString())
    }

    @Test fun gridsContainEveryDateExactlyOnce() {
        for (year in 2024..2030) for (month in 1..12) for (first in listOf(SUNDAY, MONDAY, SATURDAY)) {
            val date = LocalDate.of(year, month, 15)
            val grid = calendarDays(date, first, true)
            assertEquals(first, grid.first().dayOfWeek)
            assertTrue(grid.size in listOf(28, 35, 42))
            assertEquals((1..date.lengthOfMonth()).toList(), grid.filter { it.month == date.month }.map { it.dayOfMonth })
        }
    }

    @Test fun anniversariesRespectLocalMidnightAndLeapYears() {
        val anchor = Instant.parse("2024-02-29T08:00:00Z").toEpochMilli()
        fun days(at: String) = WallClockCalculator.daysUntilEvent(anchor, "Yearly", "Asia/Kolkata",
            Instant.parse(at).toEpochMilli())
        assertEquals(1L, days("2025-02-27T18:29:59Z"))
        assertEquals(0L, days("2025-02-27T18:30:00Z"))
        assertEquals(1L, days("2028-02-28T12:00:00Z"))
    }
}
