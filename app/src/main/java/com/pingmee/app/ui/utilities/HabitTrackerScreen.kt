package com.pingmee.app.ui.utilities
import com.pingmee.app.R
import androidx.compose.ui.res.stringResource
import com.pingmee.app.ui.theme.EmptyState

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pingmee.app.data.Reminder
import java.text.NumberFormat
import java.time.ZonedDateTime
import java.time.Duration
import kotlinx.coroutines.delay
import com.pingmee.app.ui.theme.ActionGradient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle
import java.time.format.FormatStyle
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

data class HabitItem(
    val id: String,
    val title: String,
    val category: String,
    val completedDays: Set<String>, // ISO yyyy-MM-dd
    val linkedReminderId: String? = null,
)

private object HabitStore {
    private const val PREF_NAME = "pingmee_p2_utilities"

    fun key(owner: String) = "habits_${owner.ifBlank { "guest" }}"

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
                            linkedReminderId = o.optString("linkedReminderId", "").takeIf { it.isNotBlank() && it != "null" },
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun save(context: Context, owner: String, items: List<HabitItem>) {
        val arr = JSONArray()
        items.take(60).forEach { h ->
            val daysArr = JSONArray()
            h.completedDays.sorted().takeLast(90).forEach { daysArr.put(it) }
            arr.put(
                JSONObject()
                    .put("id", h.id)
                    .put("title", h.title)
                    .put("category", h.category)
                    .put("completedDays", daysArr)
                    .put("linkedReminderId", h.linkedReminderId),
            )
        }
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(key(owner), arr.toString())
            .apply()
    }
    @Synchronized
    fun update(context: Context, owner: String, transform: (List<HabitItem>) -> List<HabitItem>): List<HabitItem> {
        val current = load(context, owner)
        val updated = transform(current).take(60)
        if (updated != current) save(context, owner, updated)
        return updated
    }
}

internal fun completeLinkedHabits(items: List<HabitItem>, reminderId: String, today: LocalDate): List<HabitItem> {
    if (reminderId.isBlank()) return items
    val day = today.toString()
    return items.map { habit ->
        if (habit.linkedReminderId == reminderId && day !in habit.completedDays) {
            habit.copy(completedDays = habit.completedDays + day)
        } else habit
    }
}

internal fun markLinkedHabitsCompleted(
    context: Context,
    owner: String,
    reminderId: String,
    today: LocalDate = LocalDate.now(),
) {
    HabitStore.update(context, owner) { completeLinkedHabits(it, reminderId, today) }
}

internal fun linkHabitToReminder(context: Context, owner: String, habitId: String, reminderId: String) {
    if (reminderId.isBlank()) return
    HabitStore.update(context, owner) { habits ->
        habits.map { if (it.id == habitId) it.copy(linkedReminderId = reminderId) else it }
    }
}

