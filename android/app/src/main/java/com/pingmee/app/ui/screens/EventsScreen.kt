package com.pingmee.app.ui.screens

import android.icu.text.RelativeDateTimeFormatter
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pingmee.app.R
import com.pingmee.app.ui.AppLocale
import com.pingmee.app.ui.NativeRoot
import com.pingmee.app.ui.data.AppData
import com.pingmee.app.ui.data.EventDefaults
import com.pingmee.app.ui.data.NativeTask
import com.pingmee.app.ui.data.ReminderRepository
import com.pingmee.app.ui.data.TaskEditor
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private enum class EventFilter(val label: Int, val kind: String? = null) {
    All(R.string.pm_events_all),
    Birthdays(R.string.pm_home_birthdays, "Birthday"),
    Anniversaries(R.string.pm_events_anniversaries, "Anniversary"),
    Other(R.string.pm_other, "Other"),
    Past(R.string.pm_events_past)
}

private data class EventRow(val task: NativeTask, val day: LocalDate, val daysAway: Long) {
    val past get() = task.status == "done" || daysAway < 0
    val birthday get() = task.eventType == "Birthday"
}

private data class EventTone(val background: Color, val badge: Color, val accent: Color, val icon: Int)


internal fun newEventEditor(kind: String): TaskEditor = TaskEditor(
    day = LocalDate.now().plusDays(1), time = LocalTime.of(9, 0),
    repeat = EventDefaults.repeatFor(kind), eventType = kind, alarm = false
)

