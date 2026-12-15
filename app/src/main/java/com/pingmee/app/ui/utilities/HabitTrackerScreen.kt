package com.pingmee.app.ui.utilities

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pingmee.app.ui.theme.Glyph
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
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

    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            "Habits",
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
        )
        Text(
            "Today",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            last7Days.forEach { day ->
                val isToday = day == today
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    color = if (isToday) colors.primary else colors.surface,
                    contentColor = if (isToday) colors.onPrimary else colors.onSurfaceVariant,
                    border = if (isToday) null else BorderStroke(1.dp, colors.outlineVariant),
                ) {
                    Column(
                        Modifier.padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()).take(3),
                            style = MaterialTheme.typography.labelSmall,
                        )
                        Text(
                            day.dayOfMonth.toString(),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = colors.primary,
            contentColor = colors.onPrimary,
        ) {
            Row(
                Modifier.fillMaxWidth().padding(18.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "TODAY",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.sp,
                        color = colors.onPrimary.copy(alpha = 0.78f),
                    )
                    Text(
                        "$doneToday of ${habits.size} complete",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = colors.onPrimary,
                    )
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(999.dp)),
                        color = colors.onPrimary,
                        trackColor = colors.onPrimary.copy(alpha = 0.24f),
                    )
                }
                Surface(
                    modifier = Modifier.size(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = colors.primaryContainer,
                    contentColor = colors.primary,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Glyph("Check", modifier = Modifier.size(22.dp), color = colors.primary)
                    }
                }
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.outlineVariant),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Add a daily habit", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = newTitle,
                    onValueChange = { newTitle = it.take(80) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = colors.surfaceContainerLow,
                        unfocusedContainerColor = colors.surfaceContainerLow,
                        focusedBorderColor = colors.primary,
                        unfocusedBorderColor = colors.outlineVariant,
                    ),
                    label = { Text("Habit name (e.g., Morning walk, Read 20m)") },
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Health", "Fitness", "Study", "Mindfulness", "Family").forEach { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            shape = RoundedCornerShape(999.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = colors.primary,
                                selectedLabelColor = colors.onPrimary,
                                containerColor = colors.surfaceContainerLow,
                                labelColor = colors.onSurfaceVariant,
                            ),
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
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primary,
                        contentColor = colors.onPrimary,
                    ),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                ) {
                    Glyph("Add", modifier = Modifier.size(18.dp), color = colors.onPrimary)
                    Text(" Add habit", fontWeight = FontWeight.SemiBold)
                }
            }
        }

        if (habits.isEmpty()) {
            Text(
                "No habits added yet. Create your first daily habit above.",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
        } else {
            habits.forEach { habit ->
                val checkedToday = todayKey in habit.completedDays
                val streak = calculateStreak(habit.completedDays, today)
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = if (checkedToday) colors.primaryContainer else colors.surface,
                    border = if (checkedToday) null else BorderStroke(1.dp, colors.outlineVariant),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable(role = Role.Checkbox) {
                                    val updatedDays = if (!checkedToday) {
                                        habit.completedDays + todayKey
                                    } else {
                                        habit.completedDays - todayKey
                                    }
                                    persist(habits.map { if (it.id == habit.id) it.copy(completedDays = updatedDays) else it })
                                },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (checkedToday) colors.primary else Color.Transparent)
                                    .border(1.5.dp, colors.primary, RoundedCornerShape(6.dp)),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (checkedToday) Glyph("Check", modifier = Modifier.size(14.dp), color = colors.onPrimary)
                            }
                            Column(Modifier.weight(1f)) {
                                Text(habit.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${habit.category} · $streak day streak",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                            IconButton(
                                onClick = { persist(habits.filterNot { it.id == habit.id }) },
                                modifier = Modifier.size(40.dp).semantics { contentDescription = "Delete habit" },
                            ) {
                                Canvas(Modifier.size(16.dp)) {
                                    val sw = size.width * 0.12f
                                    drawLine(colors.error, Offset(size.width * 0.22f, size.height * 0.22f), Offset(size.width * 0.78f, size.height * 0.78f), sw, StrokeCap.Round)
                                    drawLine(colors.error, Offset(size.width * 0.78f, size.height * 0.22f), Offset(size.width * 0.22f, size.height * 0.78f), sw, StrokeCap.Round)
                                }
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
                                            .size(20.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (done) colors.primary
                                                else colors.outlineVariant.copy(alpha = 0.45f),
                                            ),
                                    )
                                    Text(
                                        day.dayOfWeek.name.take(1),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.onSurfaceVariant,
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
