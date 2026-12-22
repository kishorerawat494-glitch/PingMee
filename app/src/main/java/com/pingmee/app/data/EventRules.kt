package com.pingmee.app.data

import java.time.Instant
import java.time.ZoneId

internal object EventRules {
    val filters = listOf("All", "Birthday", "Anniversary", "Event")
    val editorCategories = listOf("Birthday", "Anniversary", "Event", "Other")
    private val eventRepeats = listOf("Yearly", "Once")
    private val taskRepeats = listOf("Once", "Daily", "Weekly", "Monthly", "Yearly")

    fun isEvent(category: String) = category != "All" && category in filters
    fun defaultRepeat(category: String) = when (category) {
        "Anniversary", "Birthday" -> "Yearly"
        else -> "Once"
    }

    fun options(category: String, original: Reminder?): List<String> {
        if (!isEvent(category)) return taskRepeats
        val legacy = original?.takeIf { it.category == category }?.repeatRule
        return if (legacy != null && legacy !in eventRepeats) eventRepeats + legacy else eventRepeats
    }

    fun validNewRepeat(category: String, repeat: String) = repeat in options(category, null)

    // Cloud "Other" events use category Event. Ordinary tasks with category Other stay tasks.
    fun categoryForEditor(selected: String, fromEvents: Boolean) =
        if (fromEvents && selected == "Other") "Event" else selected

    data class Row(val reminder: Reminder, val occurrence: Long)

    fun rows(reminders: List<Reminder>, filter: String, search: String, now: Long): List<Row> {
        val query = search.trim()
        val tab = filter.takeIf { it in filters } ?: "All"
        return reminders.asSequence()
            .filter { !it.done && it.isOccasion() && (tab == "All" || it.category == tab) }
            .filter { it.title.contains(query, true) || it.notes.contains(query, true) }
            .mapNotNull { reminder -> occurrence(reminder, now)?.let { Row(reminder, it) } }
            .sortedWith(compareBy<Row> { it.occurrence }.thenBy { it.reminder.id })
            .toList()
    }

    private fun occurrence(reminder: Reminder, now: Long): Long? {
        val zone = runCatching { ZoneId.of(reminder.zone) }.getOrDefault(ZoneId.systemDefault())
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val earliest = today.atStartOfDay(zone).toInstant().toEpochMilli()
        if (reminder.repeatRule == "Once") return reminder.anchorAt.takeIf { it >= earliest }
        // Avoid guessing a recurrence for unsupported legacy rows.
        if (reminder.repeatRule !in taskRepeats) return reminder.dueAt
        // Dismissing an advance alert can move dueAt to next year while the event
        // itself is still ahead. A snoozed alert must not move today's event either.
        val alertDay = Instant.ofEpochMilli(reminder.dueAt).atZone(zone).toLocalDate()
        val cutoff = if (reminder.advanceDays > 0 || alertDay <= today ||
            reminder.cloudAlarm?.snoozedUntil == reminder.dueAt) earliest - 1 else reminder.dueAt - 1
        return WallClockCalculator.next(reminder.anchorAt, reminder.repeatRule, zone.id, cutoff)
    }
}
