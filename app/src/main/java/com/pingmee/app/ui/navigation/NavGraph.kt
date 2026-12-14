package com.pingmee.app.ui.navigation

import com.pingmee.app.ui.reminderLabel
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import com.pingmee.app.ui.theme.Glyph
import com.pingmee.app.ui.theme.Art
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pingmee.app.R
import com.pingmee.app.alarm.AlarmScheduleReceipt
import com.pingmee.app.data.Reminder
import com.pingmee.app.data.ReminderRepository
import com.pingmee.app.data.QuickNoteDao
import com.pingmee.app.ui.tasks.ReminderEditor
import com.pingmee.app.ui.home.HomeSummary
import com.pingmee.app.ui.planner.PlannerDay
import com.pingmee.app.ui.utilities.NotesScreen
import com.pingmee.app.ui.utilities.CalculatorScreen
import com.pingmee.app.ui.utilities.UtilitiesMenu
import com.pingmee.app.ui.home.HomeHeader
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.IconButton
import androidx.compose.material3.Checkbox
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import kotlinx.coroutines.delay
import com.pingmee.app.ui.utilities.NoteEditor
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun NavGraph(
    repository: ReminderRepository,
    notes: QuickNoteDao,
    owner: String,
    languageTag: String,
    openNotesFor: String?,
    onNotesOpened: () -> Unit,
    manualAdd: Boolean,
    onManualAddOpened: () -> Unit,
    onOpenSpeak: () -> Unit,
    onOpenSettings: () -> Unit,
    onEnableAlerts: () -> Unit,
    onEnableExactAlarms: () -> Unit,
    displayName: String?,
    onFamily: () -> Unit,
) {
    val reminderFlow = remember(repository, owner) { repository.reminders(owner) }
    val loadedReminders by reminderFlow.collectAsStateWithLifecycle(null)
    val reminders = loadedReminders.orEmpty()
    val notesFlow = remember(notes, owner) { notes.observeAll(owner) }
    val loadedNotes by notesFlow.collectAsStateWithLifecycle(null)
    val allNotes = loadedNotes.orEmpty()
    var screen by rememberSaveable { mutableStateOf("Home") }
    var tab by rememberSaveable { mutableStateOf("Today") }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var editingNote by rememberSaveable { mutableStateOf<String?>(null) }
    var linkedReminderId by rememberSaveable { mutableStateOf<String?>(null) }
    var deletingId by rememberSaveable { mutableStateOf<String?>(null) }
    var occasionCategory by rememberSaveable { mutableStateOf("All") }
    var utilitiesVisible by rememberSaveable { mutableStateOf(false) }
    var checklistOnly by rememberSaveable { mutableStateOf(false) }
    val snack = remember { SnackbarHostState() }
    val context = LocalContext.current
    val tabs = listOf(
        Triple("Home", R.string.nav_home, Icons.Filled.Home),
        Triple("Tasks", R.string.nav_tasks, Icons.Filled.List),
        Triple("Speak", R.string.nav_speak, null),
        Triple("Planner", R.string.nav_planner, Icons.Filled.DateRange),
        Triple("Occasions", R.string.nav_events, Icons.Filled.Star),
    )
    val scope = rememberCoroutineScope()
    LaunchedEffect(loadedReminders, editingId, linkedReminderId) {
        if (loadedReminders == null) return@LaunchedEffect
        val missingEditor = !editingId.isNullOrEmpty() && reminders.none { it.id == editingId }
        val missingLink = linkedReminderId != null && reminders.none { it.id == linkedReminderId }
        if (missingEditor) editingId = null
        if (missingLink) linkedReminderId = null
        if (missingEditor || missingLink) scope.launch { snack.showSnackbar(context.getString(R.string.reminder_no_longer_available)) }
    }
    LaunchedEffect(loadedNotes, editingNote) {
        if (loadedNotes != null && !editingNote.isNullOrEmpty() && allNotes.none { it.id == editingNote }) {
            editingNote = null
            scope.launch { snack.showSnackbar(context.getString(R.string.note_no_longer_available)) }
        }
    }
    LaunchedEffect(openNotesFor) {
        if (openNotesFor != null) {
            screen = "Notes"
            checklistOnly = false
            linkedReminderId = openNotesFor
            onNotesOpened()
        }
    }
    var newCategory by rememberSaveable { mutableStateOf("Personal") }
    LaunchedEffect(manualAdd) {
        if (manualAdd) {
            newCategory = "Personal"
            screen = "Tasks"
            editingId = ""
            onManualAddOpened()
        }
    }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(60_000L - now % 60_000L)
        }
    }
    var search by rememberSaveable { mutableStateOf("") }
    val today = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate()
    val listState = rememberLazyListState()
    LaunchedEffect(screen, tab, occasionCategory) { listState.scrollToItem(0) }
    var plannerDay by rememberSaveable { mutableStateOf(today.toString()) }
    val selectedDay = LocalDate.parse(plannerDay)
    val open = reminders.filterNot(Reminder::done)
    val allOccasions = reminders.filter { it.isOccasion() }
    val occasions = open.filter { it.category in listOf("Event", "Birthday", "Anniversary") }
    val inbox = open.filter { it.notified || it.missed }
    val tasks = reminders.filter { !it.isOccasion() && (it.title.contains(search.trim(), true) ||
        it.notes.contains(search.trim(), true)) }
    val visible = when (screen) {
        "Planner" -> open.filter { date(it) == selectedDay }
        "Tasks" -> tasks.filter {
            when (tab) {
                "Completed" -> it.done
                "Upcoming" -> !it.done && date(it) > today
                "Important" -> !it.done && it.priority in setOf("High", "Urgent", "Important")
                "All" -> !it.done
                else -> !it.done && date(it) <= today
            }
        }
        "Occasions" -> if (occasionCategory == "Completed") {
            allOccasions.filter(Reminder::done)
        } else {
            occasions.filter { occasionCategory == "All" || it.category == occasionCategory }
                .sortedBy { it.daysUntilEvent(now) ?: Long.MAX_VALUE }
        }
        "Inbox" -> inbox
        else -> open.filter { date(it) == today }
    }
    fun addTask(category: String = "Personal") {
        newCategory = category
        editingId = ""
    }
    fun showNotes(checklist: Boolean) {
        checklistOnly = checklist
        linkedReminderId = null
        utilitiesVisible = false
        screen = "Notes"
    }
    BackHandler(screen != "Home") {
        screen = "Home"
        linkedReminderId = null
    }
    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        floatingActionButton = {
            if (screen == "Notes") ExtendedFloatingActionButton(
                modifier = Modifier.testTag("notes_add_fab"),
                text = { Text(reminderLabel(if (checklistOnly) "Add checklist" else "Add note")) },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                onClick = { editingNote = "" },
            )
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                tabs.forEach { (name, label, icon) ->
                    NavigationBarItem(
                        modifier = Modifier.testTag("nav_tab_${name.lowercase()}"),
                        selected = screen == name,
                        onClick = {
                            if (name == "Speak") onOpenSpeak() else {
                                screen = name
                                linkedReminderId = null
                            }
                        },
                        icon = {
                            if (name == "Speak") SpeakIcon()
                            else Glyph(if (name == "Occasions") "Events" else name,
                                color = if (screen == name) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        },
                        colors = NavigationBarItemDefaults.colors(indicatorColor = Color.Transparent),
                        label = {
                            Column(horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(stringResource(label), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Box(Modifier.width(20.dp).height(3.dp).background(
                                    if (screen == name) MaterialTheme.colorScheme.primary else Color.Transparent,
                                    RoundedCornerShape(2.dp)))
                            }
                        },
                    )
                }
            }
        },
    ) { padding ->
        Box(
            Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (screen == "Home") {
                    item { HomeHeader(displayName, today, inbox.size, onOpenSettings) { screen = "Inbox" } }
                    item { NextReminder(open.firstOrNull { it.dueAt > now && !it.notified && !it.missed }) { editingId = it } }
                    item {
                        HomeSummary(open) { action ->
                            when (action) {
                                "Family" -> onFamily()
                                "Utilities" -> utilitiesVisible = true
                                "Notes" -> showNotes(false)
                                "Add task" -> addTask()
                                "Events", "Birthdays" -> {
                                    occasionCategory = if (action == "Birthdays") "Birthday" else "All"
                                    screen = "Occasions"
                                }
                                else -> {
                                    tab = if (action == "Important") action else "All"
                                    search = ""
                                    screen = "Tasks"
                                }
                            }
                        }
                    }
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(reminderLabel("Today’s schedule"), Modifier.weight(1f).semantics { heading() },
                                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            TextButton(onClick = { plannerDay = today.toString(); screen = "Planner" }) { Text(reminderLabel("See all")) }
                        }
                    }
                } else if (screen == "Calculator") {
                    item {
                        IconButton(onClick = { screen = "Home"; linkedReminderId = null }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.auth_back))
                        }
                    }
                } else item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (screen in listOf("Notes", "Inbox")) IconButton(
                            onClick = { screen = "Home"; linkedReminderId = null },
                        ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.auth_back)) }
                        Text(when {
                            screen == "Notes" && checklistOnly -> reminderLabel("To-do lists")
                            else -> tabs.find { it.first == screen }?.let { stringResource(it.second) } ?: reminderLabel(screen)
                        }, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        if (screen in listOf("Tasks", "Occasions", "Planner")) IconButton(
                            onClick = { addTask(if (screen == "Occasions") "Event" else "Personal") }
                        ) { Icon(Icons.Filled.Add, reminderLabel("Add task")) }
                    }
                }
                if (screen == "Occasions") item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("Birthday", "Anniversary", "Event").forEach { category ->
                            TextButton(onClick = { addTask(category) }) { Text("+ ${reminderLabel(category)}") }
                        }
                    }
                }
                if (screen == "Planner") item {
                    PlannerDay(selectedDay, open.map(::date)) { plannerDay = it.toString() }
                }
                if (screen == "Occasions" && allOccasions.isNotEmpty()) item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("All", "Birthday", "Anniversary", "Event", "Completed").forEach { category ->
                            FilterChip(
                                selected = occasionCategory == category,
                                onClick = { occasionCategory = category },
                                label = { Text(reminderLabel(category)) },
                            )
                        }
                    }
                }
                if (screen == "Tasks") {
                    item {
                        OutlinedTextField(
                            search, { search = it }, Modifier.fillMaxWidth(), singleLine = true,
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                            trailingIcon = if (search.isNotEmpty()) {
                                {
                                    IconButton(onClick = { search = "" }) {
                                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.pm_cancel))
                                    }
                                }
                            } else null,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            placeholder = { Text(reminderLabel("Search reminders")) }, shape = RoundedCornerShape(16.dp),
                        )
                    }
                    item {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("Today", "Upcoming", "Important", "Completed", "All").forEach { name ->
                                FilterChip(selected = tab == name, onClick = { tab = name }, label = { Text(reminderLabel(name)) })
                            }
                        }
                    }
                    item {
                        Text(
                            "${reminderLabel("Reminders")} · ${visible.size}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                if (screen == "Notes") item {
                    NotesScreen(notes, owner, allNotes, reminders, checklistOnly, linkedReminderId,
                        onShowAll = { linkedReminderId = null }, onEdit = { editingNote = it }, loading = loadedNotes == null)
                } else if (screen == "Calculator") item { CalculatorScreen() } else if (loadedReminders == null) item {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                } else if (visible.isEmpty()) item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            if (screen == "Tasks" && search.isNotBlank()) stringResource(R.string.util_none)
                            else reminderLabel("No reminders here yet"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (screen in listOf("Tasks", "Planner") && search.isBlank()) {
                            OutlinedButton(onClick = { addTask() }) { Text(reminderLabel("Add task")) }
                        }
                    }
                }
                if (screen != "Notes" && screen != "Calculator") items(visible, key = Reminder::id) { reminder ->
                    ReminderRow(reminder, onEdit = { editingId = reminder.id }, onDelete = { deletingId = reminder.id }, onNotes = {
                        showNotes(false)
                        linkedReminderId = reminder.id
                    }, now = now) { snooze ->
                        scope.launch {
                            try {
                                if (!repository.finish(reminder.id, reminder.revision, snooze)) snack.showSnackbar(context.getString(R.string.reminder_changed_reopen))
                            } catch (failure: CancellationException) {
                                throw failure
                            } catch (_: Exception) {
                                snack.showSnackbar(context.getString(R.string.error_update_reminder))
                            }
                        }
                    }
                }
            }
        }
    }

    if (utilitiesVisible) {
        ModalBottomSheet(onDismissRequest = { utilitiesVisible = false }) {
            UtilitiesMenu(onNotes = ::showNotes, onCalculator = {
                utilitiesVisible = false
                screen = "Calculator"
            })
        }
    }

    editingId?.let { id ->
        val existing = reminders.firstOrNull { it.id == id }
        if (id.isEmpty() || existing != null) {
            ReminderEditor(
                existing, owner, languageTag,
                initialCategory = newCategory,
                initialDay = selectedDay.takeIf { screen == "Planner" && it >= today },
                onDismiss = { editingId = null },
            ) { reminder ->
                val receipt = if (existing == null) repository.create(reminder) else repository.edit(reminder)
                editingId = null
                if (receipt != null && existing == null) {
                    when {
                        screen == "Planner" -> plannerDay = date(reminder).toString()
                        reminder.isOccasion() -> {
                            occasionCategory = reminder.category
                            screen = "Occasions"
                        }
                        screen == "Tasks" || screen == "Occasions" -> {
                            tab = if (date(reminder) > today) "Upcoming" else "Today"
                            search = ""
                            screen = "Tasks"
                        }
                    }
                }
                scope.launch {
                    snack.currentSnackbarData?.dismiss()
                    when (receipt) {
                        AlarmScheduleReceipt.EXACT, AlarmScheduleReceipt.ALARM_CLOCK ->
                            snack.showSnackbar(context.getString(R.string.alarm_exact_saved))
                        null -> snack.showSnackbar(context.getString(R.string.reminder_changed_reopen_edit))
                        else -> {
                            val reason = when (receipt) {
                                AlarmScheduleReceipt.INEXACT -> R.string.alarm_inexact
                                AlarmScheduleReceipt.BLOCKED -> R.string.alarm_blocked
                                else -> R.string.alarm_failure
                            }
                            val result = snack.showSnackbar(
                                context.getString(R.string.alarm_not_exact, context.getString(reason)),
                                actionLabel = context.getString(R.string.open_settings),
                                withDismissAction = true,
                                duration = SnackbarDuration.Indefinite,
                            )
                            if (result == SnackbarResult.ActionPerformed) when (receipt) {
                                AlarmScheduleReceipt.INEXACT -> onEnableExactAlarms()
                                AlarmScheduleReceipt.BLOCKED -> onEnableAlerts()
                                else -> onOpenSettings()
                            }
                        }
                    }
                }
            }
        }
    }

    editingNote?.let { id ->
        val existing = allNotes.firstOrNull { it.id == id }
        if (id.isEmpty() || existing != null) {
            NoteEditor(existing, reminders, linkedReminderId, owner, notes, checklistOnly) { editingNote = null }
        }
    }

    val deleting = deletingId?.let { id -> reminders.firstOrNull { it.id == id } }
    LaunchedEffect(loadedReminders, deletingId) {
        if (loadedReminders != null && deletingId != null && deleting == null) {
            deletingId = null
        }
    }
    deleting?.let { reminder ->
        AlertDialog(
            onDismissRequest = { deletingId = null },
            title = { Text(reminderLabel("Delete this reminder?")) },
            text = { Text(reminder.title) },
            confirmButton = {
                TextButton(onClick = {
                    deletingId = null
                    scope.launch {
                        try {
                            if (!repository.cancel(reminder.id, reminder.revision)) {
                                snack.showSnackbar(context.getString(R.string.reminder_changed_reopen_delete))
                            }
                        } catch (failure: CancellationException) {
                            throw failure
                        } catch (_: Exception) {
                            snack.showSnackbar(context.getString(R.string.error_delete_reminder))
                        }
                    }
                }) { Text(reminderLabel("Delete"), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deletingId = null }) { Text(reminderLabel("Cancel")) } },
        )
    }
}

