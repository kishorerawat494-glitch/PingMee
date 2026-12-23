package com.pingmee.app.data

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit

object WallClockCalculator {
    fun daysUntilEvent(anchor: Long, repeat: String, zone: String, now: Long): Long? {
        val timeZone = safeZone(zone)
        val today = localTime(now, timeZone).toLocalDate()
        val date = eventDateOnOrAfter(anchor, repeat, timeZone, today) ?: return null
        return ChronoUnit.DAYS.between(today, date)
    }

    internal fun eventDateOnOrAfter(anchor: Long, repeat: String, zone: ZoneId, earliest: LocalDate): LocalDate? {
        val anchorDate = localTime(anchor, zone).toLocalDate()
        if (anchorDate >= earliest) return anchorDate
        if (repeat == "Once") return null
        // Advance from the event date, independently of the due date of any advance alert.
        val cutoff = earliest.atStartOfDay(zone).toInstant().toEpochMilli() - 1
        val nextAt = nextOrNull(anchor, repeat, zone.id, cutoff) ?: return null
        return localTime(nextAt, zone).toLocalDate()
    }

    fun sameWallTime(epoch: Long, zone: String, value: LocalDateTime): Boolean =
        localTime(epoch, safeZone(zone)).truncatedTo(ChronoUnit.MINUTES) == value

    fun eventAlert(anchor: Long, days: Int, zone: String, after: Long, annual: Boolean): Long {
        val safeDays = days.coerceIn(0, MAX_ADVANCE_DAYS)
        val timeZone = safeZone(zone)
        val base = localTime(anchor, timeZone)
        if (!annual) return epochMillis(base.minusDays(safeDays.toLong()), timeZone)

        val start = (localTime(after, timeZone).year - base.year - 1).coerceAtLeast(0)
        for (years in start..start + 4) {
            val candidate = base.plusYears(years.toLong()).minusDays(safeDays.toLong())
            val at = epochMillis(candidate, timeZone)
            if (at > after) return at
        }
        error("Could not calculate annual event")
    }

    fun nextOrNull(anchor: Long, repeat: String, zone: String, cutoff: Long): Long? {
        if (repeat == "Once") return null
        val unit = when (repeat) {
            "Daily" -> ChronoUnit.DAYS
            "Weekly" -> ChronoUnit.WEEKS
            "Monthly" -> ChronoUnit.MONTHS
            "Yearly" -> ChronoUnit.YEARS
            else -> return null
        }

        val timeZone = safeZone(zone)
        val base = localTime(anchor, timeZone)
        val after = localTime(cutoff, timeZone)
        val start = when (unit) {
            ChronoUnit.MONTHS -> unit.between(YearMonth.from(base), YearMonth.from(after))
            ChronoUnit.YEARS -> (after.year - base.year).toLong()
            else -> unit.between(base.toLocalDate(), after.toLocalDate())
        }

        // Feb 29 uses Feb 28 in short years. Always advance from the anchor to recover leap days.
        for (period in (start - 1).coerceAtLeast(0)..(start.coerceAtLeast(0) + 4)) {
            val at = epochMillis(base.plus(period, unit), timeZone)
            if (at > cutoff) return at
        }
        return null
    }

    fun next(anchor: Long, repeat: String, zone: String, cutoff: Long): Long =
        nextOrNull(anchor, repeat, zone, cutoff) ?: -1L

    const val MAX_ADVANCE_DAYS = 365

    private fun safeZone(zone: String): ZoneId =
        runCatching { ZoneId.of(zone) }.getOrElse { ZoneId.systemDefault() }

    private fun localTime(epoch: Long, zone: ZoneId): LocalDateTime =
        Instant.ofEpochMilli(epoch).atZone(zone).toLocalDateTime()

    // Recurrences advance through DST gaps, using the first offset for overlaps.
    private fun epochMillis(time: LocalDateTime, zone: ZoneId): Long =
        time.atZone(zone).toInstant().toEpochMilli()
}
