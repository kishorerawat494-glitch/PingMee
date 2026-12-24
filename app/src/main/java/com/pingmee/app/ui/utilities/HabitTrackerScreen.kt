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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class HabitItem(
    val id: String,
    val title: String,
    val category: String,
    val completedDays: Set<String>, // ISO yyyy-MM-dd
    val linkedReminderId: String? = null,
)

internal const val MAX_HABITS = 60
internal const val MAX_HABIT_DAYS = 400

internal fun pruneHabitDays(days: Set<String>, max: Int = MAX_HABIT_DAYS): Set<String> =
    if (max <= 0) emptySet() else if (days.size <= max) days else days.sorted().takeLast(max).toSet()

/** Keep only one owner snapshot in memory. A changed raw preference always invalidates it. */
internal class HabitSnapshotCache {
    private data class Snapshot(val owner: String, val raw: String?, val items: List<HabitItem>)
    @Volatile private var snapshot: Snapshot? = null

    fun current(owner: String, raw: String?): List<HabitItem>? =
        snapshot?.takeIf { it.owner == owner && it.raw == raw }?.items

    fun remember(owner: String, raw: String?, items: List<HabitItem>) {
        snapshot = Snapshot(owner, raw, items)
    }
}

private object HabitStore {
    private const val PREF_NAME = "pingmee_p2_utilities"
    private val cache = HabitSnapshotCache()
    private val ioScope = CoroutineScope(SupervisorJob() + UtilitiesIo.dispatcher)

    fun key(owner: String) = "habits_${owner.ifBlank { "guest" }}"

    fun cachedIfCurrent(context: Context, owner: String): List<HabitItem>? {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(key(owner), null)
        return cache.current(key(owner), raw)
    }

    @Synchronized
    fun load(context: Context, owner: String): List<HabitItem> {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(key(owner), null)
        cache.current(key(owner), raw)?.let { return it }
        val items = if (raw == null) emptyList() else runCatching {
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
        cache.remember(key(owner), raw, items)
        return items
    }

    private fun save(context: Context, owner: String, items: List<HabitItem>) {
        val arr = JSONArray()
        items.take(MAX_HABITS).forEach { h ->
            val daysArr = JSONArray()
            pruneHabitDays(h.completedDays).sorted().forEach { daysArr.put(it) }
            arr.put(
                JSONObject()
                    .put("id", h.id)
                    .put("title", h.title)
                    .put("category", h.category)
                    .put("completedDays", daysArr)
                    .put("linkedReminderId", h.linkedReminderId),
            )
        }
        val encoded = arr.toString()
        // Publish before apply() can synchronously notify a listener on the main thread.
        // A failed/externally changed write cannot match a different raw preference.
        cache.remember(key(owner), encoded, items)
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(key(owner), encoded)
            .apply()
    }

    @Synchronized
    fun update(context: Context, owner: String, transform: (List<HabitItem>) -> List<HabitItem>): List<HabitItem> {
        val current = load(context, owner)
        val updated = transform(current).take(MAX_HABITS)
            .map { it.copy(completedDays = pruneHabitDays(it.completedDays)) }
        if (updated != current) save(context, owner, updated)
        return updated
    }

    fun updateAsync(
        context: Context,
        owner: String,
        transform: (List<HabitItem>) -> List<HabitItem>,
        onFinished: (Boolean) -> Unit,
    ) {
        // Persistence continues if navigation disposes the screen; refresh callbacks are UI-scoped.
        ioScope.launch {
            val succeeded = runCatching { update(context, owner, transform) }.isSuccess
            onFinished(succeeded)
        }
    }
}

internal fun completeLinkedHabits(items: List<HabitItem>, reminderId: String, completedDate: LocalDate): List<HabitItem> {
    if (reminderId.isBlank()) return items
    val day = completedDate.toString()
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
    completedDate: LocalDate = LocalDate.now(),
) {
    HabitStore.update(context, owner) { completeLinkedHabits(it, reminderId, completedDate) }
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

internal fun selectedHabitDayAfterDateChange(
    selectedDayIso: String,
    previousToday: LocalDate,
    newToday: LocalDate,
): String {
    val selected = runCatching { LocalDate.parse(selectedDayIso) }.getOrDefault(previousToday)
    return (if (selected == previousToday) newToday else selected.coerceIn(newToday.minusDays(6), newToday)).toString()
}

internal fun completedHabitsOn(items: List<HabitItem>, date: LocalDate): Int =
    items.count { date.toString() in it.completedDays }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HabitTrackerScreen(
    owner: String,
    modifier: Modifier = Modifier,
    reminders: List<Reminder> = emptyList(),
    onCreateDailyReminder: (habitId: String, title: String) -> Unit = { _, _ -> },
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    val appContext = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val locale = LocalConfiguration.current.locales[0]
    val numbers = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    val dateLabel = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)
            .withLocale(locale)
            .withDecimalStyle(DecimalStyle.of(locale))
    }
    var observedTodayIso by rememberSaveable(owner) { mutableStateOf(LocalDate.now().toString()) }
    val today = LocalDate.parse(observedTodayIso)
    var selectedDayIso by rememberSaveable(owner) { mutableStateOf(observedTodayIso) }

