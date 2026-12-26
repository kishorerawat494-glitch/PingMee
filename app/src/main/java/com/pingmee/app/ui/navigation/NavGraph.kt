package com.pingmee.app.ui.navigation
import com.pingmee.app.ui.theme.backdropForNavigation
import com.pingmee.app.ui.theme.pingMeePageBackdrop
import com.pingmee.app.ui.theme.EmptyState

import com.pingmee.app.ui.theme.PingMeeIcons
import com.pingmee.app.ui.theme.CatalogIcon

import androidx.activity.compose.BackHandler
import com.pingmee.app.ui.theme.reminderBackdrop
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pingmee.app.R
import com.pingmee.app.alarm.AlarmScheduleReceipt
import com.pingmee.app.data.QuickNoteDao
import com.pingmee.app.data.Reminder
import com.pingmee.app.data.EventRules
import com.pingmee.app.data.ReminderRepository
import com.pingmee.app.ui.home.HomeHeader
import com.pingmee.app.ui.home.HomeSummary
import com.pingmee.app.ui.planner.PlannerDay
import com.pingmee.app.ui.reminderLabel
import com.pingmee.app.ui.tasks.ReminderEditor
import com.pingmee.app.ui.theme.Art
import com.pingmee.app.ui.theme.Glyph
import com.pingmee.app.ui.theme.PingMeeBottomBar
import com.pingmee.app.ui.theme.PingMeeBrandBar
import com.pingmee.app.ui.theme.PingMeeTabs
import com.pingmee.app.ui.utilities.CalculatorScreen
import com.pingmee.app.ui.utilities.NoteEditor
import com.pingmee.app.ui.utilities.NotesScreen
import com.pingmee.app.ui.utilities.UtilitiesMenu
import com.pingmee.app.ui.utilities.linkHabitToReminder
import com.pingmee.app.ui.utilities.HabitTrackerScreen
import com.pingmee.app.ui.utilities.FocusPomodoroScreen
import com.pingmee.app.ui.utilities.ExpenseCloudGateway
import com.pingmee.app.ui.utilities.ExpensesManagerScreen
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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
    pendingFamilyInvite: String? = null,
    @Suppress("UNUSED_PARAMETER") onConsumeFamilyInvite: () -> Unit = {},
    onOpenProfile: (() -> Unit)? = null,
    requestedScreen: String? = null,
    onConsumeRequestedScreen: () -> Unit = {},
    timeFormatMode: String = "12h",
    expenseCloud: ExpenseCloudGateway? = null,
    speakActive: Boolean = false,
    onStopSpeak: () -> Unit = {},
    speakX: Float = 1f,
    speakY: Float = 1f,
    onSpeakPositionChanged: (Float, Float) -> Unit = { _, _ -> },
    requestedEditReminder: String? = null,
    onConsumeRequestedEditReminder: () -> Unit = {},
) {
    val reminderFlow = remember(repository, owner) { repository.reminders(owner) }
    val loadedReminders by reminderFlow.collectAsStateWithLifecycle(null)
    val reminders = loadedReminders.orEmpty()
    val notesFlow = remember(notes, owner) { notes.observeAll(owner) }
    val loadedNotes by notesFlow.collectAsStateWithLifecycle(null)
    val allNotes = loadedNotes.orEmpty()
    val linkedNoteCounts = remember(allNotes) {
        allNotes.filter { !it.reminderId.isNullOrBlank() }
            .groupBy { it.reminderId!! }
            .mapValues { (_, list) ->
                val checklists = list.count { it.checklist }
                Pair(list.size - checklists, checklists)
            }
    }

    var screen by rememberSaveable { mutableStateOf("Home") }
    var originTab by rememberSaveable { mutableStateOf("Home") }
    fun openSubScreen(target: String) {
        if (screen in listOf("Home", "Tasks", "Planner", "Occasions")) originTab = screen
        screen = target
    }
    LaunchedEffect(requestedScreen) {
        if (requestedScreen != null) {
            if (requestedScreen in listOf("Home", "Tasks", "Planner", "Occasions")) {
                screen = requestedScreen
            } else {
                openSubScreen(requestedScreen)
            }
            onConsumeRequestedScreen()
        }
    }
    var tab by rememberSaveable { mutableStateOf("Today") }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var editingNote by rememberSaveable { mutableStateOf<String?>(null) }
    var linkedReminderId by rememberSaveable { mutableStateOf<String?>(null) }
    var deletingId by rememberSaveable { mutableStateOf<String?>(null) }
    var occasionCategory by rememberSaveable { mutableStateOf("All") }
    var occasionSearch by rememberSaveable { mutableStateOf("") }
    var utilitiesVisible by rememberSaveable { mutableStateOf(false) }
    var checklistOnly by rememberSaveable { mutableStateOf(false) }
    val snack = remember { SnackbarHostState() }
    val context = LocalContext.current
    val clockLocale = LocalConfiguration.current.locales[0]
    val numbers = remember(clockLocale) { java.text.NumberFormat.getIntegerInstance(clockLocale) }
    val use24HourClock = resolveReminder24Hour(context, timeFormatMode)
    val clock = remember(clockLocale, use24HourClock) { reminderClockFormatter(clockLocale, use24HourClock) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(loadedReminders, editingId, linkedReminderId) {
        if (loadedReminders == null) return@LaunchedEffect
        val missingEditor = !editingId.isNullOrEmpty() && reminders.none { it.id == editingId }
        val missingLink = linkedReminderId != null && reminders.none { it.id == linkedReminderId }
        if (missingEditor) editingId = null
        if (missingLink) linkedReminderId = null
        if (missingEditor || missingLink) scope.launch { snack.showSnackbar(context.getString(R.string.reminder_no_longer_available)) }
    }

    LaunchedEffect(openNotesFor) {
        if (openNotesFor != null) {
            openSubScreen("Notes")
            checklistOnly = false
            linkedReminderId = openNotesFor
            onNotesOpened()
        }
    }
    var quickAdd by rememberSaveable { mutableStateOf(false) }
    var newCategory by rememberSaveable { mutableStateOf("Personal") }
    var reminderTitle by rememberSaveable(owner) { mutableStateOf("") }
    var pendingHabit by rememberSaveable(owner) { mutableStateOf<String?>(null) }
    var noteReminderId by rememberSaveable(owner) { mutableStateOf<String?>(null) }
    fun closeEditor() {
        editingId = null
        pendingHabit = null
        reminderTitle = ""
    }
    LaunchedEffect(requestedEditReminder, loadedReminders, owner) {
        val requested = requestedEditReminder ?: return@LaunchedEffect
        if (loadedReminders == null) return@LaunchedEffect
        if (reminders.any { it.id == requested && it.owner == owner && !it.done }) {
            editingId = requested
            quickAdd = false
            pendingHabit = null
            reminderTitle = ""
        } else scope.launch { snack.showSnackbar(context.getString(R.string.reminder_no_longer_available)) }
        onConsumeRequestedEditReminder()
    }
    LaunchedEffect(manualAdd) {
        if (manualAdd) {
            pendingHabit = null
            reminderTitle = ""
            quickAdd = false
            newCategory = "Personal"
            screen = "Tasks"
            editingId = ""
            onManualAddOpened()
        }
    }
    LaunchedEffect(pendingFamilyInvite) {
        if (!pendingFamilyInvite.isNullOrBlank()) {
            onFamily()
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
    val open = remember(reminders) { reminders.filterNot(Reminder::done) }
    val allOccasions = remember(reminders) { reminders.filter { it.isOccasion() } }
    val inbox = remember(open) { open.filter { it.notified || it.missed } }
    val taskQuery = search.trim()
    val tasks = remember(reminders, taskQuery) {
        reminders.filter {
            !it.isOccasion() && (it.title.contains(taskQuery, true) || it.notes.contains(taskQuery, true))
        }
    }
    val occQuery = occasionSearch.trim()
    val eventRows = remember(screen, allOccasions, occasionCategory, occQuery, now) {
        if (screen == "Occasions") EventRules.rows(allOccasions, occasionCategory, occQuery, now) else emptyList()
    }
    val visible = remember(screen, open, selectedDay, tasks, tab, today, eventRows, inbox) {
        when (screen) {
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
            "Occasions" -> eventRows.map { it.reminder }
            "Inbox" -> inbox
            else -> open.filter { !it.isOccasion() && date(it) == today }
        }
    }

    fun addTask(category: String = "Personal", quick: Boolean = false) {
        quickAdd = quick
        newCategory = category
        editingId = ""
    }

    fun showNotes(checklist: Boolean) {
        checklistOnly = checklist
        linkedReminderId = null
        utilitiesVisible = false
        openSubScreen("Notes")
    }

    fun completeOrSnooze(reminder: Reminder, snooze: Boolean) {
        scope.launch {
            try {
                if (!repository.finish(reminder.id, reminder.revision, snooze)) {
                    snack.showSnackbar(context.getString(R.string.reminder_changed_reopen))
                }
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: Exception) {
                snack.showSnackbar(context.getString(R.string.error_update_reminder))
            }
        }
    }

    val isUtilityOrSub = screen in listOf("Notes", "Inbox", "Calculator", "Habits", "Focus", "Expenses")
    fun navigateBack() {
        screen = if (isUtilityOrSub) originTab else "Home"
        linkedReminderId = null
    }
    BackHandler(screen != "Home") { navigateBack() }

    val isDualActionRow = screen in listOf("Notes", "Tasks", "Planner")
    var floatingSpeakWidth by remember { mutableStateOf(58.dp) }
    Scaffold(
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        snackbarHost = { SnackbarHost(snack) },
        bottomBar = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                PingMeeBottomBar(
                    activeTab = screen,
                    onSelectTab = { name ->
                        screen = name
                        linkedReminderId = null
                    },
                )
            }
        },
    ) { padding ->
        Box(
            Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()
                .pingMeePageBackdrop(backdropForNavigation(screen, checklistOnly)),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            if (screen in setOf("Notes", "Habits", "Expenses")) {
                PingMeeBrandBar(
                    modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                    onBack = ::navigateBack,
                    trailing = {
                        val utilitiesLabel = stringResource(R.string.pm_utilities)
                        IconButton(onClick = { utilitiesVisible = true }, modifier = Modifier.testTag("utility_switcher").semantics { contentDescription = utilitiesLabel }) {
                            Glyph("Utilities", modifier = Modifier.size(22.dp), color = MaterialTheme.colorScheme.primary)
                        }
                        if (onOpenProfile != null) {
                            val profileLabel = stringResource(R.string.account_ui_profile)
                            IconButton(onClick = onOpenProfile, modifier = Modifier.testTag("nav_profile_button").semantics { contentDescription = profileLabel }) {
                                Glyph("Profile", modifier = Modifier.size(22.dp), color = MaterialTheme.colorScheme.primary)
                            }
                        }
                        IconButton(onClick = onOpenSettings, modifier = Modifier.testTag("nav_settings_button")) {
                            CatalogIcon(PingMeeIcons.Settings, contentDescription = stringResource(R.string.open_settings), tint = MaterialTheme.colorScheme.onBackground)
                        }
                    },
                )
                Box(Modifier.weight(1f).widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = if (isDualActionRow) 0.dp else 76.dp).testTag("page_content")) {
                    key(screen, owner) {
                        when (screen) {
                            "Notes" -> NotesScreen(
                                notes, owner, allNotes, reminders, checklistOnly, linkedReminderId,
                                onShowAll = { linkedReminderId = null }, onEdit = { editingNote = it },
                                loading = loadedNotes == null, modifier = Modifier.fillMaxSize(),
                            )
                            "Habits" -> HabitTrackerScreen(owner, reminders = reminders, onCreateDailyReminder = { habit, title ->
                                pendingHabit = habit
                                reminderTitle = title
                                addTask()
                            }, modifier = Modifier.fillMaxSize())
                            "Expenses" -> ExpensesManagerScreen(owner, reminders, expenseCloud = expenseCloud, modifier = Modifier.fillMaxSize())
                        }
                    }
                }
            } else LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).widthIn(max = 640.dp).fillMaxWidth().testTag("page_content"),
                contentPadding = PaddingValues(
                    start = 20.dp,
                    end = 20.dp,
                    top = 16.dp,
                    bottom = if (isDualActionRow) 16.dp else 92.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (screen == "Home") {
                    item { HomeHeader(displayName, today, inbox.size, onOpenSettings, onOpenProfile) { openSubScreen("Inbox") } }
                    item {
                        val nextUpcoming = open.firstOrNull { !it.isOccasion() && it.dueAt > now && !it.notified && !it.missed }
                            ?: open.firstOrNull { it.dueAt > now && !it.notified && !it.missed }
                        NextReminder(
                            reminder = nextUpcoming,
                            clock = clock,
                            now = now,
                            open = { editingId = it },
                        )
                    }
                    item {
                        HomeSummary(open) { action ->
                            when (action) {
                                "Family" -> onFamily()
                                "Utilities" -> utilitiesVisible = true
                                "Quick add" -> addTask(quick = true)

                                "Add task" -> addTask()
                                "Events", "Birthdays" -> {
                                    occasionCategory = if (action == "Birthdays") "Birthday" else "All"
                                    occasionSearch = ""
                                    screen = "Occasions"
                                }
                                else -> {
                                    tab = if (action == "Important") action else "Today"
                                    search = ""
                                    screen = "Tasks"
                                }
                            }
                        }
                    }
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                reminderLabel("Today"),
                                Modifier.weight(1f).semantics { heading() },
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                            TextButton(onClick = onFamily, contentPadding = PaddingValues(horizontal = 8.dp)) {
                                Glyph("Family", Modifier.size(22.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    reminderLabel("Family"),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                } else if (screen == "Calculator") {
                    item {
                        PingMeeBrandBar(
                            onBack = ::navigateBack,
                            trailing = {
                                if (screen in setOf("Calculator", "Focus")) {
                                    val utilitiesLabel = stringResource(R.string.pm_utilities)
                                    IconButton(onClick = { utilitiesVisible = true }, modifier = Modifier.testTag("utility_switcher").semantics { contentDescription = utilitiesLabel }) {
                                        Glyph("Utilities", modifier = Modifier.size(22.dp), color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                                if (onOpenProfile != null) {
                                    val profileLabel = stringResource(R.string.account_ui_profile)
                                    IconButton(onClick = onOpenProfile, modifier = Modifier.testTag("nav_profile_button").semantics { contentDescription = profileLabel }) {
                                        Glyph("Profile", modifier = Modifier.size(22.dp), color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                                IconButton(onClick = onOpenSettings, modifier = Modifier.testTag("nav_settings_button")) {
                                    CatalogIcon(
                                        PingMeeIcons.Settings,
                                        contentDescription = stringResource(R.string.open_settings),
                                        tint = MaterialTheme.colorScheme.onBackground,
                                    )
                                }
                            },
                        )
                    }
                } else {
                    item {
                        val isSubPage = screen in listOf("Notes", "Inbox", "Habits", "Focus", "Expenses")
                        PingMeeBrandBar(
                            onBack = if (isSubPage) ::navigateBack else null,
                            trailing = {
                                if (screen in setOf("Calculator", "Focus")) {
                                    val utilitiesLabel = stringResource(R.string.pm_utilities)
                                    IconButton(onClick = { utilitiesVisible = true }, modifier = Modifier.testTag("utility_switcher").semantics { contentDescription = utilitiesLabel }) {
                                        Glyph("Utilities", modifier = Modifier.size(22.dp), color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                                if (onOpenProfile != null) {
                                    val profileLabel = stringResource(R.string.account_ui_profile)
                                    IconButton(onClick = onOpenProfile, modifier = Modifier.testTag("nav_profile_button").semantics { contentDescription = profileLabel }) {
                                        Glyph("Profile", modifier = Modifier.size(22.dp), color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                                IconButton(onClick = onOpenSettings, modifier = Modifier.testTag("nav_settings_button")) {
                                    CatalogIcon(
                                        PingMeeIcons.Settings,
                                        contentDescription = stringResource(R.string.open_settings),
                                        tint = MaterialTheme.colorScheme.onBackground,
                                    )
                                }
                            },
                        )
                    }
                    if (screen in listOf("Tasks", "Planner", "Occasions", "Inbox")) item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                PingMeeTabs.find { it.first == screen }?.let { stringResource(it.second) } ?: reminderLabel(screen),
                                Modifier.weight(1f).semantics { heading() },
                                style = MaterialTheme.typography.headlineLarge,
                                fontWeight = FontWeight.Bold,
                            )
                            if (screen == "Occasions") {
                                Button(
                                    onClick = { addTask(occasionCategory.takeIf(EventRules::isEvent) ?: "Event") },
                                    modifier = Modifier.testTag("add_event"),
                                    shape = RoundedCornerShape(999.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.secondary,
                                        contentColor = MaterialTheme.colorScheme.onSecondary,
                                    ),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                                ) {
                                    CatalogIcon(PingMeeIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(reminderLabel("Event"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }

                if (screen == "Occasions") {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            EventRules.filters.forEach { key ->
                                val label = when (key) {
                                    "Birthday" -> reminderLabel("Birthdays")
                                    "Anniversary" -> stringResource(R.string.event_anniversaries)
                                    "Event" -> reminderLabel("Events")
                                    else -> reminderLabel("All")
                                }
                                PageFilter(label, occasionCategory == key) { occasionCategory = key }
                            }
                        }
                    }
                    if (allOccasions.isNotEmpty()) {
                        item { ReminderSearch(occasionSearch) { occasionSearch = it } }
                    }
                }

                if (screen == "Planner") item {
                    PlannerDay(selectedDay, open.map(::date), today = today) { plannerDay = it.toString() }
                }

                if (screen == "Tasks") {
                    item { ReminderSearch(search) { search = it } }
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf("Today", "Upcoming", "Important", "Completed", "All").forEach { name ->
                                PageFilter(reminderLabel(name), tab == name) { tab = name }
                            }
                        }
                    }
                    item {
                        Text(
                            "${reminderLabel("Reminders")} · ${numbers.format(visible.size)}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                if (screen == "Calculator") item {
                    CalculatorScreen()
                } else if (screen == "Focus") item {
                    FocusPomodoroScreen(owner)
                } else if (loadedReminders == null) item {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                } else if (visible.isEmpty()) item {
                    val searching = (screen == "Tasks" && search.isNotBlank()) ||
                        (screen == "Occasions" && occQuery.isNotBlank())
                    EmptyState(
                        icon = screen,
                        message = when {
                            screen == "Occasions" -> stringResource(R.string.event_none)
                            searching -> stringResource(R.string.util_none)
                            screen == "Home" -> reminderLabel("You’re all caught up")
                            else -> reminderLabel("No reminders here yet")
                        },
                    )
                } else if (screen == "Occasions") {
                    items(eventRows, key = { it.reminder.id }) { row ->
                        OccasionRow(
                            reminder = row.reminder,
                            occurrence = row.occurrence,
                            now = now,
                            onEdit = { editingId = row.reminder.id },
                            onDelete = { deletingId = row.reminder.id },
                            onNotes = {
                                showNotes(false)
                                linkedReminderId = row.reminder.id
                            },
                        )
                    }
                } else if (screen == "Home") {
                    items(visible, key = Reminder::id) { reminder ->
                        HomeTimelineRow(
                            reminder = reminder,
                            clock = clock,
                            onEdit = { editingId = reminder.id },
                            onDone = { completeOrSnooze(reminder, snooze = false) },
                        )
                    }
                } else if (screen == "Planner") {
                    itemsIndexed(visible, key = { _, r -> r.id }) { index, reminder ->
                        val (noteCount, checklistCount) = linkedNoteCounts[reminder.id] ?: (0 to 0)
                        PlannerTimelineRow(
                            reminder = reminder,
                            clock = clock,
                            highlighted = index == 0 && !reminder.done,
                            isFirst = index == 0,
                            isLast = index == visible.lastIndex,
                            linkedNoteCount = noteCount,
                            linkedChecklistCount = checklistCount,
                            onEdit = { editingId = reminder.id },
                            onDelete = { deletingId = reminder.id },
                            onNotes = {
                                showNotes(false)
                                linkedReminderId = reminder.id
                            },
                            now = now,
                        ) { snooze -> completeOrSnooze(reminder, snooze) }
                    }
                } else if (screen == "Inbox") {
                    items(visible, key = Reminder::id) { reminder ->
                        InboxReminderRow(
                            reminder = reminder,
                            clock = clock,
                            onEdit = { editingId = reminder.id },
                            onDone = { completeOrSnooze(reminder, snooze = false) },
                        )
                    }
                } else {
                    itemsIndexed(visible, key = { _, r -> r.id }) { index, reminder ->
                        val (noteCount, checklistCount) = linkedNoteCounts[reminder.id] ?: (0 to 0)
                        ReminderRow(
                            reminder = reminder,
                            clock = clock,
                            highlighted = screen == "Tasks" && tab == "Today" && index == 0 && !reminder.done,
                            linkedNoteCount = noteCount,
                            linkedChecklistCount = checklistCount,
                            onEdit = { editingId = reminder.id },
                            onDelete = { deletingId = reminder.id },
                            onNotes = {
                                showNotes(false)
                                linkedReminderId = reminder.id
                            },
                            now = now,
                        ) { snooze -> completeOrSnooze(reminder, snooze) }
                    }
                }
            }
                if (isDualActionRow) {
                    Row(
                        modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        val notesMode = screen == "Notes"
                        val label = if (!notesMode) "Add task" else if (checklistOnly) "Add checklist" else "Add note"
                        Box(Modifier.weight(1f)) {
                            ExtendedFloatingActionButton(
                                modifier = Modifier.testTag(if (notesMode) "notes_add_fab" else "main_add_fab"),
                                shape = CircleShape,
                                containerColor = MaterialTheme.colorScheme.secondary,
                                contentColor = MaterialTheme.colorScheme.onSecondary,
                                text = { Text(reminderLabel(label), maxLines = 2, overflow = TextOverflow.Ellipsis) },
                                icon = { CatalogIcon(PingMeeIcons.Add, contentDescription = null) },
                                onClick = { if (notesMode) editingNote = "" else addTask() },
                            )
                        }
                        // The default Speak position shares this row; dragging never moves Add.
                        Spacer(Modifier.width(floatingSpeakWidth))
                    }
                }
            }
            FloatingSpeakOverlay(
                x = speakX, y = speakY, onPositionChanged = onSpeakPositionChanged,
                onClick = onOpenSpeak, active = speakActive, onStop = onStopSpeak,
                bottomMargin = if (isDualActionRow) 8.dp else 14.dp,
                onWidthChanged = { floatingSpeakWidth = it },
            )
        }
    }

    if (utilitiesVisible) {
        ModalBottomSheet(
            onDismissRequest = { utilitiesVisible = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            modifier = Modifier.testTag("utilities_bottom_sheet"),
        ) {
            UtilitiesMenu(
                onNotes = ::showNotes,
                onCalculator = {
                    utilitiesVisible = false
                    openSubScreen("Calculator")
                },
                onHabits = {
                    utilitiesVisible = false
                    openSubScreen("Habits")
                },
                onFocus = {
                    utilitiesVisible = false
                    openSubScreen("Focus")
                },
                onExpenses = {
                    utilitiesVisible = false
                    openSubScreen("Expenses")
                },
            )
        }
    }

    editingId?.let { id ->
        val existing = reminders.firstOrNull { it.id == id }
        if (id.isEmpty() || existing != null) {
            ReminderEditor(
                existing, owner, languageTag,
                initialCategory = newCategory,
                quickAdd = quickAdd && existing == null,
                timeFormatMode = timeFormatMode,
                initialDay = selectedDay.takeIf { screen == "Planner" && it >= today },
                initialTitle = reminderTitle,
                initialRepeat = if (pendingHabit != null) "Daily" else null,
                linkedNoteCount = linkedNoteCounts[id]?.first ?: 0,
                linkedChecklistCount = linkedNoteCounts[id]?.second ?: 0,
                onOpenLinkedNotes = {
                    closeEditor()
                    showNotes(false)
                    linkedReminderId = id
                },
                onDismiss = ::closeEditor,
            ) { reminder ->
                val receipt = if (existing == null) repository.create(reminder) else repository.edit(reminder)
                if (receipt != null && existing == null) {
                    val habitId = pendingHabit
                    if (habitId != null) {
                        kotlinx.coroutines.withContext(Dispatchers.IO) {
                            linkHabitToReminder(context, owner, habitId, reminder.id)
                        }
                    }
                    if (editingNote != null) noteReminderId = reminder.id
                    when {
                        editingNote != null || pendingHabit != null -> Unit
                        screen == "Planner" -> plannerDay = date(reminder).toString()
                        reminder.isOccasion() -> {
                            occasionCategory = reminder.category
                            occasionSearch = ""
                            screen = "Occasions"
                        }
                        screen == "Tasks" || screen == "Occasions" -> {
                            tab = if (date(reminder) > today) "Upcoming" else "Today"
                            search = ""
                            screen = "Tasks"
                        }
                    }
                }
                closeEditor()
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
        key(owner, id) {
            NoteEditor(
                existing, reminders, linkedReminderId, owner, notes, checklistOnly,
                timeFormatMode = timeFormatMode,
                editingNoteId = id.takeIf { it.isNotEmpty() },
                onCreateReminder = { title ->
                    reminderTitle = title
                    addTask()
                },
                reminderEditorOpen = editingId != null,
                createdReminderId = noteReminderId,
                onCreatedReminderConsumed = { noteReminderId = null },
            ) {
                noteReminderId = null
                editingNote = null
            }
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
private fun PageFilter(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    FilterChip(
        selected = selected,
        onClick = onClick,
        shape = CircleShape,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = colors.surface,
            labelColor = colors.onSurfaceVariant,
            selectedContainerColor = colors.primary,
            selectedLabelColor = colors.onPrimary,
        ),
        border = if (selected) null else BorderStroke(1.dp, colors.outlineVariant),
        label = { Text(label, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium) },
    )
}

@Composable
private fun ReminderSearch(query: String, onChange: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    OutlinedTextField(
        query, onChange, Modifier.fillMaxWidth(), singleLine = true,
        leadingIcon = { CatalogIcon(PingMeeIcons.Search, null) },
        trailingIcon = if (query.isEmpty()) null else {
            {
                IconButton(onClick = { onChange("") }) {
                    CatalogIcon(PingMeeIcons.Close, stringResource(R.string.pm_cancel))
                }
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        placeholder = { Text(reminderLabel("Search reminders")) },
        shape = RoundedCornerShape(16.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = colors.surface,
            unfocusedContainerColor = colors.surface,
            unfocusedBorderColor = colors.outlineVariant,
        ),
    )
}

@Composable
internal fun FloatingSpeakOverlay(
    x: Float,
    y: Float,
    onPositionChanged: (Float, Float) -> Unit,
    onClick: () -> Unit,
    active: Boolean = false,
    onStop: (() -> Unit)? = null,
    bottomMargin: Dp = 14.dp,
    onWidthChanged: (Dp) -> Unit = {},
) {
    val density = LocalDensity.current
    val initialSize = with(density) { 58.dp.roundToPx() }
    var controlSize by remember(initialSize) { mutableStateOf(IntSize(initialSize, initialSize)) }
    val currentPosition by rememberUpdatedState(x to y)
    val move by rememberUpdatedState(onPositionChanged)
    BoxWithConstraints(
        Modifier.fillMaxSize().padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = bottomMargin),
        contentAlignment = AbsoluteAlignment.TopLeft,
    ) {
        val travelX = (constraints.maxWidth - controlSize.width).coerceAtLeast(0).toFloat()
        val travelY = (constraints.maxHeight - controlSize.height).coerceAtLeast(0).toFloat()
        Box(
            Modifier.absoluteOffset {
                IntOffset((travelX * x.coerceIn(0f, 1f)).roundToInt(), (travelY * y.coerceIn(0f, 1f)).roundToInt())
            }.onSizeChanged { size ->
                controlSize = size
                onWidthChanged(with(density) { size.width.toDp() })
            },
        ) {
            FloatingSpeakButton(
                onClick = onClick, active = active, onStop = onStop,
                modifier = Modifier.pointerInput(travelX, travelY) {
                    var dragX = currentPosition.first
                    var dragY = currentPosition.second
                    detectDragGestures(
                        onDragStart = {
                            dragX = currentPosition.first
                            dragY = currentPosition.second
                        },
                    ) { change, dragAmount ->
                        change.consume()
                        if (travelX > 0f) dragX = (dragX + dragAmount.x / travelX).coerceIn(0f, 1f)
                        if (travelY > 0f) dragY = (dragY + dragAmount.y / travelY).coerceIn(0f, 1f)
                        move(dragX, dragY)
                    }
                },
            )
        }
    }
}

@Composable
internal fun FloatingSpeakButton(
    onClick: () -> Unit,
    active: Boolean = false,
    onStop: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(if (active) R.string.voice_listening else R.string.nav_speak)
    val stopLabel = stringResource(R.string.voice_stop)
    val colors = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (active && onStop != null) {
            Surface(
                onClick = onStop,
                shape = CircleShape,
                color = colors.errorContainer,
                contentColor = colors.onErrorContainer,
                shadowElevation = 4.dp,
                modifier = Modifier.heightIn(min = 48.dp)
                    .semantics { contentDescription = stopLabel },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        stringResource(R.string.voice_listening),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                    CatalogIcon(PingMeeIcons.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                }
            }
        }
        FloatingActionButton(
            onClick = onClick,
            shape = CircleShape,
            containerColor = if (active) colors.secondary else colors.primary,
            contentColor = if (active) colors.onSecondary else colors.onPrimary,
            elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 6.dp),
            modifier = modifier.size(58.dp).testTag("nav_tab_speak")
                .semantics { contentDescription = label },
        ) {
            CatalogIcon(PingMeeIcons.navigationAction("Speak"), null, Modifier.size(36.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NextReminder(
    reminder: Reminder?,
    clock: DateTimeFormatter,
    now: Long,
    open: (String) -> Unit,
) {
    Surface(
        onClick = { reminder?.let { open(it.id) } },
        enabled = reminder != null,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = Color.Transparent,
        contentColor = Color.White,
    ) {
        Column(
            modifier = Modifier.reminderBackdrop().padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    reminderLabel("Next reminder"),
                    modifier = Modifier.align(Alignment.CenterVertically).semantics { heading() },
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White.copy(alpha = 0.88f),
                )
                if (reminder != null) {
                    Text(
                        countdownLabel(reminder.dueAt, now),
                        modifier = Modifier.background(Color.White.copy(alpha = 0.16f), CircleShape)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    Modifier.size(48.dp).background(Color.White.copy(alpha = 0.15f), RoundedCornerShape(15.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Glyph(reminder?.iconKey ?: "Check", Modifier.size(if (reminder == null) 26.dp else 38.dp), Color.White)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        reminder?.title ?: reminderLabel("You’re all caught up"),
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (reminder != null) {
                        val todayDate = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate()
                        val dayText = when (date(reminder)) {
                            todayDate -> reminderLabel("Today")
                            todayDate.plusDays(1) -> reminderLabel("Tomorrow")
                            else -> formattedDateOnly(reminder)
                        }
                        Text(
                            "$dayText · ${formattedTimeOnly(reminder, clock)}",
                            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                            color = Color.White.copy(alpha = 0.9f),
                        )
                    }
                }
                if (reminder != null) CatalogIcon(PingMeeIcons.KeyboardArrowRight, null, Modifier.size(20.dp))
            }
        }
    }
}

private val Reminder.iconKey: String
    get() = PingMeeIcons.reminderKey(category, eventCategory, title)

private fun Modifier.disclosure(expanded: Boolean, setExpanded: (Boolean) -> Unit) = semantics {
    if (expanded) collapse { setExpanded(false); true }
    else expand { setExpanded(true); true }
}

@Composable
private fun OccasionRow(
    reminder: Reminder,
    occurrence: Long,
    now: Long,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onNotes: () -> Unit,
) {
    var expanded by rememberSaveable(reminder.revision) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val locale = LocalConfiguration.current.locales[0]
    val numbers = remember(locale) { java.text.NumberFormat.getIntegerInstance(locale) }
    val dateFormatter = remember(locale) {
        val datePattern = android.text.format.DateFormat.getBestDateTimePattern(locale, "EEEEMMMMd")
        DateTimeFormatter.ofPattern(datePattern, locale).withDecimalStyle(java.time.format.DecimalStyle.of(locale))
    }
    val zone = runCatching { ZoneId.of(reminder.zone) }.getOrDefault(ZoneId.systemDefault())
    val date = Instant.ofEpochMilli(occurrence).atZone(zone).toLocalDate()
    val days = date.toEpochDay() - Instant.ofEpochMilli(now).atZone(zone).toLocalDate().toEpochDay()
    val formattedDate = date.format(dateFormatter)
    val type = if (reminder.category == "Anniversary" && reminder.eventCategory == "Work") {
        stringResource(R.string.event_work_anniversary)
    } else reminderLabel(reminder.category)
    val countdown = when {
        days == 0L -> reminderLabel("Today")
        days == 1L -> reminderLabel("Tomorrow")
        days > 1 -> "${reminderLabel("Days left")} · ${numbers.format(days)}"
        else -> null
    }

    Surface(
        onClick = { expanded = !expanded },
        shape = RoundedCornerShape(18.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant),
        modifier = Modifier.fillMaxWidth().disclosure(expanded) { expanded = it },
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Art(reminder.iconKey)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        reminder.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(formattedDate, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    Text(
                        listOfNotNull(type, countdown).joinToString(" · "),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.secondary,
                    )
                }
                CatalogIcon(
                    if (expanded) PingMeeIcons.Collapse else PingMeeIcons.Expand,
                    contentDescription = reminderLabel("View reminder"),
                    tint = colors.onSurfaceVariant,
                )
            }
            if (expanded) {
                if (reminder.notes.isNotBlank()) {
                    Text(
                        reminder.notes,
                        color = colors.onSurface,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                FlowRow(modifier = Modifier.padding(top = 4.dp)) {
                    if (!reminder.done) TextButton(onClick = onEdit) { Text(reminderLabel("Edit")) }
                    TextButton(onClick = onNotes) { Text(reminderLabel("View notes")) }
                    TextButton(onClick = onDelete) { Text(reminderLabel("Delete"), color = colors.error) }
                }
            }
        }
    }
}

@Composable
private fun HomeTimelineRow(
    reminder: Reminder,
    clock: DateTimeFormatter,
    onEdit: () -> Unit,
    onDone: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onEdit,
        color = colors.surface,
        contentColor = colors.onSurface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, colors.outlineVariant),
        modifier = Modifier.fillMaxWidth().heightIn(min = 68.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Art(reminder.iconKey)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    reminder.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${formattedTimeOnly(reminder, clock)} · ${reminderLabel(reminder.category)}",
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            CircularTaskCheck(
                checked = reminder.done,
                enabled = !reminder.done,
                onClick = { if (!reminder.done) onDone() },
                borderColor = colors.outline,
                contentDesc = "${reminderLabel("Done")} · ${reminder.title}",
            )
        }
    }
}

@Composable
private fun PlannerTimelineRow(
    reminder: Reminder,
    clock: DateTimeFormatter,
    highlighted: Boolean,
    isFirst: Boolean,
    isLast: Boolean,
    linkedNoteCount: Int,
    linkedChecklistCount: Int,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onNotes: () -> Unit,
    now: Long,
    finish: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TimelineRail(active = highlighted || isFirst, isFirst = isFirst, isLast = isLast)
        Box(Modifier.weight(1f)) {
            ReminderRow(
                reminder = reminder,
                clock = clock,
                highlighted = highlighted,
                linkedNoteCount = linkedNoteCount,
                linkedChecklistCount = linkedChecklistCount,
                onEdit = onEdit,
                onDelete = onDelete,
                onNotes = onNotes,
                now = now,
                finish = finish,
            )
        }
    }
}

@Composable
private fun TimelineRail(active: Boolean, isFirst: Boolean, isLast: Boolean) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.width(16.dp).fillMaxHeight(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier
                .width(1.5.dp)
                .weight(1f)
                .background(if (isFirst) Color.Transparent else colors.outlineVariant),
        )
        Box(
            Modifier
                .size(9.dp)
                .background(if (active) colors.primary else colors.secondary.copy(alpha = 0.55f), CircleShape),
        )
        Box(
            Modifier
                .width(1.5.dp)
                .weight(1f)
                .background(if (isLast) Color.Transparent else colors.outlineVariant),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReminderRow(
    reminder: Reminder,
    clock: DateTimeFormatter,
    highlighted: Boolean = false,
    linkedNoteCount: Int,
    linkedChecklistCount: Int,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onNotes: () -> Unit,
    now: Long,
    finish: (Boolean) -> Unit,
) {
    var expanded by rememberSaveable(reminder.revision) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val locale = LocalConfiguration.current.locales[0]
    val numbers = remember(locale) { java.text.NumberFormat.getIntegerInstance(locale) }
    val deviceZoneId = ZoneId.systemDefault().id
    val isUrgent = !reminder.done && (reminder.missed || reminder.priority !in listOf("Normal", "Low"))
    val cardFg = if (highlighted) Color.White else colors.onSurface
    val cardMuted = if (highlighted) Color.White.copy(alpha = 0.94f) else colors.onSurfaceVariant
    Surface(
        onClick = { expanded = !expanded },
        shape = RoundedCornerShape(18.dp),
        color = if (highlighted) Color.Transparent else colors.surface,
        contentColor = cardFg,
        border = if (highlighted) null else BorderStroke(
            width = 1.dp,
            color = if (reminder.missed && !reminder.done) colors.error.copy(alpha = 0.45f) else colors.outlineVariant,
        ),
        modifier = Modifier.fillMaxWidth().disclosure(expanded) { expanded = it },
    ) {
        Column(
            (if (highlighted) Modifier.reminderBackdrop() else Modifier)
                .padding(horizontal = 10.dp, vertical = 14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val doneLabel = reminderLabel("Done")
                if (!reminder.done) CircularTaskCheck(
                    checked = false,
                    enabled = true,
                    onClick = { finish(false) },
                    borderColor = if (highlighted) cardFg else colors.outline,
                    contentDesc = "$doneLabel · ${reminder.title}",
                ) else Art(reminder.iconKey)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        reminder.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = cardFg,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        formattedDue(reminder, clock),
                        style = MaterialTheme.typography.bodySmall,
                        color = cardMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    reminder.daysUntilEvent(now)?.let { days ->
                        Text(
                            when (days) {
                                0L -> reminderLabel("Today")
                                1L -> reminderLabel("Tomorrow")
                                else -> "${reminderLabel("Days left")} · ${numbers.format(days)}"
                            },
                            color = if (highlighted) cardFg else colors.primary,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (isUrgent) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (highlighted) cardFg.copy(alpha = 0.18f) else colors.errorContainer,
                                contentColor = if (highlighted) cardFg else colors.onErrorContainer,
                            ) {
                                Text(
                                    reminderLabel(if (reminder.missed) "Missed" else reminder.priority),
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                        if (linkedNoteCount > 0 || linkedChecklistCount > 0) {
                            val parts = buildList {
                                if (linkedNoteCount > 0) add("${numbers.format(linkedNoteCount)} ${reminderLabel("Notes")}")
                                if (linkedChecklistCount > 0) add("${numbers.format(linkedChecklistCount)} ${reminderLabel("To-dos")}")
                            }
                            Surface(
                                onClick = onNotes,
                                modifier = Modifier.widthIn(min = 48.dp).heightIn(min = 48.dp),
                                shape = RoundedCornerShape(8.dp),
                                color = Color.Transparent,
                                contentColor = if (highlighted) cardFg else colors.onSecondaryContainer,
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Box(
                                        Modifier
                                            .background(
                                                if (highlighted) cardFg.copy(alpha = 0.18f) else colors.secondaryContainer,
                                                RoundedCornerShape(8.dp),
                                            )
                                            .padding(horizontal = 7.dp, vertical = 2.dp),
                                    ) {
                                        Text(
                                            parts.joinToString(" · "),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                CatalogIcon(
                    if (expanded) PingMeeIcons.Collapse else PingMeeIcons.Expand,
                    contentDescription = reminderLabel("View reminder"),
                    tint = cardMuted,
                )
            }
            if (expanded) {
                val foreignZoneLabel = reminder.zone.takeIf { it.isNotBlank() && it != deviceZoneId }?.let { raw ->
                    runCatching {
                        val reminderZone = ZoneId.of(raw)
                        val zoneDue = Instant.ofEpochMilli(reminder.dueAt).atZone(reminderZone).format(clock)
                        "$zoneDue ${reminderZone.getDisplayName(TextStyle.SHORT, locale)}"
                    }.getOrNull()
                }
                val metaParts = buildList {
                    add(reminderLabel(reminder.category))
                    if (reminder.repeatRule != "Once") add(reminderLabel(reminder.repeatRule))
                    if (foreignZoneLabel != null) add(foreignZoneLabel)
                }
                Text(
                    metaParts.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = cardMuted,
                    modifier = Modifier.padding(top = 8.dp),
                )
                if (reminder.notes.isNotBlank()) {
                    Text(reminder.notes, color = cardFg, modifier = Modifier.padding(top = 4.dp))
                }
                val btnColors = ButtonDefaults.textButtonColors(
                    contentColor = if (highlighted) cardFg else colors.primary,
                )
                FlowRow(modifier = Modifier.padding(top = 4.dp)) {
                    if (!reminder.done) TextButton(onClick = onEdit, colors = btnColors) { Text(reminderLabel("Edit")) }
                    if (reminder.notified && !reminder.done) TextButton(onClick = { finish(true) }, colors = btnColors) { Text(reminderLabel("Snooze 10 min")) }
                    TextButton(onClick = onNotes, colors = btnColors) { Text(reminderLabel("View notes")) }
                    TextButton(onClick = onDelete) { Text(reminderLabel("Delete"), color = if (highlighted) cardFg.copy(alpha = 0.9f) else colors.error) }
                }
            }
        }
    }
}

@Composable
private fun CircularTaskCheck(
    checked: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    borderColor: Color,
    contentDesc: String,
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = { onClick() })
            .semantics { contentDescription = contentDesc },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .border(1.8.dp, borderColor, CircleShape)
                .background(if (checked) borderColor else Color.Transparent, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) CatalogIcon(PingMeeIcons.Check, null, Modifier.size(16.dp), MaterialTheme.colorScheme.surface)
        }
    }
}

@Composable
private fun InboxReminderRow(
    reminder: Reminder,
    clock: DateTimeFormatter,
    onEdit: () -> Unit,
    onDone: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onEdit,
        shape = RoundedCornerShape(18.dp),
        color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Art(reminder.iconKey)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(reminder.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (reminder.missed) {
                    Text(reminderLabel("Missed"), style = MaterialTheme.typography.labelMedium, color = colors.error)
                }
                Text(
                    formattedDue(reminder, clock),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
            Surface(
                onClick = onDone,
                modifier = Modifier.widthIn(min = 48.dp).heightIn(min = 48.dp),
                shape = RoundedCornerShape(999.dp),
                color = Color.Transparent,
                contentColor = colors.onPrimary,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Box(
                        Modifier
                            .background(colors.primary, RoundedCornerShape(999.dp))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            reminderLabel("Done"),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}

internal fun resolveReminder24Hour(context: android.content.Context, mode: String): Boolean =
    reminder24HourForMode(mode) { android.text.format.DateFormat.is24HourFormat(context.applicationContext) }

internal fun reminder24HourForMode(mode: String, systemClock: () -> Boolean): Boolean = when (mode) {
    "24h" -> true
    "12h" -> false
    else -> systemClock()
}

internal fun reminderClockFormatter(
    locale: java.util.Locale,
    use24Hour: Boolean,
    localizedPattern: (java.util.Locale, String) -> String = android.text.format.DateFormat::getBestDateTimePattern,
): DateTimeFormatter {
    val skeleton = if (use24Hour) "Hm" else "hm"
    return runCatching { DateTimeFormatter.ofPattern(localizedPattern(locale, skeleton), locale) }
        .getOrElse { DateTimeFormatter.ofPattern(if (use24Hour) "HH:mm" else "h:mm a", locale) }
        .withDecimalStyle(java.time.format.DecimalStyle.of(locale))
}

private fun formattedTimeOnly(reminder: Reminder, clock: DateTimeFormatter): String =
    Instant.ofEpochMilli(reminder.dueAt).atZone(ZoneId.systemDefault()).format(clock)

internal fun calendarDaysBetween(now: Long, dueAt: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val dueDate = Instant.ofEpochMilli(dueAt).atZone(zone).toLocalDate()
    return java.time.temporal.ChronoUnit.DAYS.between(today, dueDate)
}

@Composable
private fun countdownLabel(dueAt: Long, now: Long): String {
    val diffMinutes = ((dueAt - now) / 60_000L).coerceAtLeast(0L)
    val dayDiff = calendarDaysBetween(now, dueAt)
    val locale = LocalConfiguration.current.locales[0]
    val number = remember(locale) { java.text.NumberFormat.getIntegerInstance(locale) }
    return when {
        diffMinutes < 60L ->
            stringResource(R.string.reminder_due_in_minutes, number.format(diffMinutes.coerceAtLeast(1L)))
        diffMinutes < 24L * 60L && dayDiff <= 0L -> {
            val hours = number.format(diffMinutes / 60L)
            val minutes = diffMinutes % 60L
            if (minutes == 0L) stringResource(R.string.reminder_due_in_hours, hours)
            else stringResource(R.string.reminder_due_in_hours_minutes, hours, number.format(minutes))
        }
        dayDiff == 1L -> stringResource(R.string.pm_tomorrow)
        else -> stringResource(R.string.reminder_due_in_days, number.format(dayDiff.coerceAtLeast(1L)))
    }
}

private fun date(reminder: Reminder): LocalDate =
    Instant.ofEpochMilli(reminder.dueAt).atZone(ZoneId.systemDefault()).toLocalDate()

@Composable
private fun formattedDateOnly(reminder: Reminder): String {
    val locale = LocalConfiguration.current.locales[0]
    val date = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
            .withDecimalStyle(java.time.format.DecimalStyle.of(locale))
    }
    return Instant.ofEpochMilli(reminder.dueAt).atZone(ZoneId.systemDefault()).format(date)
}

@Composable
private fun formattedDue(reminder: Reminder, clock: DateTimeFormatter): String {
    val locale = LocalConfiguration.current.locales[0]
    val date = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
            .withDecimalStyle(java.time.format.DecimalStyle.of(locale))
    }
    val at = Instant.ofEpochMilli(reminder.dueAt).atZone(ZoneId.systemDefault())
    return "${at.format(date)} · ${at.format(clock)}"
}
