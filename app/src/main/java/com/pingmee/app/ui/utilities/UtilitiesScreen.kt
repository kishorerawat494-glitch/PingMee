package com.pingmee.app.ui.utilities

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pingmee.app.R
import com.pingmee.app.data.NoteSync
import com.pingmee.app.data.QuickNote
import com.pingmee.app.data.QuickNoteDao
import com.pingmee.app.data.Reminder
import com.pingmee.app.ui.theme.Glyph
import com.pingmee.app.ui.theme.PingMeeChevron
import com.pingmee.app.ui.theme.PingMeeGradientPillButton
import com.pingmee.app.ui.theme.PingMeeSoftPillButton
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private enum class UtilityEntry(
    val tag: String,
    val titleRes: Int?,
    val hintRes: Int?,
    val customTitle: String?,
    val customHint: String?,
    val glyphName: String,
) {
    NOTES("util_menu_notes", R.string.pm_notes, R.string.util_notes_hint, null, null, "Notes"),
    TODO("util_menu_todo", R.string.pm_to_do_lists, R.string.util_lists_hint, null, null, "Tasks"),
    CALCULATOR("util_menu_calculator", R.string.util_tools, R.string.util_tools_hint, null, null, "Calculator"),
    FAMILY_TRANSFER("util_menu_family_transfer", null, null, "Family Task Transfer", "Hand off tasks to family members with notes", "Family"),
    HABITS("util_menu_habits", null, null, "Habit Tracker", "Track daily habits and build streaks", "Habit"),
    FOCUS("util_menu_focus", null, null, "Focus / Pomodoro", "Timed focus sessions with break presets", "Focus"),
    EXPENSES("util_menu_expenses", null, null, "Expenses Manager", "Track monthly spending, budgets & categories", "Expenses"),
}

@Composable
private fun ChevronRightGlyph(color: Color, modifier: Modifier = Modifier.size(18.dp)) {
    Canvas(modifier) {
        val sw = size.width * 0.11f
        drawLine(color, Offset(size.width * 0.35f, size.height * 0.22f), Offset(size.width * 0.68f, size.height * 0.5f), sw, StrokeCap.Round)
        drawLine(color, Offset(size.width * 0.68f, size.height * 0.5f), Offset(size.width * 0.35f, size.height * 0.78f), sw, StrokeCap.Round)
    }
}

@Composable
private fun SearchGlyph(color: Color, modifier: Modifier = Modifier.size(20.dp)) {
    Canvas(modifier) {
        val sw = size.width * 0.09f
        val r = size.width * 0.28f
        val c = Offset(size.width * 0.42f, size.height * 0.42f)
        drawCircle(color, r, c, style = Stroke(sw))
        drawLine(color, Offset(c.x + r * 0.72f, c.y + r * 0.72f), Offset(size.width * 0.84f, size.height * 0.84f), sw, StrokeCap.Round)
    }
}

@Composable
private fun CloseGlyph(color: Color, modifier: Modifier = Modifier.size(18.dp)) {
    Canvas(modifier) {
        val sw = size.width * 0.1f
        drawLine(color, Offset(size.width * 0.25f, size.height * 0.25f), Offset(size.width * 0.75f, size.height * 0.75f), sw, StrokeCap.Round)
        drawLine(color, Offset(size.width * 0.75f, size.height * 0.25f), Offset(size.width * 0.25f, size.height * 0.75f), sw, StrokeCap.Round)
    }
}

