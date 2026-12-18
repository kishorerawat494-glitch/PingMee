package com.pingmee.app.ui.utilities
import com.pingmee.app.R
import androidx.compose.ui.res.stringResource
import com.pingmee.app.ui.theme.EmptyState

import android.content.Context
import com.pingmee.app.ui.theme.ActionGradient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pingmee.app.ui.theme.Glyph
import com.pingmee.app.ui.theme.PingMeeGradientPillButton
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
    val last7Days = remember(today) { (6L downTo 0L).map { today.minusDays(it) } }
    var selectedDay by remember(today) { mutableStateOf(today) }
    val selectedDayKey = selectedDay.toString()

    var habits by remember(owner) { mutableStateOf(HabitStore.load(context, owner)) }
    var newTitle by remember(owner) { mutableStateOf("") }
    var selectedCategory by remember(owner) { mutableStateOf("Health") }
    var showAddForm by remember { mutableStateOf(false) }

    fun persist(next: List<HabitItem>) {
        habits = next
        HabitStore.save(context, owner, next)
    }

    val colors = MaterialTheme.colorScheme
    val deleteLabel = stringResource(R.string.pm_delete)
    val pillBrush = ActionGradient
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.ui_habits),
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
            )
            Surface(
                onClick = { showAddForm = !showAddForm },
                shape = RoundedCornerShape(999.dp),
                color = Color.Transparent,
                shadowElevation = 2.dp,
            ) {
                Row(
                    Modifier
                        .background(pillBrush, RoundedCornerShape(999.dp))
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Glyph("Add", modifier = Modifier.size(16.dp), color = Color.White)
                    Text(stringResource(R.string.ui_add_habit), style = MaterialTheme.typography.labelLarge, color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            last7Days.forEach { day ->
                val isSelected = day == selectedDay
                Surface(
                    onClick = { selectedDay = day },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    color = if (isSelected) colors.primary else colors.surfaceContainer,
                    contentColor = if (isSelected) colors.onPrimary else colors.onSurfaceVariant,
                    border = if (isSelected) null else BorderStroke(1.dp, colors.outlineVariant),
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

        if (showAddForm) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = colors.surface,
                border = BorderStroke(1.dp, colors.outlineVariant),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.ui_add_habit), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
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
                        label = { Text(stringResource(R.string.ui_habit_name)) },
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
                                label = { Text(utilityLabel(cat)) },
                            )
                        }
                    }
                    PingMeeGradientPillButton(
                        text = stringResource(R.string.ui_add_habit),
                        enabled = newTitle.isNotBlank(),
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
                                showAddForm = false
                            }
                        },
                        leadingContent = {
                            Glyph("Add", modifier = Modifier.size(18.dp), color = Color.White)
                        },
                    )
                }
            }
        }

        if (habits.isEmpty()) {
            EmptyState("Habit", stringResource(R.string.ui_no_habits))
        } else {
            habits.forEach { habit ->
                val checkedSelectedDay = selectedDayKey in habit.completedDays
                val streak = calculateStreak(habit.completedDays, today)
                val glyphName = when (habit.category) {
                    "Fitness" -> "Fitness"
                    "Family" -> "Family"
                    "Study", "Mindfulness" -> "Notes"
                    else -> "Habit"
                }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.outlineVariant),
                    shadowElevation = 2.dp,
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            modifier = Modifier.size(56.dp),
                            shape = CircleShape,
                            color = colors.surfaceContainer,
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Glyph(glyphName, modifier = Modifier.size(26.dp), color = colors.secondary)
                            }
                        }
                        Box(
                            Modifier
                                .width(1.dp)
                                .height(84.dp)
                                .background(colors.outlineVariant),
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(habit.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    Text(
                                        "${utilityLabel(habit.category)} · ${stringResource(R.string.ui_streak)} · $streak",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.onSurfaceVariant,
                                    )
                                }
                                IconButton(
                                    onClick = { persist(habits.filterNot { it.id == habit.id }) },
                                    modifier = Modifier.size(48.dp).semantics { contentDescription = deleteLabel },
                                ) {
                                    Canvas(Modifier.size(14.dp)) {
                                        val sw = size.width * 0.12f
                                        drawLine(colors.error, Offset(size.width * 0.22f, size.height * 0.22f), Offset(size.width * 0.78f, size.height * 0.78f), sw, StrokeCap.Round)
                                        drawLine(colors.error, Offset(size.width * 0.78f, size.height * 0.22f), Offset(size.width * 0.22f, size.height * 0.78f), sw, StrokeCap.Round)
                                    }
                                }
                            }
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                last7Days.forEach { day ->
                                    val dayKey = day.toString()
                                    val done = dayKey in habit.completedDays
                                    Box(
                                        Modifier
                                            .weight(1f)
                                            .height(40.dp)
                                            .semantics { contentDescription = dayKey }
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(if (done) colors.secondary else Color.Transparent)
                                            .border(1.dp, if (done) colors.secondary else colors.outlineVariant, RoundedCornerShape(6.dp))
                                            .toggleable(value = done, role = Role.Checkbox) {
                                                val updatedDays = if (done) habit.completedDays - dayKey else habit.completedDays + dayKey
                                                persist(habits.map { if (it.id == habit.id) it.copy(completedDays = updatedDays) else it })
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (done) Glyph("Check", modifier = Modifier.size(14.dp), color = colors.onSecondary)
                                    }
                                }
                            }
                            PingMeeGradientPillButton(
                                text = if (checkedSelectedDay) stringResource(R.string.pm_completed) else stringResource(R.string.fam_done),
                                onClick = {
                                    val updatedDays = if (checkedSelectedDay) {
                                        habit.completedDays - selectedDayKey
                                    } else {
                                        habit.completedDays + selectedDayKey
                                    }
                                    persist(habits.map { if (it.id == habit.id) it.copy(completedDays = updatedDays) else it })
                                },
                                leadingContent = {
                                    Glyph("Check", modifier = Modifier.size(16.dp), color = Color.White)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