    fun updateToday(nextToday: LocalDate) {
        val previousToday = LocalDate.parse(observedTodayIso)
        if (nextToday != previousToday) {
            selectedDayIso = selectedHabitDayAfterDateChange(selectedDayIso, previousToday, nextToday)
            observedTodayIso = nextToday.toString()
        }
    }

    LaunchedEffect(owner) {
        while (true) {
            val now = ZonedDateTime.now()
            updateToday(now.toLocalDate())
            val midnight = now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
            delay(Duration.between(now, midnight).toMillis().coerceIn(1L, 60_000L))
        }
    }
    val last7Days = remember(today) { (6L downTo 0L).map { today.minusDays(it) } }
    val selectedDay = remember(selectedDayIso, today) {
        runCatching { LocalDate.parse(selectedDayIso) }.getOrDefault(today)
    }
    val selectedDayKey = selectedDay.toString()

    var habits by remember(owner) { mutableStateOf<List<HabitItem>>(emptyList()) }
    var storeLoaded by remember(owner) { mutableStateOf(false) }
    var saveFailed by remember(owner) { mutableStateOf(false) }
    var pendingWrites by remember(owner) { mutableStateOf(0) }
    var refreshGeneration by remember(owner) { mutableStateOf(0L) }

    fun refresh() {
        if (pendingWrites != 0) return
        refreshGeneration++
        val generation = refreshGeneration
        HabitStore.cachedIfCurrent(appContext, owner)?.let {
            habits = it
            storeLoaded = true
            return
        }
        scope.launch {
            val loaded = withContext(UtilitiesIo.dispatcher) { HabitStore.load(appContext, owner) }
            if (generation == refreshGeneration && pendingWrites == 0) {
                habits = loaded
                storeLoaded = true
            }
        }
    }

