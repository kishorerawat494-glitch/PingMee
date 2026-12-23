package com.pingmee.app.speak

import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpokenDateTest {
    private val now = ZonedDateTime.parse("2026-12-31T14:00:00+05:30[Asia/Kolkata]")

    @Test fun resolvesCalendarDaysAndUpcomingClockTimes() {
        assertEquals("2027-01-02", SpokenDate.resolve("+2", now).toString())
        assertEquals("2027-01-01", SpokenDate.resolve("next_occurrence", now, LocalTime.of(5, 0)).toString())
        assertEquals("2026-12-31", SpokenDate.resolve("next_occurrence", now, LocalTime.of(17, 0)).toString())
        assertNull(SpokenDate.futureInstant("+0", LocalTime.of(5, 0), now))
    }

    @Test fun preservesTheRequestedWeekdayAndYear() {
        assertEquals("2027-01-01", SpokenDate.resolve("weekday:FRIDAY", now).toString())
        assertEquals("2026-12-28", SpokenDate.resolve("this_weekday:MONDAY", now).toString())
        assertEquals("2027-01-07", SpokenDate.resolve("next_weekday:THURSDAY", now).toString())
        assertEquals("2028-02-29", SpokenDate.resolve("02-29", now).toString())
        assertNull(SpokenDate.futureInstant("12-31", LocalTime.of(5, 0), now))
        assertNull(SpokenDate.futureInstant("2026-12-30", LocalTime.of(17, 0), now))
        assertNull(SpokenDate.resolve("2027-02-29", now))
        assertNull(SpokenDate.resolve("05/06", now))
    }

    @Test fun usesTheTargetZoneAndRejectsDaylightSavingAmbiguity() {
        val lateInIndia = now.plusHours(5)
        val auckland = lateInIndia.withZoneSameInstant(ZoneId.of("Pacific/Auckland"))
        assertEquals("2027-01-01", SpokenDate.resolve("+1", lateInIndia).toString())
        assertEquals("2027-01-02", SpokenDate.resolve("+1", auckland).toString())
        val newYork = ZonedDateTime.parse("2026-03-07T10:00:00-05:00[America/New_York]")
        assertNull(SpokenDate.futureInstant("2026-03-08", LocalTime.of(2, 30), newYork))
        assertNull(SpokenDate.futureInstant("2026-11-01", LocalTime.of(1, 30), newYork))
    }

    @Test fun resolvesHindiAndHinglishRelativeDates() {
        assertEquals("2026-12-31", SpokenDate.resolve("aaj", now).toString())
        assertEquals("2026-12-31", SpokenDate.resolve("आज", now).toString())
        assertEquals("2027-01-01", SpokenDate.resolve("Kal", now).toString())
        assertEquals("2027-01-01", SpokenDate.resolve("कल", now).toString())
        assertEquals("2027-01-02", SpokenDate.resolve("parso", now).toString())
        assertEquals("2027-01-02", SpokenDate.resolve("परसों", now).toString())
        assertEquals("2027-01-03", SpokenDate.resolve("tarso", now).toString())
        assertEquals("2027-01-03", SpokenDate.resolve("तरसों", now).toString())
    }

    @Test fun handlesMixedCaseWeekdaysAndInvalidTokensUnderTurkishLocale() {
        val original = Locale.getDefault()
        Locale.setDefault(Locale.forLanguageTag("tr-TR"))
        try {
            assertEquals("2027-01-01", SpokenDate.resolve("weekday:friday", now).toString())
            assertEquals("2026-12-28", SpokenDate.resolve("This_Weekday:monday", now).toString())
            assertEquals("2027-01-07", SpokenDate.resolve("NEXT_WEEKDAY:thursday", now).toString())
            assertNull(SpokenDate.resolve("weekday:FUNDAY", now))
            assertNull(SpokenDate.resolve("invalid_prefix:MONDAY", now))
        } finally {
            Locale.setDefault(original)
        }
    }
}
