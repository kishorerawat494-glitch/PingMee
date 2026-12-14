package com.pingmee.app.ui.utilities

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pingmee.app.R
import com.pingmee.app.data.NoteSync
import com.pingmee.app.data.QuickNote
import com.pingmee.app.data.QuickNoteDao
import com.pingmee.app.data.Reminder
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
    val badge: String?,
) {
    NOTES("util_menu_notes", R.string.pm_notes, R.string.util_notes_hint, null, null, null),
    TODO("util_menu_todo", R.string.pm_to_do_lists, R.string.util_lists_hint, null, null, null),
    CALCULATOR("util_menu_calculator", R.string.util_tools, R.string.util_tools_hint, null, null, null),
    FAMILY_TRANSFER("util_menu_family_transfer", null, null, "Family Task Transfer", "Hand off tasks to family members with notes", "⇄"),
    HABITS("util_menu_habits", null, null, "Habit Tracker", "Track daily habits and build streaks", "✓"),
    FOCUS("util_menu_focus", null, null, "Focus / Pomodoro", "Timed focus sessions with break presets", "⏱"),
    EXPENSES("util_menu_expenses", null, null, "Expenses Manager", "Track monthly spending, budgets & categories", "₹"),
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
                            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = colors.primaryContainer,
                                contentColor = colors.onPrimaryContainer,
                            ) {
                                Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                                    when (entry) {
                                        UtilityEntry.NOTES -> Icon(Icons.Default.Edit, null, modifier = Modifier.size(20.dp))
                                        UtilityEntry.TODO -> Icon(Icons.Default.Check, null, modifier = Modifier.size(20.dp))
                                        UtilityEntry.CALCULATOR -> Text("±", style = MaterialTheme.typography.titleLarge)
                                        else -> Text(entry.badge ?: "•", style = MaterialTheme.typography.titleMedium)
                                    }
                                }
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    entry.titleRes?.let { stringResource(it) } ?: entry.customTitle.orEmpty(),
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    entry.hintRes?.let { stringResource(it) } ?: entry.customHint.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = colors.onSurfaceVariant,
                            )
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
            Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text(
                        stringResource(if (checklistOnly) R.string.pm_to_do_lists else R.string.pm_notes) + " · ${notes.size}",
                        style = MaterialTheme.typography.titleLarge,
                    )
                    if (checklistOnly) {
                        Text(stringResource(R.string.pm_completed) + " · $totalChecked")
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
                focusedContainerColor = MaterialTheme.colorScheme.surface,
                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
            ),
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = if (query.isNotEmpty()) {
                {
                    IconButton(onClick = { query = "" }) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.pm_cancel))
                    }
                }
            } else null,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            label = { Text(stringResource(R.string.util_search)) },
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
    Surface(
        Modifier.fillMaxWidth().testTag("util_note_card_${note.id}"),
        shape = RoundedCornerShape(18.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colors.primaryContainer,
                    contentColor = colors.onPrimaryContainer,
                ) {
                    Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                        Icon(
                            if (note.checklist) Icons.Default.Check else Icons.Default.Edit,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Text(displayTitle, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                TextButton(
                    onClick = onEdit,
                    modifier = Modifier
                        .testTag("util_note_edit_${note.id}")
                        .semantics { contentDescription = "$editLabel · $displayTitle" },
                ) { Text(editLabel) }
            }
            if (note.checklist) {
                val lines = checklistLines(note)
                val checked = checkedItems(note).filterTo(mutableSetOf()) { it in lines.indices }
                Text(
                    stringResource(R.string.pm_completed) + " · ${checked.size}/${lines.size}",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
                LinearProgressIndicator(
                    progress = { if (lines.isEmpty()) 0f else (checked.size.toFloat() / lines.size).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(999.dp)),
                    trackColor = colors.primaryContainer,
                )
                lines.forEachIndexed { index, line ->
                    val done = index in checked
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("util_checklist_item_${note.id}_$index")
                            .toggleable(done, role = Role.Checkbox) { onToggle(index) },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Checkbox(checked = done, onCheckedChange = null)
                        Text(line, textDecoration = if (done) TextDecoration.LineThrough else null)
                    }
                }
            } else {
                Text(note.content, style = MaterialTheme.typography.bodyMedium)
            }
            if (link != null) Text(stringResource(R.string.util_linked) + " · $link", style = MaterialTheme.typography.labelMedium)
            val date = Instant.ofEpochMilli(note.updatedAt).atZone(ZoneId.systemDefault()).format(dateFormatter)
            Text(if (pending) "$date · " + stringResource(R.string.util_pending) else date, style = MaterialTheme.typography.bodySmall)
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
                        FilterChip(
                            selected = !checklist,
                            onClick = { checklist = false },
                            label = { Text(stringResource(R.string.util_note)) },
                            enabled = editable,
                            shape = RoundedCornerShape(999.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = Color.Transparent,
                                labelColor = colors.onPrimaryContainer,
                                selectedContainerColor = colors.primary,
                                selectedLabelColor = colors.onPrimary,
                            ),
                            border = null,
                            modifier = Modifier.weight(1f).testTag("util_editor_mode_note"),
                        )
                        FilterChip(
                            selected = checklist,
                            onClick = { checklist = true },
                            label = { Text(stringResource(R.string.util_checklist)) },
                            enabled = editable,
                            shape = RoundedCornerShape(999.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = Color.Transparent,
                                labelColor = colors.onPrimaryContainer,
                                selectedContainerColor = colors.primary,
                                selectedLabelColor = colors.onPrimary,
                            ),
                            border = null,
                            modifier = Modifier.weight(1f).testTag("util_editor_mode_checklist"),
                        )
                    }
                }
                OutlinedTextField(
                    title,
                    { title = it.takeCodePoints(120) },
                    label = { Text(if (checklist) stringResource(R.string.util_list_name) else stringResource(R.string.util_title)) },
                    singleLine = true,
                    enabled = editable,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = colors.outlineVariant),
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
                    colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = colors.outlineVariant),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth().testTag("util_note_editor_content"),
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
            Button(
                modifier = Modifier.testTag("util_note_editor_save"),
                shape = RoundedCornerShape(999.dp),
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
            ) { Text(stringResource(R.string.pm_save)) }
        },
        dismissButton = {
            OutlinedButton(enabled = !saving, shape = RoundedCornerShape(999.dp), onClick = onDismiss) { Text(stringResource(R.string.pm_cancel)) }
        },
    )
}