    LaunchedEffect(owner) { refresh() }
    DisposableEffect(appContext, owner, lifecycle) {
        val prefs = appContext.getSharedPreferences("pingmee_p2_utilities", Context.MODE_PRIVATE)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            // Locally written snapshots are already cached; only unknown external content is parsed.
            if (key == HabitStore.key(owner)) refresh()
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                updateToday(LocalDate.now())
                refresh()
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
    var newTitle by rememberSaveable(owner) { mutableStateOf("") }
    var selectedCategory by rememberSaveable(owner) { mutableStateOf("Health") }
    var editingHabitId by rememberSaveable(owner) { mutableStateOf<String?>(null) }
    var chosenReminderId by rememberSaveable(owner) { mutableStateOf<String?>(null) }
    var showAddForm by rememberSaveable(owner) { mutableStateOf(false) }
    var showReminderPicker by rememberSaveable(owner) { mutableStateOf(false) }
    var confirmDeleteHabitId by rememberSaveable(owner) { mutableStateOf<String?>(null) }

    fun persist(transform: (List<HabitItem>) -> List<HabitItem>) {
        if (!storeLoaded) return
        refreshGeneration++
        pendingWrites++
        habits = transform(habits).take(MAX_HABITS)
        saveFailed = false
        HabitStore.updateAsync(appContext, owner, transform) { succeeded ->
            scope.launch {
                if (!succeeded) saveFailed = true
                pendingWrites--
                // Never overwrite newer optimistic edits with an older write's callback.
                // The last completion reconciles the cached snapshot, including any external change.
                if (pendingWrites == 0) refresh()
            }
        }
    }

    fun saveHabit(): HabitItem? {
        val title = newTitle.trim()
        if (title.isEmpty() || !storeLoaded) return null
        val id = editingHabitId ?: UUID.randomUUID().toString()
        val existing = habits.firstOrNull { it.id == id }
        if (existing == null && (editingHabitId != null || habits.size >= MAX_HABITS)) return null
        val result = HabitItem(id, title, selectedCategory, existing?.completedDays.orEmpty(), chosenReminderId)
        persist { current ->
            if (existing == null) {
                if (current.size < MAX_HABITS) listOf(result) + current else current
            } else {
                current.map { if (it.id == id) result.copy(completedDays = it.completedDays) else it }
            }
        }
        showAddForm = false
        return result
    }

    val colors = MaterialTheme.colorScheme
    val deleteLabel = stringResource(R.string.pm_delete)
    val pillBrush = ActionGradient
    val atHabitCap = habits.size >= MAX_HABITS
    val addEnabled = storeLoaded && !atHabitCap
    val doneToday = remember(habits, today) { completedHabitsOn(habits, today) }
    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("habit_list"),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "habit_header") {
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.ui_habits),
                    Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Bold,
                )
                Surface(
                    enabled = addEnabled,
                    onClick = {
                        showAddForm = !showAddForm || editingHabitId != null
                        editingHabitId = null
                        newTitle = ""
                        chosenReminderId = null
                        selectedCategory = "Health"
                    },
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.heightIn(min = 48.dp),
                    color = if (addEnabled) Color.Transparent else colors.onSurface.copy(alpha = 0.12f),
                    shadowElevation = 0.dp,
                ) {
                    val fg = if (addEnabled) Color.White else colors.onSurface.copy(alpha = 0.38f)
                    Row(
                        Modifier
                            .then(if (addEnabled) Modifier.background(pillBrush, RoundedCornerShape(999.dp)) else Modifier)
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Glyph("Add", modifier = Modifier.size(16.dp), color = fg)
                        Text(stringResource(R.string.ui_add_habit), style = MaterialTheme.typography.labelLarge, color = fg, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        if (saveFailed) item(key = "habit_save_error") {
            Text(
                stringResource(R.string.habit_save_failed),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        if (storeLoaded) item(key = "habit_today_progress") {
            Surface(
                modifier = Modifier.fillMaxWidth().testTag("habit_progress").semantics(mergeDescendants = true) { },
                shape = RoundedCornerShape(16.dp),
                color = colors.surfaceContainerLow,
                border = BorderStroke(1.dp, colors.outlineVariant),
            ) {
                Column(
                    Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(stringResource(R.string.habit_today_progress), style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${numbers.format(doneToday)} / ${numbers.format(habits.size)}",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface,
                    )
                    LinearProgressIndicator(
                        progress = { if (habits.isEmpty()) 0f else doneToday.toFloat() / habits.size },
                        modifier = Modifier.fillMaxWidth(),
                        color = colors.primary,
                        trackColor = colors.surfaceContainerHighest,
                    )
                }
            }
        }
        if (atHabitCap) item(key = "habit_cap") {
            Text(
                "${stringResource(R.string.ui_habits)}: ${numbers.format(habits.size)}/${numbers.format(MAX_HABITS)}",
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
        item(key = "habit_dates") {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                last7Days.forEach { day ->
                    val isSelected = day == selectedDay
                    Surface(
                        onClick = { selectedDayIso = day.toString() },
                        modifier = Modifier.widthIn(min = 48.dp).heightIn(min = 48.dp)
                            .semantics {
                                contentDescription = day.format(dateLabel)
                                selected = isSelected
                            },
                        shape = RoundedCornerShape(14.dp),
                        color = if (isSelected) colors.primary else colors.surfaceContainer,
                        contentColor = if (isSelected) colors.onPrimary else colors.onSurfaceVariant,
                        border = if (isSelected) null else BorderStroke(1.dp, colors.outlineVariant),
                    ) {
                        Column(
                            Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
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
        }
        if (!storeLoaded) {
            item(key = "habit_loading") { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        } else if (habits.isEmpty()) {
            item(key = "habit_empty") { EmptyState("Habit", stringResource(R.string.ui_no_habits)) }
        } else {
            items(habits, key = { "habit:${it.id}" }) { habit ->
                val checkedSelectedDay = selectedDayKey in habit.completedDays
                val streak = calculateStreak(habit.completedDays, today)
                val glyphName = when (habit.category) {
                    "Fitness" -> "Fitness"
                    "Family" -> "Family"
                    "Study", "Mindfulness" -> "Notes"
                    else -> "Habit"
                }
                Surface(
                    modifier = Modifier.fillMaxWidth().testTag("habit_card_${habit.id}"),
                    shape = RoundedCornerShape(16.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.outlineVariant),
                ) {
                    Column(
                        Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Surface(
                                modifier = Modifier.size(40.dp),
                                shape = CircleShape,
                                color = colors.surfaceContainer,
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Glyph(glyphName, modifier = Modifier.size(22.dp), color = colors.secondary)
                                }
                            }
                            Column(Modifier.weight(1f)) {
                                Text(habit.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(
                                    utilityLabel(habit.category),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                            val editLabel = stringResource(R.string.pm_edit)
                            IconButton(
                                onClick = {
                                    editingHabitId = habit.id
                                    newTitle = habit.title
                                    selectedCategory = habit.category
                                    chosenReminderId = habit.linkedReminderId
                                    showAddForm = true
                                },
                                modifier = Modifier.size(48.dp).semantics { contentDescription = editLabel },
                            ) {
                                Glyph("Edit", Modifier.size(20.dp), colors.onSurfaceVariant)
                            }
                            IconButton(
                                onClick = { confirmDeleteHabitId = habit.id },
                                modifier = Modifier.size(48.dp).semantics { contentDescription = deleteLabel },
                            ) {
                                Glyph("Delete", Modifier.size(20.dp), colors.error)
                            }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = colors.tertiaryContainer,
                                contentColor = colors.onTertiaryContainer,
                            ) {
                                Text(
                                    "${stringResource(R.string.ui_streak)} ${numbers.format(streak)}",
                                    Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                            if (habit.linkedReminderId != null) {
                                Surface(
                                    modifier = Modifier.testTag("habit_linked_${habit.id}"),
                                    shape = RoundedCornerShape(12.dp),
                                    color = colors.secondaryContainer,
                                    contentColor = colors.onSecondaryContainer,
                                ) {
                                    Text(
                                        stringResource(R.string.habit_linked_reminder),
                                        Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                }
                            }
                        }
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            last7Days.forEach { day ->
                                val dayKey = day.toString()
                                val done = dayKey in habit.completedDays
                                Box(
                                    Modifier
                                        .widthIn(min = 48.dp)
                                        .heightIn(min = 48.dp)
                                        .semantics { contentDescription = day.format(dateLabel) }
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (done) colors.secondary else Color.Transparent)
                                        .border(1.dp, if (done) colors.secondary else colors.outlineVariant, RoundedCornerShape(8.dp))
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
                                    if (done) {
                                        Glyph("Check", modifier = Modifier.size(16.dp), color = colors.onSecondary)
                                    } else {
                                        Text(
                                            numbers.format(day.dayOfMonth),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                        PingMeeGradientPillButton(
                            text = if (checkedSelectedDay) stringResource(R.string.pm_completed) else stringResource(R.string.fam_done),
                            modifier = Modifier.testTag("habit_done_${habit.id}"),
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
                            modifier = Modifier.heightIn(min = 48.dp),
                            label = { Text(utilityLabel(cat)) },
                        )
                    }
                }
                val linked = eligibleReminders.firstOrNull { it.id == chosenReminderId }
                TextButton(onClick = { showReminderPicker = true }) {
                    Text(linked?.title ?: stringResource(R.string.util_link))
                }
                TextButton(
                    enabled = storeLoaded && newTitle.isNotBlank() && (editingHabitId != null || !atHabitCap),
                    onClick = { saveHabit()?.let { onCreateDailyReminder(it.id, it.title) } },
                ) { Text(stringResource(R.string.habit_create_daily_reminder)) }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = storeLoaded && newTitle.isNotBlank() && (editingHabitId != null || !atHabitCap),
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

    val pendingDeleteHabit = confirmDeleteHabitId?.let { id -> habits.firstOrNull { it.id == id } }
    if (pendingDeleteHabit != null) {
        AlertDialog(
            onDismissRequest = { confirmDeleteHabitId = null },
            title = { Text(deleteLabel) },
            text = { Text(pendingDeleteHabit.title) },
            confirmButton = {
                TextButton(
                    onClick = {
                        persist { current -> current.filterNot { it.id == pendingDeleteHabit.id } }
                        confirmDeleteHabitId = null
                    },
                ) { Text(deleteLabel, color = colors.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteHabitId = null }) {
                    Text(stringResource(R.string.pm_cancel))
                }
            },
        )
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
