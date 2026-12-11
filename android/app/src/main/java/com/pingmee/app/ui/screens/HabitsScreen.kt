package com.pingmee.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pingmee.app.R
import com.pingmee.app.ui.data.*
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private val allDays = DayOfWeek.values().toSet()
private data class HabitEdit(val id: String?, val title: String, val days: Set<DayOfWeek>)
private data class HabitAction(val id: String, val archive: Boolean)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HabitsScreen(store: NativeUtilityStore?, back: () -> Unit) = key(store?.scope) {
    val repo = remember(store) { store?.let(::HabitsRepository) }
    val scope = rememberCoroutineScope()
    val operations = remember { Mutex() }
    var snapshot by remember { mutableStateOf<HabitSnapshot?>(null) }
    var error by remember { mutableStateOf<UtilityError?>(null) }
    var busyRead by remember { mutableStateOf(false) }
    var busyRows by remember { mutableStateOf(setOf<String>()) }
    var edit by remember { mutableStateOf<HabitEdit?>(null) }
    var action by remember { mutableStateOf<HabitAction?>(null) }
    var today by remember { mutableStateOf(repo?.today()) }
    fun perform(id: String, applied: () -> Unit = {}, work: HabitsRepository.() -> HabitSnapshot) {
        val repository = repo ?: return
        busyRows = busyRows + id
        error = null
        scope.launch {
            try {
                operations.withLock {
                    snapshot = withContext(Dispatchers.IO) { repository.work() }
                    applied()
                }
            } catch (failure: UtilityException) {
                error = failure.kind
                if (failure.kind == UtilityError.ACCOUNT) snapshot = null
            } finally {
                busyRows = busyRows - id
            }
        }
    }
    fun load() {
        val repository = repo ?: return
        busyRead = true
        error = null
        scope.launch {
            try {
                operations.withLock {
                    snapshot = withContext(Dispatchers.IO) { repository.read() }
                }
            } catch (failure: UtilityException) {
                snapshot = null
                error = failure.kind
            } finally {
                busyRead = false
            }
        }
    }
    LaunchedEffect(repo) { load() }
    LaunchedEffect(repo) {
        while (repo != null) {
            today = repo.today()
            delay(15_000)
        }
    }
    val day = today
    val display = remember(snapshot?.rows, day) {
        if (day == null) emptyList() else snapshot?.rows.orEmpty()
            .sortedBy { it.archivedOn != null }.map { it to it.streak(day) }
    }
    val activeLocale = LocalConfiguration.current.locales[0]
    val weekDates = remember(day, activeLocale) {
        if (day == null) emptyList() else {
            val first = WeekFields.of(activeLocale).firstDayOfWeek.value
            val start = day.minusDays(((day.dayOfWeek.value - first + 7) % 7).toLong())
            List(7) { start.plusDays(it.toLong()) }
        }
    }
    Scaffold(topBar = { UtilityReviewHeader(R.string.pm_habits_title, R.drawable.pm_nav_habits, back) }) { insets ->
        LazyColumn(
            Modifier.padding(insets).fillMaxSize().imePadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (repo == null) item { Text(utilityErrorText(UtilityError.ACCOUNT)) }
            if (busyRead) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            error?.let { failure ->
                item {
                    Text(utilityErrorText(failure), color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = ::load, enabled = !busyRead && busyRows.isEmpty()) {
                        Text(stringResource(R.string.pm_retry))
                    }
                }
            }
            if (snapshot != null && day != null) {
                item {
                    Button(onClick = { edit = HabitEdit(null, "", allDays) }, enabled = edit == null, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.pm_habits_add))
                    }
                    if (display.isEmpty()) Text(stringResource(R.string.pm_habits_empty))
                }
                items(display, key = { it.first.id }) { (habit, streak) ->
                    val busy = habit.id in busyRows
                    UtilityReviewCard {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(habit.title, style = MaterialTheme.typography.titleMedium)
                            Text(pluralStringResource(R.plurals.pm_habits_current, streak.current, streak.current))
                            Text(pluralStringResource(R.plurals.pm_habits_best, streak.best, streak.best))
                            if (habit.archivedOn == null) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    weekDates.forEach { date ->
                                        val done = date in habit.completed
                                        val colors = MaterialTheme.colorScheme
                                        Surface(Modifier.weight(1f), shape = MaterialTheme.shapes.small,
                                            color = if (done) colors.primaryContainer else colors.surfaceVariant,
                                            contentColor = if (done) colors.onPrimaryContainer else colors.onSurfaceVariant) {
                                            Column(Modifier.padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                                Text(date.dayOfWeek.getDisplayName(TextStyle.NARROW_STANDALONE, activeLocale),
                                                    style = MaterialTheme.typography.labelMedium)
                                                Text(if (done) "✓" else "·", style = MaterialTheme.typography.labelSmall)
                                            }
                                        }
                                    }
                                }
                                val due = habit.scheduled(day)
                                if (due) Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(checked = day in habit.completed, enabled = !busy, onCheckedChange = { checked ->
                                        perform(habit.id) { checkIn(habit.id, day, checked) }
                                    })
                                    Text(stringResource(R.string.pm_habits_checkin))
                                } else Text(stringResource(R.string.pm_habits_not_due))
                                TextButton(enabled = !busy, onClick = { edit = HabitEdit(habit.id, habit.title, habit.days) }) {
                                    Text(stringResource(R.string.pm_habits_edit))
                                }
                                TextButton(enabled = !busy, onClick = { action = HabitAction(habit.id, true) }) {
                                    Text(stringResource(R.string.pm_habits_archive))
                                }
                            } else Text(stringResource(R.string.pm_habits_archived))
                            TextButton(enabled = !busy, onClick = { action = HabitAction(habit.id, false) }) {
                                Text(stringResource(R.string.pm_delete))
                            }
                            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        }
    }
    edit?.let { draft ->
        val key = draft.id ?: ""
        HabitEditor(draft, key in busyRows, error, { edit = it }, { edit = null }) {
            perform(key, { edit = null }) { this.edit(draft.id, draft.title, draft.days) }
        }
    }
    action?.let { selected ->
        val busy = selected.id in busyRows
        AlertDialog(
            onDismissRequest = { if (!busy) action = null },
            title = { Text(stringResource(if (selected.archive) R.string.pm_habits_archive else R.string.pm_delete)) },
            text = {
                Column {
                    Text(stringResource(if (selected.archive) R.string.pm_habits_archive_message else R.string.pm_habits_delete_message))
                    error?.let { Text(utilityErrorText(it), color = MaterialTheme.colorScheme.error) }
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    perform(selected.id, { action = null }) {
                        if (selected.archive) archive(selected.id) else delete(selected.id)
                    }
                }) { Text(stringResource(if (selected.archive) R.string.pm_habits_archive else R.string.pm_delete)) }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = { action = null }) { Text(stringResource(R.string.pm_cancel)) }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HabitEditor(draft: HabitEdit, busy: Boolean, error: UtilityError?,
    change: (HabitEdit) -> Unit, close: () -> Unit, save: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val firstDay = remember(locale) { WeekFields.of(locale).firstDayOfWeek }
    val orderedDays = remember(firstDay) { (0L..6L).map(firstDay::plus) }
    AlertDialog(
        onDismissRequest = { if (!busy) close() },
        title = { Text(stringResource(if (draft.id == null) R.string.pm_habits_add else R.string.pm_habits_edit)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(draft.title, { if (it.length <= 80) change(draft.copy(title = it)) },
                    label = { Text(stringResource(R.string.pm_habits_name)) }, singleLine = true, enabled = !busy)
                Text(stringResource(R.string.pm_habits_days))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (day in orderedDays) {
                        FilterChip(selected = day in draft.days, enabled = !busy,
                            onClick = { change(draft.copy(days = if (day in draft.days) draft.days - day else draft.days + day)) },
                            label = { Text(day.getDisplayName(TextStyle.SHORT, locale)) })
                    }
                }
                error?.let { Text(utilityErrorText(it), color = MaterialTheme.colorScheme.error) }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(onClick = save, enabled = !busy && draft.title.isNotBlank() && draft.days.isNotEmpty()) {
                Text(stringResource(if (draft.id == null) R.string.pm_habits_add else R.string.pm_update))
            }
        },
        dismissButton = { TextButton(onClick = close, enabled = !busy) { Text(stringResource(R.string.pm_cancel)) } }
    )
}