@Composable
internal fun SpeakIcon(diameter: Int = 36) {
    val ink = MaterialTheme.colorScheme.onPrimary
    Canvas(Modifier.size(diameter.dp).background(MaterialTheme.colorScheme.primary, CircleShape).padding((diameter / 6).dp)) {
        val unit = size.width / 24f
        drawLine(ink, Offset(center.x, 5 * unit), Offset(center.x, 11 * unit), 6 * unit, StrokeCap.Round)
        drawArc(ink, 0f, 180f, false, Offset(5 * unit, 4 * unit), Size(14 * unit, 14 * unit),
            style = Stroke(2 * unit, cap = StrokeCap.Round))
        drawLine(ink, Offset(center.x, 18 * unit), Offset(center.x, 21 * unit), 2 * unit, StrokeCap.Round)
    }
}

@Composable
private fun NextReminder(reminder: Reminder?, open: (String) -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp),
        color = Color(0xFF392854), contentColor = Color.White) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text(reminderLabel("Next reminder"), style = MaterialTheme.typography.labelMedium, color = Color(0xFFE1D4F8))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (reminder != null) Art(reminder.category)
                Text(reminder?.title ?: reminderLabel("You’re all caught up"), style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            }
            if (reminder != null) {
                Text("${reminderLabel(reminder.category)} · ${reminderLabel(reminder.repeatRule)}", style = MaterialTheme.typography.bodyMedium)
                Text(formattedDue(reminder), fontWeight = FontWeight.Bold)
                TextButton(onClick = { open(reminder.id) }, modifier = Modifier.background(Color(0xFFEFE7FF), RoundedCornerShape(12.dp))) {
                    Text(reminderLabel("View reminder"), color = Color(0xFF392853))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReminderRow(reminder: Reminder, onEdit: () -> Unit, onDelete: () -> Unit, onNotes: () -> Unit, now: Long, finish: (Boolean) -> Unit) {
    var expanded by rememberSaveable(reminder.revision) { mutableStateOf(false) }
    Surface(onClick = { expanded = !expanded }, shape = RoundedCornerShape(18.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Art(reminder.category)
                Column(Modifier.weight(1f)) {
                    Text(reminder.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(formattedDue(reminder), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    reminder.daysUntilEvent(now)?.let { days ->
                        Text(when (days) { 0L -> reminderLabel("Today"); 1L -> reminderLabel("Tomorrow"); else -> "${reminderLabel("Days left")} · $days" },
                            color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                    }
                    if (reminder.missed || reminder.priority !in listOf("Normal", "Low")) {
                        Text(reminderLabel(if (reminder.missed) "Missed" else reminder.priority),
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
                    }
                }
                val doneLabel = reminderLabel("Done")
                if (!reminder.done) Checkbox(false, { finish(false) },
                    modifier = Modifier.semantics { contentDescription = "$doneLabel · ${reminder.title}" })
                else Text(doneLabel, style = MaterialTheme.typography.labelMedium)
            }
            if (expanded) {
                Text("${reminderLabel(reminder.category)} · ${reminderLabel(reminder.repeatRule)} · ${reminder.zone}", style = MaterialTheme.typography.bodySmall)
                if (reminder.notes.isNotBlank()) Text(reminder.notes)
                FlowRow {
                    if (!reminder.done) TextButton(onClick = onEdit) { Text(reminderLabel("Edit")) }
                    if (reminder.notified && !reminder.done) TextButton(onClick = { finish(true) }) { Text(reminderLabel("Snooze 10 min")) }
                    TextButton(onClick = onNotes) { Text(reminderLabel("View notes")) }
                    TextButton(onClick = onDelete) { Text(reminderLabel("Delete"), color = MaterialTheme.colorScheme.error) }
                }
            }
        }
    }
}

private fun date(reminder: Reminder): LocalDate =
    Instant.ofEpochMilli(reminder.dueAt).atZone(ZoneId.systemDefault()).toLocalDate()

@Composable
private fun formattedDue(reminder: Reminder): String {
    val context = LocalContext.current
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    val date = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
    val time = DateTimeFormatter.ofPattern(if (android.text.format.DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a", locale)
    val at = Instant.ofEpochMilli(reminder.dueAt).atZone(ZoneId.systemDefault())
    return "${at.format(date)} · ${at.format(time)}"
}
