package com.pingmee.app.ui.planner

import com.pingmee.app.data.WallClockCalculator
import com.pingmee.app.ui.navigation.reminder24HourForMode
import com.pingmee.app.ui.navigation.reminderClockFormatter
import java.time.DayOfWeek.*
import java.time.LocalDate
import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class CalendarDaysTest {

    @Test fun explicitClockModesDoNotReadDeviceAndSystemFollowsDevice() {
        assertTrue(reminder24HourForMode("24h") { error("Device clock must not override 24h") })
        assertFalse(reminder24HourForMode("12h") { error("Device clock must not override 12h") })
        assertTrue(reminder24HourForMode("system") { true })
        assertFalse(reminder24HourForMode("system") { false })
    }

    @Test fun clockFormatsMidnightAndNoonInBothModes() {
        val locale = java.util.Locale.US
        val requests = mutableListOf<Pair<java.util.Locale, String>>()
        val twentyFour = reminderClockFormatter(locale, true) { observedLocale, skeleton ->
            requests += observedLocale to skeleton
            "HH:mm"
        }
        val twelve = reminderClockFormatter(locale, false) { observedLocale, skeleton ->
            requests += observedLocale to skeleton
            "h:mm a"
        }
        assertEquals(listOf(locale to "Hm", locale to "hm"), requests)
        assertEquals("00:00", java.time.LocalTime.MIDNIGHT.format(twentyFour))
        assertEquals("12:00", java.time.LocalTime.NOON.format(twentyFour))
        assertEquals("12:00 AM", java.time.LocalTime.MIDNIGHT.format(twelve))
        assertEquals("12:00 PM", java.time.LocalTime.NOON.format(twelve))
    }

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

    @Test fun calendarDaysBetweenUsesCalendarDaysNotRawHours() {
        val zone = java.time.ZoneId.of("UTC")
        // 23:00 today -> 01:00 tomorrow is only 2 hours away, yet it is calendar day +1 ("Tomorrow").
        val now = Instant.parse("2026-12-23T23:00:00Z").toEpochMilli()
        val due = Instant.parse("2026-12-24T01:00:00Z").toEpochMilli()
        assertEquals(1L, com.pingmee.app.ui.navigation.calendarDaysBetween(now, due, zone))
    }

    @Test fun formatDayReminderDescriptionReplacesCountWithLocalizedDigits() {
        assertEquals(
            "Wednesday: ٣ reminders",
            formatDayReminderDescription("Wednesday: 3 reminders", "٣"),
        )
    }
}