private fun eventTone(kind: String?, dark: Boolean): EventTone {
    val (bg, badge, accent, icon) = when (kind) {
        "Birthday" -> EventTone(Color(0xFFEFDEFA), Color(0xFFE7CFF7), Color(0xFF7036A6), R.drawable.pm_summary_birthdays)
        "Anniversary" -> EventTone(Color(0xFFF8E4F4), Color(0xFFF1D4EB), Color(0xFF963E79), R.drawable.pm_events_rings)
        "Other" -> EventTone(Color(0xFFFBE9ED), Color(0xFFF7D8E1), Color(0xFFA44256), R.drawable.pm_events_other)
        else -> EventTone(Color(0xFFE7EDFC), Color(0xFFD7E2FA), Color(0xFF3D5F9E), R.drawable.pm_summary_events)
    }
    if (!dark) return EventTone(bg, badge, accent, icon)
    return when (kind) {
        "Birthday" -> EventTone(Color(0xFF39284A), Color(0xFF513462), Color(0xFFECCBFF), icon)
        "Anniversary" -> EventTone(Color(0xFF43283F), Color(0xFF5F3657), Color(0xFFFFC4EA), icon)
        "Other" -> EventTone(Color(0xFF482B36), Color(0xFF633545), Color(0xFFFFC2CA), icon)
        else -> EventTone(Color(0xFF27344F), Color(0xFF344767), Color(0xFFC9D9FF), icon)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EventsScreen(data: AppData?, dark: Boolean, model: NativeRoot.Model) {
    val palette = pingMeePalette(dark)
    val context = LocalContext.current
    val config = LocalConfiguration.current
    val locale = remember(context, config) { AppLocale.locale(context) }
    val localized = remember(context, config) { AppLocale.context(context) }
    val num = remember(locale) { java.text.NumberFormat.getIntegerInstance(locale) }
    val relative = remember(locale) { RelativeDateTimeFormatter.getInstance(locale) }
    var filter by rememberSaveable { mutableStateOf(EventFilter.All) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(60_000L - now % 60_000L)
        }
    }
    val eventZones = remember(data?.tasks) {
        data?.tasks.orEmpty().asSequence().filter { it.eventType.isNotEmpty() }.map { it.zone }.toSet()
    }
    val todayByZone = remember(eventZones, now) {
        eventZones.associateWith { Instant.ofEpochMilli(now).atZone(it).toLocalDate() }
    }
    val rows = remember(data?.tasks, todayByZone) {
        data?.tasks.orEmpty().asSequence().filter { it.eventType.isNotEmpty() }.map { task ->
            val date = Instant.ofEpochMilli(task.due).atZone(task.zone).toLocalDate()
                .plusDays(task.advanceDays.toLong())
            EventRow(task, date, ChronoUnit.DAYS.between(todayByZone.getValue(task.zone), date))
        }.sortedWith(compareBy<EventRow>({ it.day }, { it.task.due }, { it.task.id })).toList()
    }
    val upcoming = remember(rows) { rows.filterNot { it.past } }
    val visible = remember(rows, upcoming, filter) {
        if (filter == EventFilter.Past) rows.filter { it.past }.asReversed()
        else upcoming.filter { filter.kind == null || filter.kind == it.task.eventType }
    }
    val birthdays = remember(visible) { visible.filter { it.birthday } }
    val otherEvents = remember(visible) { visible.filterNot { it.birthday } }
    val counts = remember(upcoming) { upcoming.groupingBy { it.task.eventType }.eachCount() }
    val actions by model.busyActions.collectAsStateWithLifecycle()
    val syncing by model.refreshing.collectAsStateWithLifecycle()
    fun busy(id: Long) = actions.any { it.group == "task" && it.id == id.toString() }
    var marked by remember(data?.scope) { mutableStateOf<NativeTask?>(null) }

    PullToRefreshBox(isRefreshing = syncing, onRefresh = model::sync, modifier = Modifier.fillMaxSize()
        .background(Brush.verticalGradient(listOf(palette.top, palette.bottom)))
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                PingMeeBrandHeader(data, dark, model, palette)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.pm_events_birthdays_and_events), Modifier.weight(1f),
                        fontFamily = homeTitle, fontSize = 27.sp, lineHeight = 34.sp, color = palette.ink
                    )
                    Surface(shape = RoundedCornerShape(14.dp), color = palette.lilac) {
                        Icon(painterResource(R.drawable.pm_nav_events_approved), null,
                            Modifier.padding(10.dp).size(22.dp), tint = palette.violet)
                    }
                }
            }
            item {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    EventFilter.entries.forEach { option ->
                        FilterChip(
                            selected = filter == option, onClick = { filter = option },
                            label = { Text(stringResource(option.label)) },
                            shape = RoundedCornerShape(20.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = palette.paper, labelColor = palette.quiet,
                                selectedContainerColor = palette.violet,
                                selectedLabelColor = if (dark) Color(0xFF271234) else Color.White
                            )
                        )
                    }
                }
            }
            if (data == null) item { LinearProgressIndicator(Modifier.fillMaxWidth(), color = palette.violet) }
            else {
                item {
                    val tiles = listOf(
                        Triple(R.string.pm_upcoming, upcoming.size, null),
                        Triple(R.string.pm_home_birthdays, counts["Birthday"] ?: 0, "Birthday"),
                        Triple(R.string.pm_events_anniversaries, counts["Anniversary"] ?: 0, "Anniversary"),
                        Triple(R.string.pm_events_other_label, counts["Other"] ?: 0, "Other")
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        tiles.chunked(2).forEach { pair ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                pair.forEach { (label, count, kind) ->
                                    EventMetric(label, num.format(count), eventTone(kind, dark), palette, Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
                if (filter == EventFilter.All || filter == EventFilter.Birthdays || filter == EventFilter.Past) {
                    item {
                        EventSectionTitle(R.string.pm_home_birthdays,
                            if (filter == EventFilter.Past) null else R.string.pm_events_yearly_default, palette)
                    }
                    if (birthdays.isEmpty()) item {
                        EventEmpty(if (filter == EventFilter.Past) R.string.pm_events_no_past_birthdays
                            else R.string.pm_events_no_birthdays, R.drawable.pm_summary_birthdays, palette)
                    }
                    items(birthdays, key = { it.task.id }) { row ->
                        EventCard(row, dark, palette, localized, locale, relative, busy(row.task.id),
                            { model.beginEditor(TaskEditor(row.task)) }, { marked = row.task })
                    }
                }
                if (filter != EventFilter.Birthdays) {
                    item {
                        val heading = when (filter) {
                            EventFilter.Anniversaries -> R.string.pm_events_anniversaries
                            EventFilter.Other -> R.string.pm_events_other_label
                            else -> R.string.pm_events
                        }
                        EventSectionTitle(heading, if (filter == EventFilter.Past) null else R.string.pm_events_once_default, palette)
                    }
                    if (otherEvents.isEmpty()) item {
                        EventEmpty(if (filter == EventFilter.Past) R.string.pm_no_past_events else R.string.pm_no_events,
                            R.drawable.pm_summary_events, palette)
                    }
                    items(otherEvents, key = { it.task.id }) { row ->
                        EventCard(row, dark, palette, localized, locale, relative, busy(row.task.id),
                            { model.beginEditor(TaskEditor(row.task)) }, { marked = row.task })
                    }
                }
            }
            item {
                Button(
                    onClick = { model.beginEditor(newEventEditor(filter.kind ?: "Birthday")) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = RoundedCornerShape(15.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = palette.violet,
                        contentColor = if (dark) Color(0xFF271234) else Color.White)
                ) {
                    Icon(Icons.Default.Add, null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.pm_events_add_birthday_or_event), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
    marked?.let { row ->
        AlertDialog(
            onDismissRequest = { marked = null },
            title = { Text(stringResource(R.string.pm_delete_event)) },
            text = { Text(row.title) },
            confirmButton = { TextButton(onClick = { marked = null; model.taskAction(row, "delete") },
                enabled = !busy(row.id)) { Text(stringResource(R.string.pm_delete)) } },
            dismissButton = { TextButton(onClick = { marked = null }) { Text(stringResource(R.string.pm_keep)) } }
        )
    }
}

@Composable private fun EventMetric(label: Int, value: String, tone: EventTone, palette: HomePalette, modifier: Modifier) {
    Surface(modifier, shape = RoundedCornerShape(15.dp), color = tone.background) {
        Row(Modifier.heightIn(min = 62.dp).padding(10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = RoundedCornerShape(10.dp), color = tone.badge) {
                Icon(painterResource(tone.icon), null, Modifier.padding(8.dp).size(18.dp), tint = tone.accent)
            }
            Column(Modifier.weight(1f)) {
                Text(value, color = palette.ink, fontFamily = homeTitle, fontSize = 20.sp, lineHeight = 22.sp)
                Text(stringResource(label), color = palette.ink, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable private fun EventSectionTitle(label: Int, subtitle: Int?, palette: HomePalette) {
    Row(Modifier.fillMaxWidth().padding(top = 5.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(label), Modifier.weight(1.25f), color = palette.ink,
            fontFamily = homeTitle, style = MaterialTheme.typography.titleMedium)
        if (subtitle != null) Text(stringResource(subtitle), Modifier.weight(1f), color = palette.quiet,
            textAlign = TextAlign.End, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable private fun EventEmpty(label: Int, icon: Int, palette: HomePalette) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(15.dp), color = palette.paper) {
        Row(Modifier.fillMaxWidth().padding(15.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(icon), null, Modifier.size(20.dp), tint = palette.violet)
            Text(stringResource(label), color = palette.quiet, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable private fun EventCard(
    row: EventRow, dark: Boolean, palette: HomePalette, context: android.content.Context, locale: Locale,
    relative: RelativeDateTimeFormatter, busy: Boolean, edit: () -> Unit, delete: () -> Unit
) {
    val task = row.task
    val tone = eventTone(task.eventType, dark)
    val formatDay = remember(locale) { DateTimeFormatter.ofPattern("d", locale).withDecimalStyle(java.time.format.DecimalStyle.of(locale)) }
    val formatMonth = remember(locale) { DateTimeFormatter.ofPattern("MMM", locale) }
    val countdown = when {
        row.past -> stringResource(R.string.pm_events_past)
        row.daysAway == 0L -> stringResource(R.string.pm_today)
        row.daysAway == 1L -> stringResource(R.string.pm_planner_tomorrow)
        else -> relative.format(row.daysAway.toDouble(), RelativeDateTimeFormatter.Direction.NEXT,
            RelativeDateTimeFormatter.RelativeUnit.DAYS)
    }
    Card(
        onClick = edit, enabled = task.status != "done" && !busy, modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(15.dp), colors = CardDefaults.cardColors(containerColor = palette.paper,
            disabledContainerColor = palette.paper), elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(Modifier.padding(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = RoundedCornerShape(10.dp), color = tone.badge) {
                    Column(Modifier.widthIn(min = 44.dp).padding(horizontal = 5.dp, vertical = 5.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(formatDay.format(row.day), color = tone.accent, fontFamily = homeTitle, fontSize = 17.sp, lineHeight = 20.sp)
                        Text(formatMonth.format(row.day), color = tone.accent, style = MaterialTheme.typography.labelSmall)
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(task.title, color = palette.ink, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                    val date = ReminderRepository.dateText(context, row.day)
                    val time = ReminderRepository.timeText(context, Instant.ofEpochMilli(task.due).atZone(task.zone).toLocalTime())
                    Text(listOf(date, time, localizedOption(task.repeat)).joinToString(" · "),
                        color = palette.quiet, style = MaterialTheme.typography.labelSmall)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Surface(shape = RoundedCornerShape(16.dp), color = tone.badge) {
                        Text(countdown, Modifier.widthIn(max = 90.dp).padding(horizontal = 8.dp, vertical = 5.dp),
                            color = tone.accent, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall)
                    }
                    if (task.status != "done") {
                        var open by remember(task.id) { mutableStateOf(false) }
                        Box {
                            IconButton(onClick = { open = true }, enabled = !busy) {
                                Icon(Icons.Default.MoreVert, stringResource(R.string.pm_events_actions), tint = palette.quiet)
                            }
                            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                                DropdownMenuItem(text = { Text(stringResource(R.string.pm_edit_event)) },
                                    onClick = { open = false; edit() })
                                DropdownMenuItem(text = { Text(stringResource(R.string.pm_delete)) },
                                    onClick = { open = false; delete() })
                            }
                        }
                    }
                }
            }

            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 6.dp), color = tone.accent)
        }
    }
}
