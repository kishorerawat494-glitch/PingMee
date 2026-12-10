package com.pingmee.app.ui.data

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.time.DateTimeException
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

internal data class Habit(
    val id: String,
    val title: String,
    val start: LocalDate,
    val days: Set<DayOfWeek>,
    val completed: Set<LocalDate>,
    val archivedOn: LocalDate?
) {
    fun scheduled(date: LocalDate) =
        date >= start && (archivedOn == null || date <= archivedOn) && date.dayOfWeek in days

    private fun preceding(day: LocalDate): LocalDate? =
        (1L..7L).asSequence().map { day.minusDays(it) }.firstOrNull { it.dayOfWeek in days }

    fun streak(today: LocalDate): HabitStreak {
        val end = minOf(today, archivedOn ?: today)
        if (end < start) return HabitStreak(0, 0)
        var last: LocalDate? = null
        var run = 0
        var best = 0
        for (date in completed.asSequence().filter { it <= end && scheduled(it) }.sorted()) {
            run = if (last != null && preceding(date) == last) run + 1 else 1
            best = maxOf(best, run)
            last = date
        }
        // A due check-in on the current day is not a missed check-in yet.
        val required = if (end != today && scheduled(end)) end else preceding(end)
        return HabitStreak(if (last != null && (last == end || last == required)) run else 0, best)
    }
}

internal data class HabitStreak(val current: Int, val best: Int)
internal data class HabitSnapshot(val raw: String, val rows: List<Habit>)

internal object HabitCodec {
    fun decode(raw: String): HabitSnapshot {
        val array = JSONArray(raw)
        val ids = mutableSetOf<String>()
        val rows = (0 until array.length()).map { i ->
            val item = array.getJSONObject(i)
            val id = item.get("id").let {
                require(it is String || it is Number)
                it.toString()
            }
            require(id.isNotBlank() && ids.add(id))
            val title = item.get("title").let { require(it is String && it.isNotBlank()); it }
            val start = date(item.getString("start"))
            val days = item.getJSONArray("days").let { days ->
                (0 until days.length()).map { index ->
                    val jsDay = days.get(index)
                    require(jsDay is Number && jsDay.toDouble() in 0.0..6.0 && jsDay.toDouble() == jsDay.toInt().toDouble())
                    DayOfWeek.of(if (jsDay.toInt() == 0) 7 else jsDay.toInt())
                }.toSet()
            }
            require(days.isNotEmpty())
            val completed = item.getJSONArray("completed").let { entries ->
                (0 until entries.length()).map { date(entries.getString(it)) }.toSet()
            }
            val archived = if (item.isNull("archivedOn")) null else item.getString("archivedOn")
                .takeIf(String::isNotBlank)?.let(::date)
            require(archived == null || archived >= start)
            Habit(id, title, start, days, completed, archived)
        }
        return HabitSnapshot(raw, rows)
    }

    private fun date(value: String) = LocalDate.parse(value).also { require(it.year in 1..9999) }

    fun schedule(days: Set<DayOfWeek>): JSONArray =
        JSONArray(days.map { it.value % 7 }.sorted())
}

internal class HabitsRepository(private val store: NativeUtilityStore) {
    fun today(): LocalDate = LocalDate.now(ZoneId.systemDefault())

    fun read(): HabitSnapshot = validate { HabitCodec.decode(store.read(KIND)) }

    fun edit(id: String?, title: String, days: Set<DayOfWeek>): HabitSnapshot = update(id) { row, habit, date ->
        val name = title.trim()
        require(name.isNotEmpty() && name.length <= 80 && days.isNotEmpty())
        require(habit?.archivedOn == null)
        if (habit == null) row.put("id", UUID.randomUUID().toString())
            .put("start", date.toString()).put("completed", JSONArray())
        row.put("title", name).put("days", HabitCodec.schedule(days))
    }

    fun checkIn(id: String, date: LocalDate, checked: Boolean): HabitSnapshot = update(id) { row, habit, now ->
        require(habit != null && date <= now && habit.scheduled(date))
        val completed = if (checked) habit.completed + date else habit.completed - date
        row.put("completed", JSONArray(completed.sorted().map(LocalDate::toString)))
    }

    fun archive(id: String): HabitSnapshot = update(id) { row, habit, date ->
        require(habit != null && habit.archivedOn == null && date >= habit.start)
        row.put("archivedOn", date.toString())
    }

    fun delete(id: String): HabitSnapshot = update(id, remove = true) { _, _, _ -> }

    private fun update(
        id: String?,
        remove: Boolean = false,
        change: (JSONObject, Habit?, LocalDate) -> Unit
    ): HabitSnapshot = validate {
        val current = read()
        val array = JSONArray(current.raw)
        val index = if (id == null) -1 else current.rows.indexOfFirst { it.id == id }
        if (id != null && index < 0) throw UtilityException(UtilityError.CONFLICT)
        if (remove) {
            array.remove(index)
        } else if (index < 0) {
            array.put(JSONObject().also { change(it, null, today()) })
        } else {
            change(array.getJSONObject(index), current.rows[index], today())
        }
        val next = HabitCodec.decode(array.toString())
        store.write(KIND, current.raw, next.raw)
        next
    }

    private inline fun <T> validate(block: () -> T): T = try {
        block()
    } catch (e: JSONException) {
        throw UtilityException(UtilityError.INVALID)
    } catch (e: DateTimeException) {
        throw UtilityException(UtilityError.INVALID)
    } catch (e: IllegalArgumentException) {
        throw UtilityException(UtilityError.INVALID)
    }

    private companion object { const val KIND = "habits" }
}