@Composable
private fun ChecklistHeroArt(modifier: Modifier = Modifier.size(64.dp)) {
    val colors = MaterialTheme.colorScheme
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        // Clipboard body
        drawRoundRect(
            color = colors.secondary,
            topLeft = Offset(w * 0.14f, h * 0.14f),
            size = Size(w * 0.58f, h * 0.76f),
            cornerRadius = CornerRadius(w * 0.12f),
        )
        drawRoundRect(
            color = colors.surface,
            topLeft = Offset(w * 0.20f, h * 0.22f),
            size = Size(w * 0.46f, h * 0.62f),
            cornerRadius = CornerRadius(w * 0.08f),
        )
        // Top clip
        drawRoundRect(
            color = colors.tertiaryContainer,
            topLeft = Offset(w * 0.31f, h * 0.08f),
            size = Size(w * 0.24f, h * 0.12f),
            cornerRadius = CornerRadius(w * 0.05f),
        )
        // Checklist rows inside
        val rows = listOf(0.35f, 0.52f, 0.69f)
        rows.forEachIndexed { idx, y ->
            drawRoundRect(
                color = if (idx == 0) colors.secondary else colors.outlineVariant,
                topLeft = Offset(w * 0.26f, h * y),
                size = Size(w * 0.10f, h * 0.10f),
                cornerRadius = CornerRadius(w * 0.03f),
                style = if (idx == 0) androidx.compose.ui.graphics.drawscope.Fill else Stroke(w * 0.03f),
            )
            drawLine(
                color = colors.primary.copy(alpha = 0.45f),
                start = Offset(w * 0.41f, h * (y + 0.05f)),
                end = Offset(w * 0.59f, h * (y + 0.05f)),
                strokeWidth = w * 0.045f,
                cap = StrokeCap.Round,
            )
        }
        // Angled pencil on right
        val pencil = Path().apply {
            moveTo(w * 0.84f, h * 0.48f)
            lineTo(w * 0.92f, h * 0.56f)
            lineTo(w * 0.68f, h * 0.86f)
            lineTo(w * 0.60f, h * 0.78f)
            close()
        }
        drawPath(pencil, colors.primary)
    }
}

private fun String.codePointLength(): Int = codePointCount(0, length)

private fun String.takeCodePoints(maxCodePoints: Int): String {
    if (codePointLength() <= maxCodePoints) return this
    return substring(0, offsetByCodePoints(0, maxCodePoints))
}

