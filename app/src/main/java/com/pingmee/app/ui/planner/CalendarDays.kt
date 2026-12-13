package com.pingmee.app.ui.planner

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters.previousOrSame

internal fun calendarDays(day: LocalDate, first: DayOfWeek, month: Boolean): List<LocalDate> {
    val anchor = if (month) day.withDayOfMonth(1) else day
    val start = anchor.with(previousOrSame(first))
    val length = if (month) anchor.toEpochDay() - start.toEpochDay() + day.lengthOfMonth() else 7L
    return List(((length + 6) / 7).toInt() * 7) { start.plusDays(it.toLong()) }
}
