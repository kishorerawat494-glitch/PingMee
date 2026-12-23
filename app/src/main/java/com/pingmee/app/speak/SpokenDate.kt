package com.pingmee.app.speak

import java.time.DateTimeException
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.MonthDay
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters
import java.util.Locale

private val ISO_DATE_REGEX = Regex("\\d{4}-\\d{2}-\\d{2}")
private val RELATIVE_DAYS_REGEX = Regex("\\+\\d{1,5}")
private val MONTH_DAY_REGEX = Regex("\\d{2}-\\d{2}")

internal object SpokenDate {
    // The model supplies the user's calendar reference. Only the app performs date arithmetic.
    fun resolve(value: String?, now: ZonedDateTime, time: LocalTime? = null): LocalDate? {
        val today = now.toLocalDate()
        fun passed(day: LocalDate) = day < today ||
            (day == today && time != null && time <= now.toLocalTime())

        return try {
            val normalized = value?.trim()?.lowercase(Locale.ROOT)
            when {
                value == null -> null
                value == "next_occurrence" -> if (time == null) null else today.plusDays(if (passed(today)) 1 else 0)
                normalized in setOf("aaj", "आज") -> today
                normalized in setOf("kal", "कल") -> today.plusDays(1)
                normalized in setOf("parso", "परसों") -> today.plusDays(2)
                normalized in setOf("tarso", "तरसों") -> today.plusDays(3)
                value.matches(ISO_DATE_REGEX) -> LocalDate.parse(value)
                value.matches(RELATIVE_DAYS_REGEX) -> today.plusDays(value.substring(1).toLong())
                value.matches(MONTH_DAY_REGEX) -> {
                    val monthDay = MonthDay.parse("--$value")
                    (today.year..today.year + 8).asSequence().filter(monthDay::isValidYear)
                        .map(monthDay::atYear).firstOrNull { it >= today }
                }
                ':' in value -> {
                    val weekday = runCatching {
                        DayOfWeek.valueOf(value.substringAfter(':').trim().uppercase(Locale.ROOT))
                    }.getOrNull() ?: return null
                    when (value.substringBefore(':').trim().lowercase(Locale.ROOT)) {
                        "weekday" -> today.with(TemporalAdjusters.nextOrSame(weekday))
                            .let { if (passed(it)) it.plusWeeks(1) else it }
                        "next_weekday" -> today.with(TemporalAdjusters.next(weekday))
                        "this_weekday" -> today.with(weekday)
                        else -> null
                    }
                }
                else -> null
            }
        } catch (_: DateTimeException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    fun futureInstant(value: String?, time: LocalTime, now: ZonedDateTime): Instant? {
        val local = LocalDateTime.of(resolve(value, now, time) ?: return null, time)
        val offset = now.zone.rules.getValidOffsets(local).singleOrNull() ?: return null
        return local.toInstant(offset).takeIf { it > now.toInstant() }
    }
}