@Composable
fun UtilitiesMenu(
    onNotes: (Boolean) -> Unit,
    onCalculator: () -> Unit,
    onFamilyTransfer: () -> Unit = {},
    onHabits: () -> Unit = {},
    onFocus: () -> Unit = {},
    onExpenses: () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.outlineVariant),
        ) {
            Column(Modifier.fillMaxWidth()) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .background(colors.primary)
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                ) {
                    Text(
                        stringResource(R.string.pm_utilities),
                        Modifier.semantics { heading() },
                        style = MaterialTheme.typography.headlineSmall,
                        color = colors.onPrimary,
                    )
                }
                UtilityEntry.entries.forEachIndexed { index, entry ->
                    if (index > 0) HorizontalDivider(color = colors.outlineVariant)
                    Surface(
                        onClick = {
                            when (entry) {
                                UtilityEntry.NOTES -> onNotes(false)
                                UtilityEntry.TODO -> onNotes(true)
                                UtilityEntry.CALCULATOR -> onCalculator()
                                UtilityEntry.FAMILY_TRANSFER -> onFamilyTransfer()
                                UtilityEntry.HABITS -> onHabits()
                                UtilityEntry.FOCUS -> onFocus()
                                UtilityEntry.EXPENSES -> onExpenses()
                            }
                        },
                        modifier = Modifier.testTag(entry.tag),
                        color = colors.surface,
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            Glyph(
                                entry.glyphName,
                                modifier = Modifier.size(24.dp),
                                color = colors.primary,
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    entry.titleRes?.let { stringResource(it) } ?: entry.customTitle.orEmpty(),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    entry.hintRes?.let { stringResource(it) } ?: entry.customHint.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                            ChevronRightGlyph(color = colors.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun NotesScreen(
    dao: QuickNoteDao,
    owner: String,
    allNotes: List<QuickNote>,
    reminders: List<Reminder>,
    checklistOnly: Boolean,
    linkedReminderId: String?,
    onShowAll: () -> Unit,
    onEdit: (String) -> Unit,
    loading: Boolean = false,
) {
    val pending by remember(dao, owner) { dao.pendingSync(owner) }.collectAsStateWithLifecycle(emptyList())
    val byId = remember(pending) { pending.associateBy { it.noteId } }
    val scope = rememberCoroutineScope()
    var query by rememberSaveable(owner, checklistOnly, linkedReminderId) { mutableStateOf("") }
    var error by remember(owner) { mutableStateOf<String?>(null) }
    val staleMessage = stringResource(R.string.util_stale)
    val failedMessage = stringResource(R.string.util_failed)

    fun mutate(operation: suspend () -> Unit) {
        error = null
        scope.launch {
            try {
                operation()
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: IllegalStateException) {
                error = staleMessage
            } catch (_: Exception) {
                error = failedMessage
            }
        }
    }

    fun isVisible(note: QuickNote): Boolean = note.owner == owner && if (linkedReminderId != null) {
        note.reminderId == linkedReminderId
    } else note.checklist == checklistOnly

    val notes = remember(allNotes, owner, checklistOnly, linkedReminderId) {
        allNotes.filter(::isVisible)
    }
    val trimmedQuery = query.trim()
    val matches = remember(notes, trimmedQuery) {
        if (trimmedQuery.isEmpty()) notes
        else notes.filter { it.title.contains(trimmedQuery, true) || it.content.contains(trimmedQuery, true) }
    }
    val visibleConflicts = remember(pending, allNotes, owner, checklistOnly, linkedReminderId) {
        pending.mapNotNull { change ->
            if (change.owner != owner || change.conflictStamp == null) return@mapNotNull null
            val local = allNotes.firstOrNull { it.id == change.noteId }
            val reference = local ?: change.remote ?: return@mapNotNull null
            if (isVisible(reference)) change to local else null
        }
    }
    val reminderTitles = remember(reminders) { reminders.associate { it.id to it.title } }

    Column(
        Modifier.fillMaxWidth().testTag("util_notes_screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (linkedReminderId != null) {
            val linked = remember(reminders, linkedReminderId) { reminders.find { it.id == linkedReminderId } }
            linked?.let {
                Text(it.title, style = MaterialTheme.typography.titleMedium)
                if (it.notes.isNotBlank()) Text(it.notes)
            }
            TextButton(onClick = onShowAll) { Text(stringResource(R.string.util_all)) }
        } else {
            val totalChecked = remember(notes) {
                notes.sumOf { note ->
                    val lineCount = checklistLines(note).size
                    checkedItems(note).count { it in 0 until lineCount }
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        stringResource(if (checklistOnly) R.string.pm_to_do_lists else R.string.pm_notes),
                        Modifier.semantics { heading() },
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    if (checklistOnly) {
                        Text(
                            "Keep track with checklists · $totalChecked ${stringResource(R.string.pm_completed).lowercase()}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                }
                if (checklistOnly) {
                    ChecklistHeroArt()
                } else {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Text(
                            "${notes.size}",
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
        OutlinedTextField(
            query,
            { query = it },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("util_notes_search"),
            shape = RoundedCornerShape(999.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                focusedBorderColor = MaterialTheme.colorScheme.secondary,
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
            ),
            leadingIcon = { SearchGlyph(color = MaterialTheme.colorScheme.secondary) },
            trailingIcon = if (query.isNotEmpty()) {
                {
                    IconButton(onClick = { query = "" }) {
                        CloseGlyph(color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else null,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            placeholder = { Text(if (checklistOnly) "Search lists..." else stringResource(R.string.util_search)) },
        )
        error?.let {
            Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error)
        }
        for ((change, local) in visibleConflicts) {
            key(change.noteId, change.conflictStamp) {
                ConflictCard(change, local) { cloud -> mutate { dao.resolveConflict(change, local, cloud) } }
            }
        }
        if (loading) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        } else if (matches.isEmpty() && visibleConflicts.isEmpty()) {
            Text(
                when {
                    trimmedQuery.isNotEmpty() -> stringResource(R.string.util_none)
                    checklistOnly -> stringResource(R.string.util_empty_lists)
                    else -> stringResource(R.string.util_empty_notes)
                },
            )
        }
        for (note in matches) {
            key(note.id) {
                val change = byId[note.id]
                if (change?.conflictStamp == null) {
                    NoteCard(note, reminderTitles[note.reminderId], change != null, onEdit = { onEdit(note.id) }) { index ->
                        mutate { dao.toggle(note, index) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConflictCard(change: NoteSync, local: QuickNote?, choose: (Boolean) -> Unit) {
    Card(Modifier.fillMaxWidth().testTag("util_conflict_card_${change.noteId}")) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.util_conflict), style = MaterialTheme.typography.titleMedium)
            for ((label, version) in listOf(stringResource(R.string.util_local) to local, stringResource(R.string.util_cloud) to change.remote)) {
                HorizontalDivider()
                Text(label, style = MaterialTheme.typography.labelLarge)
                if (version == null) {
                    Text(stringResource(R.string.util_deleted))
                } else {
                    Text(version.title)
                    if (version.checklist) {
                        val lines = checklistLines(version)
                        val checked = checkedItems(version)
                        lines.forEachIndexed { i, text ->
                            Text(text, textDecoration = if (i in checked) TextDecoration.LineThrough else null)
                        }
                    } else {
                        Text(version.content)
                    }
                }
            }
            Row {
                TextButton(onClick = { choose(false) }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.util_keep_local)) }
                TextButton(onClick = { choose(true) }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.util_keep_cloud)) }
            }
        }
    }
}

@Composable
private fun NoteCard(note: QuickNote, link: String?, pending: Boolean, onEdit: () -> Unit, onToggle: (Int) -> Unit) {
    val displayTitle = note.title.ifBlank { stringResource(R.string.util_untitled) }
    val editLabel = stringResource(R.string.pm_edit)
    val dateFormatter = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM) }
    val colors = MaterialTheme.colorScheme
    var expanded by rememberSaveable(note.id) { mutableStateOf(true) }
    Surface(
        Modifier.fillMaxWidth().testTag("util_note_card_${note.id}"),
        shape = RoundedCornerShape(20.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant),
        shadowElevation = 2.dp,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colors.primaryContainer,
                    contentColor = colors.secondary,
                ) {
                    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                        Glyph(
                            if (note.checklist) "Tasks" else "Notes",
                            modifier = Modifier.size(24.dp),
                            color = colors.secondary,
                        )
                    }
                }
                Box(
                    Modifier
                        .width(1.dp)
                        .height(36.dp)
                        .background(colors.outlineVariant),
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        displayTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (note.checklist) {
                        val lines = checklistLines(note)
                        val checked = checkedItems(note).count { it in lines.indices }
                        Text(
                            "$checked of ${lines.size} done",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.secondary,
                        )
                    } else if (note.content.isNotBlank()) {
                        Text(
                            note.content,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (note.checklist) {
                    IconButton(onClick = { expanded = !expanded }, modifier = Modifier.size(36.dp)) {
                        Glyph(
                            "Back",
                            modifier = Modifier
                                .size(16.dp)
                                .graphicsLayer { rotationZ = if (expanded) 90f else -90f },
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
                TextButton(
                    onClick = onEdit,
                    modifier = Modifier
                        .testTag("util_note_edit_${note.id}")
                        .semantics { contentDescription = "$editLabel · $displayTitle" },
                ) {
                    if (note.checklist) {
                        Text(editLabel, style = MaterialTheme.typography.labelLarge)
                    } else {
                        PingMeeChevron()
                    }
                }
            }
            if (note.checklist) {
                val lines = checklistLines(note)
                val checked = checkedItems(note).filterTo(mutableSetOf()) { it in lines.indices }
                LinearProgressIndicator(
                    progress = { if (lines.isEmpty()) 0f else (checked.size.toFloat() / lines.size).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(999.dp)),
                    color = colors.secondary,
                    trackColor = colors.primaryContainer,
                )
                if (expanded) {
                    lines.forEachIndexed { index, line ->
                        val done = index in checked
                        if (index > 0) {
                            HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.6f))
                        }
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 42.dp)
                                .testTag("util_checklist_item_${note.id}_$index")
                                .toggleable(done, role = Role.Checkbox) { onToggle(index) },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (done) colors.secondary else Color.Transparent)
                                    .border(1.5.dp, if (done) colors.secondary else colors.outlineVariant, RoundedCornerShape(6.dp)),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (done) Glyph("Check", modifier = Modifier.size(14.dp), color = colors.onSecondary)
                            }
                            Text(
                                line,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (done) colors.onSurfaceVariant else colors.onSurface,
                                textDecoration = if (done) TextDecoration.LineThrough else null,
                            )
                        }
                    }
                }
            }
            if (link != null) Text(stringResource(R.string.util_linked) + " · $link", style = MaterialTheme.typography.labelMedium, color = colors.secondary)
            val date = Instant.ofEpochMilli(note.updatedAt).atZone(ZoneId.systemDefault()).format(dateFormatter)
            Text(if (pending) "$date · " + stringResource(R.string.util_pending) else date, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
        }
    }
}

private fun checklistLines(note: QuickNote): List<String> =
    if (note.content.isBlank()) emptyList() else note.content.lines()

fun checkedItems(note: QuickNote): Set<Int> =
    note.checkedItems.split(',').mapNotNull(String::toIntOrNull).filter { it >= 0 }.toSet()

@Composable
fun NoteEditor(
    existing: QuickNote?,
    reminders: List<Reminder>,
    linkedReminder: String?,
    owner: String,
    dao: QuickNoteDao,
    startChecklist: Boolean = false,
    onDismiss: () -> Unit,
) {
    val untitled = stringResource(R.string.util_untitled)
    val id = rememberSaveable(owner, existing?.id) { existing?.id ?: UUID.randomUUID().toString() }
    val original = remember(id) { existing }
    val initialStamp = rememberSaveable(id) { existing?.updatedAt ?: 0L }
    val stale = original != existing || initialStamp != (existing?.updatedAt ?: 0L)
    var title by rememberSaveable(id) { mutableStateOf(existing?.title.orEmpty()) }
    var content by rememberSaveable(id) { mutableStateOf(existing?.content.orEmpty()) }
    var checklist by rememberSaveable(id) { mutableStateOf(existing?.checklist ?: startChecklist) }
    var link by rememberSaveable(id) { mutableStateOf(existing?.reminderId ?: linkedReminder) }
    var saving by remember(id) { mutableStateOf(false) }
    var error by rememberSaveable(id) { mutableStateOf(false) }
    var confirmDelete by rememberSaveable(id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val availableReminders = remember(reminders, link) {
        reminders.filter { !it.done || it.id == link }
    }
    val activeLink = remember(reminders, link) {
        link?.takeIf { targetId -> reminders.any { it.id == targetId } }
    }

    fun change(operation: suspend () -> Unit) {
        saving = true
        error = false
        scope.launch {
            try {
                operation()
                onDismiss()
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: Exception) {
                error = true
            } finally {
                saving = false
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { if (!saving) confirmDelete = false },
            title = { Text(stringResource(R.string.util_confirm)) },
            confirmButton = {
                TextButton(
                    modifier = Modifier.testTag("util_note_editor_confirm_delete"),
                    enabled = !saving && !stale && original != null,
                    onClick = { original?.let { change { dao.deleteDisplayed(it) } } },
                ) { Text(stringResource(R.string.pm_delete)) }
            },
            dismissButton = {
                TextButton(enabled = !saving, onClick = { confirmDelete = false }) { Text(stringResource(R.string.util_keep)) }
            },
            text = { if (stale || error) Text(stringResource(R.string.util_stale)) },
        )
        return
    }

    val nonBlankLineCount = remember(content, checklist) {
        if (checklist) content.lineSequence().count { it.isNotBlank() } else 0
    }
    val contentCharCount = content.codePointLength()

    val colors = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        shape = RoundedCornerShape(24.dp),
        containerColor = colors.surface,
        title = {
            Text(
                if (existing == null) stringResource(R.string.pm_add_note) else stringResource(R.string.util_edit_note),
                style = MaterialTheme.typography.headlineSmall,
            )
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val editable = !saving && !stale
                if (saving) LinearProgressIndicator(Modifier.fillMaxWidth())
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = colors.primaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(Modifier.fillMaxWidth().padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(false to R.string.util_note, true to R.string.util_checklist).forEach { (isList, labelRes) ->
                            val selected = checklist == isList
                            Surface(
                                selected = selected,
                                onClick = { if (editable) checklist = isList },
                                enabled = editable,
                                shape = RoundedCornerShape(999.dp),
                                color = if (selected) colors.primary else Color.Transparent,
                                contentColor = if (selected) colors.onPrimary else colors.onPrimaryContainer,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 42.dp)
                                    .testTag(if (isList) "util_editor_mode_checklist" else "util_editor_mode_note"),
                            ) {
                                Row(
                                    Modifier.padding(horizontal = 10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Glyph(
                                        if (isList) "Tasks" else "Notes",
                                        modifier = Modifier.size(16.dp),
                                        color = if (selected) colors.onPrimary else colors.onPrimaryContainer,
                                    )
                                    Text(
                                        stringResource(labelRes),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    )
                                }
                            }
                        }
                    }
                }
                OutlinedTextField(
                    title,
                    { title = it.takeCodePoints(120) },
                    label = { Text(if (checklist) stringResource(R.string.util_list_name) else stringResource(R.string.util_title)) },
                    singleLine = true,
                    enabled = editable,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = colors.surfaceContainerLow,
                        unfocusedContainerColor = colors.surfaceContainerLow,
                        unfocusedBorderColor = colors.outlineVariant,
                    ),
                    trailingIcon = {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = colors.primaryContainer,
                            modifier = Modifier.padding(end = 6.dp).size(32.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Glyph(
                                    if (checklist) "Tasks" else "Notes",
                                    modifier = Modifier.size(18.dp),
                                    color = colors.secondary,
                                )
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth().testTag("util_note_editor_title"),
                )
                OutlinedTextField(
                    content,
                    { content = it.takeCodePoints(500) },
                    label = { Text(if (checklist) stringResource(R.string.util_line) else stringResource(R.string.util_note)) },
                    supportingText = { Text(stringResource(R.string.util_char_count, contentCharCount)) },
                    enabled = editable,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = colors.surfaceContainerLow,
                        unfocusedContainerColor = colors.surfaceContainerLow,
                        unfocusedBorderColor = colors.outlineVariant,
                    ),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    minLines = 4,
                    modifier = Modifier.fillMaxWidth().imePadding().testTag("util_note_editor_content"),
                )
                if (availableReminders.isNotEmpty()) {
                    var chooseLink by rememberSaveable(id) { mutableStateOf(false) }
                    val linked = availableReminders.firstOrNull { it.id == activeLink }
                    TextButton(onClick = { chooseLink = !chooseLink }, enabled = editable) {
                        Text(linked?.let { stringResource(R.string.util_linked) + " · ${it.title}" } ?: stringResource(R.string.util_link))
                    }
                    if (chooseLink) {
                        TextButton(
                            onClick = {
                                link = null
                                chooseLink = false
                            },
                            enabled = editable,
                        ) { Text(stringResource(R.string.util_unlink)) }
                        availableReminders.forEach { reminder ->
                            TextButton(
                                onClick = {
                                    link = reminder.id
                                    chooseLink = false
                                },
                                enabled = editable,
                            ) { Text(reminder.title) }
                        }
                    }
                }
                if (stale) Text(stringResource(R.string.util_stale), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error)
                if (error) Text(stringResource(R.string.util_failed), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error)
                if (checklist && nonBlankLineCount > 100) Text(stringResource(R.string.util_limit), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                if (existing != null) {
                    TextButton(
                        modifier = Modifier.testTag("util_note_editor_delete"),
                        enabled = !stale && !saving,
                        onClick = { confirmDelete = true },
                    ) { Text(stringResource(R.string.pm_delete)) }
                }
            }
        },
        confirmButton = {
            PingMeeGradientPillButton(
                text = stringResource(R.string.pm_save),
                modifier = Modifier.testTag("util_note_editor_save"),
                enabled = !saving && !stale && content.isNotBlank() &&
                    (!checklist || (title.isNotBlank() && nonBlankLineCount in 1..100)),
                onClick = {
                    val cleanContent = if (checklist) {
                        content.lineSequence()
                            .map { it.replace("\r", "").trim() }
                            .filter(String::isNotEmpty)
                            .joinToString("\n")
                    } else content.trim()
                    val checked = if (checklist && original?.checklist == true) {
                        reorderedChecks(original.content, checkedItems(original), cleanContent)
                    } else ""
                    val note = QuickNote(
                        id = id,
                        title = title.trim().ifBlank { untitled },
                        content = cleanContent,
                        checklist = checklist,
                        checkedItems = checked,
                        reminderId = activeLink,
                        updatedAt = System.currentTimeMillis(),
                        owner = owner,
                    )
                    change { dao.saveDisplayed(note, original) }
                },
            )
        },
        dismissButton = {
            PingMeeSoftPillButton(
                text = stringResource(R.string.pm_cancel),
                enabled = !saving,
                outlined = true,
                onClick = onDismiss,
            )
        },
    )
}