internal fun calculateStreak(completedDays: Set<String>, today: LocalDate): Int {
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
    reminders: List<Reminder> = emptyList(),
    onCreateDailyReminder: (habitId: String, title: String) -> Unit = { _, _ -> },
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val locale = LocalConfiguration.current.locales[0]
    val numbers = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    val dateLabel = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)
            .withLocale(locale)
            .withDecimalStyle(DecimalStyle.of(locale))
    }
    var today by remember { mutableStateOf(LocalDate.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            val now = ZonedDateTime.now()
            today = now.toLocalDate()
            val midnight = today.plusDays(1).atStartOfDay(now.zone)
            delay(Duration.between(now, midnight).toMillis().coerceIn(1L, 60_000L))
        }
    }
    val last7Days = remember(today) { (6L downTo 0L).map { today.minusDays(it) } }
    var selectedDay by remember(today) { mutableStateOf(today) }
    val selectedDayKey = selectedDay.toString()

    var habits by remember(owner) { mutableStateOf(HabitStore.load(context, owner)) }
    DisposableEffect(context, owner, lifecycle) {
        val prefs = context.getSharedPreferences("pingmee_p2_utilities", Context.MODE_PRIVATE)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == HabitStore.key(owner)) habits = HabitStore.load(context, owner)
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                today = LocalDate.now()
                habits = HabitStore.load(context, owner)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }
    val eligibleReminders = remember(owner, reminders) {
        reminders.filter {
            it.owner == owner.ifBlank { "guest" } && !it.done &&
                it.repeatRule in setOf("Daily", "Weekly", "Monthly", "Yearly")
        }.sortedBy { it.dueAt }
    }
    var newTitle by remember(owner) { mutableStateOf("") }
    var selectedCategory by remember(owner) { mutableStateOf("Health") }
    var editingHabitId by remember(owner) { mutableStateOf<String?>(null) }
    var chosenReminderId by remember(owner) { mutableStateOf<String?>(null) }
    var showAddForm by remember(owner) { mutableStateOf(false) }
    var showReminderPicker by remember(owner) { mutableStateOf(false) }

    fun persist(transform: (List<HabitItem>) -> List<HabitItem>) {
        habits = HabitStore.update(context, owner, transform)
    }

    fun saveHabit(): HabitItem? {
        val title = newTitle.trim()
        if (title.isEmpty()) return null
        val id = editingHabitId ?: UUID.randomUUID().toString()
        val existing = habits.firstOrNull { it.id == id }
        if (existing == null && (editingHabitId != null || habits.size >= 60)) return null
        val result = HabitItem(id, title, selectedCategory, existing?.completedDays.orEmpty(), chosenReminderId)
        persist { current ->
            if (existing == null) {
                if (current.size < 60) listOf(result) + current else current
            } else {
                current.map { if (it.id == id) result.copy(completedDays = it.completedDays) else it }
            }
        }
        showAddForm = false
        return habits.firstOrNull { it.id == id }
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
                onClick = {
                    showAddForm = !showAddForm || editingHabitId != null
                    editingHabitId = null
                    newTitle = ""
                    chosenReminderId = null
                    selectedCategory = "Health"
                },
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier.heightIn(min = 48.dp),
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
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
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
                            day.dayOfWeek.getDisplayName(TextStyle.SHORT, locale),
                            style = MaterialTheme.typography.labelSmall,
                        )
                        Text(
                            numbers.format(day.dayOfMonth),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }

        if (showAddForm) {
            AlertDialog(
                onDismissRequest = { showAddForm = false },
                title = { Text(stringResource(if (editingHabitId == null) R.string.ui_add_habit else R.string.pm_edit)) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                    val linked = eligibleReminders.firstOrNull { it.id == chosenReminderId }
                    TextButton(onClick = { showReminderPicker = true }) {
                        Text(linked?.title ?: stringResource(R.string.util_link))
                    }
                    TextButton(
                        enabled = newTitle.isNotBlank() && (editingHabitId != null || habits.size < 60),
                        onClick = { saveHabit()?.let { onCreateDailyReminder(it.id, it.title) } },
                    ) { Text(stringResource(R.string.habit_create_daily_reminder)) }
                    }
                },
                confirmButton = {
                    TextButton(
                        enabled = newTitle.isNotBlank() && (editingHabitId != null || habits.size < 60),
                        onClick = { saveHabit() },
                    ) { Text(stringResource(R.string.pm_save)) }
                },
                dismissButton = {
                    TextButton(onClick = { showAddForm = false }) {
                        Text(stringResource(R.string.pm_cancel))
                    }
                },
            )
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
                                        "${utilityLabel(habit.category)} · ${stringResource(R.string.ui_streak)} · ${numbers.format(streak)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.onSurfaceVariant,
                                    )
                                }
                                TextButton(onClick = {
                                    editingHabitId = habit.id
                                    newTitle = habit.title
                                    selectedCategory = habit.category
                                    chosenReminderId = habit.linkedReminderId
                                    showAddForm = true
                                }) {
                                    Text(stringResource(R.string.pm_edit))
                                }
                                IconButton(
                                    onClick = { persist { current -> current.filterNot { it.id == habit.id } } },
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
                                            .heightIn(min = 48.dp)
                                            .semantics { contentDescription = day.format(dateLabel) }
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(if (done) colors.secondary else Color.Transparent)
                                            .border(1.dp, if (done) colors.secondary else colors.outlineVariant, RoundedCornerShape(6.dp))
                                            .toggleable(value = done, role = Role.Checkbox) {
                                                persist { current ->
                                                    current.map {
                                                        if (it.id != habit.id) it else it.copy(
                                                            completedDays = if (done) it.completedDays - dayKey else it.completedDays + dayKey,
                                                        )
                                                    }
                                                }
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
                                    persist { current ->
                                        current.map {
                                            if (it.id != habit.id) it else it.copy(
                                                completedDays = if (checkedSelectedDay) it.completedDays - selectedDayKey else it.completedDays + selectedDayKey,
                                            )
                                        }
                                    }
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

    if (showReminderPicker) {
        AlertDialog(
            onDismissRequest = { showReminderPicker = false },
            title = { Text(stringResource(R.string.util_link)) },
            text = {
                Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                    TextButton(onClick = {
                        chosenReminderId = null
                        showReminderPicker = false
                    }) { Text(stringResource(R.string.util_unlink)) }
                    eligibleReminders.forEach { reminder ->
                        TextButton(onClick = {
                            chosenReminderId = reminder.id
                            showReminderPicker = false
                        }) { Text(reminder.title) }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showReminderPicker = false }) {
                    Text(stringResource(R.string.pm_cancel))
                }
            },
        )
    }
}
