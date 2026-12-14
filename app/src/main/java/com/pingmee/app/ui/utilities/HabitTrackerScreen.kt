package com.pingmee.app.ui.utilities

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

data class HabitItem(
    val id: String,
    val title: String,
    val category: String,
    val completedDays: Set<String>, // ISO yyyy-MM-dd
)

private object HabitStore {
    private const val PREF_NAME = "pingmee_p2_utilities"

    private fun key(owner: String) = "habits_${owner.ifBlank { "guest" }}"

    fun load(context: Context, owner: String): List<HabitItem> {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(key(owner), null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val daysJson = o.optJSONArray("completedDays") ?: JSONArray()
                    val days = buildSet {
                        for (j in 0 until daysJson.length()) add(daysJson.getString(j))
                    }
                    add(
                        HabitItem(
                            id = o.optString("id", UUID.randomUUID().toString()),
                            title = o.optString("title"),
                            category = o.optString("category", "Health"),
                            completedDays = days,
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun save(context: Context, owner: String, items: List<HabitItem>) {
        val arr = JSONArray()
        items.take(60).forEach { h ->
            val daysArr = JSONArray()
            h.completedDays.sorted().takeLast(90).forEach { daysArr.put(it) }
            arr.put(
                JSONObject()
                    .put("id", h.id)
                    .put("title", h.title)
                    .put("category", h.category)
                    .put("completedDays", daysArr),
            )
        }
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(key(owner), arr.toString())
            .apply()
    }
}

private fun calculateStreak(completedDays: Set<String>, today: LocalDate): Int {
    var cursor = if (today.toString() in completedDays) today else today.minusDays(1)
    var streak = 0
    while (cursor.toString() in completedDays) {
        streak++
        cursor = cursor.minusDays(1)
    }
    return streak
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HabitTrackerScreen(
    owner: String,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val today = remember { LocalDate.now() }
    val todayKey = today.toString()
    val last7Days = remember(today) { (6L downTo 0L).map { today.minusDays(it) } }

    var habits by remember(owner) { mutableStateOf(HabitStore.load(context, owner)) }
    var newTitle by remember(owner) { mutableStateOf("") }
    var selectedCategory by remember(owner) { mutableStateOf("Health") }

    fun persist(next: List<HabitItem>) {
        habits = next
        HabitStore.save(context, owner, next)
    }

    val doneToday = habits.count { todayKey in it.completedDays }
    val progress = if (habits.isEmpty()) 0f else doneToday.toFloat() / habits.size.toFloat()

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Today's Habits: $doneToday / ${habits.size}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Add a Daily Habit", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                OutlinedTextField(
                    value = newTitle,
                    onValueChange = { newTitle = it.take(80) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    label = { Text("Habit name (e.g., Morning walk, Read 20m)") },
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Health", "Fitness", "Study", "Mindfulness", "Family").forEach { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat) },
                        )
                    }
                }
                Button(
                    onClick = {
                        val clean = newTitle.trim()
                        if (clean.isNotEmpty()) {
                            val item = HabitItem(
                                id = UUID.randomUUID().toString(),
                                title = clean,
                                category = selectedCategory,
                                completedDays = emptySet(),
                            )
                            persist(listOf(item) + habits)
                            newTitle = ""
                        }
                    },
                    enabled = newTitle.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Add Habit") }
            }
        }

        if (habits.isEmpty()) {
            Text(
                "No habits added yet. Create your first daily habit above.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            habits.forEach { habit ->
                val checkedToday = todayKey in habit.completedDays
                val streak = calculateStreak(habit.completedDays, today)
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Checkbox(
                                checked = checkedToday,
                                onCheckedChange = { checked ->
                                    val updatedDays = if (checked) {
                                        habit.completedDays + todayKey
                                    } else {
                                        habit.completedDays - todayKey
                                    }
                                    persist(habits.map { if (it.id == habit.id) it.copy(completedDays = updatedDays) else it })
                                },
                            )
                            Column(Modifier.weight(1f)) {
                                Text(habit.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${habit.category} · $streak day streak",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            TextButton(onClick = { persist(habits.filterNot { it.id == habit.id }) }) {
                                Text("Delete", color = MaterialTheme.colorScheme.error)
                            }
                        }
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            last7Days.forEach { day ->
                                val done = day.toString() in habit.completedDays
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Box(
                                        Modifier
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (done) MaterialTheme.colorScheme.primary
                                                else MaterialTheme.colorScheme.surfaceVariant,
                                            ),
                                    )
                                    Text(
                                        day.dayOfWeek.name.take(1),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
