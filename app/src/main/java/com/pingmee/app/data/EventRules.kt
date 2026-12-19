package com.pingmee.app.data

import java.time.Instant
import java.time.ZoneId

internal object EventRules {
    val filters = listOf("All", "Birthday", "Anniversary", "Event")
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
            .map { Row(it, occurrence(it, now)) }
            .sortedWith(compareBy<Row> { it.occurrence }.thenBy { it.reminder.id })
            .toList()
    }

    private fun occurrence(reminder: Reminder, now: Long): Long {
        if (reminder.repeatRule == "Once") return reminder.anchorAt
        val zone = runCatching { ZoneId.of(reminder.zone) }.getOrDefault(ZoneId.systemDefault())
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val earliest = today.atStartOfDay(zone).toInstant().toEpochMilli()
        // A completed occurrence may already have advanced dueAt. Advance alerts can precede the event.
        val cutoff = maxOf(earliest, reminder.dueAt) - 1
        return WallClockCalculator.next(reminder.anchorAt, reminder.repeatRule, zone.id, cutoff)
    }
}
