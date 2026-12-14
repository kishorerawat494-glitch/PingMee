package com.pingmee.app.ui.utilities

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pingmee.app.data.NoteSync
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.pingmee.app.R
import androidx.compose.ui.unit.dp
import com.pingmee.app.data.QuickNote
import com.pingmee.app.data.QuickNoteDao
import com.pingmee.app.data.Reminder
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun UtilitiesMenu(onNotes: (Boolean) -> Unit, onCalculator: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.pm_utilities), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
        for (name in listOf("Quick Notes", "To-do", "Calculator & converters")) {
            Surface(
                onClick = {
                    if (name == "Calculator & converters") onCalculator() else onNotes(name == "To-do")
                },
                shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Surface(shape = RoundedCornerShape(15.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                            when (name) {
                                "Quick Notes" -> Icon(Icons.Default.Edit, null)
                                "To-do" -> Icon(Icons.Default.Check, null)
                                else -> Text("±", style = MaterialTheme.typography.headlineSmall)
                            }
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(when (name) { "Quick Notes" -> R.string.pm_notes; "To-do" -> R.string.pm_to_do_lists; else -> R.string.util_tools }), style = MaterialTheme.typography.titleMedium)
                        Text(when (name) {
                            "Quick Notes" -> stringResource(R.string.util_notes_hint)
                            "To-do" -> stringResource(R.string.util_lists_hint)
                            else -> stringResource(R.string.util_tools_hint)
                        }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
    val changed = stringResource(R.string.util_stale)
    fun mutate(operation: suspend () -> Unit) {
        error = null
        scope.launch {
            try {
                operation()
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: Exception) {
                error = changed
            }
        }
    }
    fun visible(note: QuickNote): Boolean = note.owner == owner && if (linkedReminderId != null) {
        note.reminderId == linkedReminderId
    } else note.checklist == checklistOnly
    val notes = allNotes.filter(::visible)
    val matches = notes.filter { it.title.contains(query.trim(), true) || it.content.contains(query.trim(), true) }
    val reminderTitles = remember(reminders) { reminders.associate { it.id to it.title } }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (linkedReminderId != null) {
            val linked = reminders.find { it.id == linkedReminderId }
            linked?.let {
                Text(it.title, style = MaterialTheme.typography.titleMedium)
                if (it.notes.isNotBlank()) Text(it.notes)
            }
            TextButton(onClick = onShowAll) { Text(stringResource(R.string.util_all)) }
        } else {
            Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text(
                        stringResource(if (checklistOnly) R.string.pm_to_do_lists else R.string.pm_notes) + " · ${notes.size}",
                        style = MaterialTheme.typography.titleLarge,
                    )
                    if (checklistOnly) Text(stringResource(R.string.pm_completed) + " · ${notes.sumOf { checkedItems(it).size }}")
                }
            }
        }
        OutlinedTextField(
            query, { query = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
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
        for (change in pending) {
            if (change.owner != owner || change.conflictStamp == null) continue
            val local = allNotes.firstOrNull { it.id == change.noteId }
            val item = local ?: change.remote ?: continue
            if (visible(item)) key(change.noteId, change.conflictStamp) {
                ConflictCard(change, local) { cloud -> mutate { dao.resolveConflict(change, local, cloud) } }
            }
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        else if (matches.isEmpty()) Text(when {
            query.isNotBlank() -> stringResource(R.string.util_none)
            checklistOnly -> stringResource(R.string.util_empty_lists)
            else -> stringResource(R.string.util_empty_notes)
        })
        for (note in matches) key(note.id) {
            val change = byId[note.id]
            if (change?.conflictStamp == null) {
                NoteCard(note, reminderTitles[note.reminderId], change != null, onEdit = { onEdit(note.id) }) { index ->
                    mutate { dao.toggle(note, index) }
                }
            }
        }
    }
}

@Composable
private fun ConflictCard(change: NoteSync, local: QuickNote?, choose: (Boolean) -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.util_conflict), style = MaterialTheme.typography.titleMedium)
            for ((label, version) in listOf(stringResource(R.string.util_local) to local, stringResource(R.string.util_cloud) to change.remote)) {
                HorizontalDivider()
                Text(label, style = MaterialTheme.typography.labelLarge)
                if (version == null) Text(stringResource(R.string.util_deleted)) else {
                    Text(version.title)
                    if (version.checklist) {
                        val checked = checkedItems(version)
                        version.content.lines().forEachIndexed { i, text ->
                            Text(text, textDecoration = if (i in checked) TextDecoration.LineThrough else null)
                        }
                    } else Text(version.content)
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
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(displayTitle, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                TextButton(
                    onClick = onEdit,
                    modifier = Modifier.semantics { contentDescription = "$editLabel · $displayTitle" },
                ) { Text(editLabel) }
            }
            if (note.checklist) {
                val checked = checkedItems(note)
                val lines = note.content.lines()
                Text(stringResource(R.string.pm_completed) + " · ${checked.size}/${lines.size}", style = MaterialTheme.typography.bodySmall)
                LinearProgressIndicator(
                    progress = { if (lines.isEmpty()) 0f else (checked.size.toFloat() / lines.size).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
                lines.forEachIndexed { index, line ->
                    val done = index in checked
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(done, role = Role.Checkbox) { onToggle(index) },
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Checkbox(checked = done, onCheckedChange = null)
                        Text(line, textDecoration = if (done) TextDecoration.LineThrough else null)
                    }
                }
            } else {
                Text(note.content, style = MaterialTheme.typography.bodyMedium)
            }
            if (link != null) Text(stringResource(R.string.util_linked) + " · $link", style = MaterialTheme.typography.labelMedium)
            val date = Instant.ofEpochMilli(note.updatedAt).atZone(ZoneId.systemDefault())
                .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
            Text(if (pending) "$date · " + stringResource(R.string.util_pending) else date, style = MaterialTheme.typography.bodySmall)
        }
    }
}

fun checkedItems(note: QuickNote): Set<Int> =
    note.checkedItems.split(',').mapNotNull(String::toIntOrNull).toSet()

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
    var title by rememberSaveable { mutableStateOf(existing?.title.orEmpty()) }
    var content by rememberSaveable { mutableStateOf(existing?.content.orEmpty()) }
    var checklist by rememberSaveable { mutableStateOf(existing?.checklist ?: startChecklist) }
    var link by rememberSaveable { mutableStateOf(existing?.reminderId ?: linkedReminder) }
    var saving by remember { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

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
                TextButton(enabled = !saving && !stale && original != null, onClick = {
                    original?.let { change { dao.deleteDisplayed(it) } }
                }) { Text(stringResource(R.string.pm_delete)) }
            },
            dismissButton = {
                TextButton(enabled = !saving, onClick = { confirmDelete = false }) { Text(stringResource(R.string.util_keep)) }
            },
            text = { if (stale || error) Text(stringResource(R.string.util_stale)) },
        )
        return
    }
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(if (existing == null) stringResource(R.string.pm_add_note) else stringResource(R.string.util_edit_note)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val editable = !saving && !stale
                if (saving) LinearProgressIndicator(Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!checklist, { checklist = false }, { Text(stringResource(R.string.util_note)) }, enabled = editable)
                    FilterChip(checklist, { checklist = true }, { Text(stringResource(R.string.util_checklist)) }, enabled = editable)
                }
                OutlinedTextField(
                    title, { title = it.take(120) }, label = { Text(if (checklist) stringResource(R.string.util_list_name) else stringResource(R.string.util_title)) }, singleLine = true,
                    enabled = editable,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    content, { content = it.take(500) },
                    label = { Text(if (checklist) stringResource(R.string.util_line) else stringResource(R.string.util_note)) },
                    supportingText = { Text(stringResource(R.string.util_char_count, content.length)) },
                    enabled = editable,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (reminders.isNotEmpty()) {
                    var chooseLink by rememberSaveable { mutableStateOf(false) }
                    val linked = reminders.firstOrNull { it.id == link }
                    TextButton(onClick = { chooseLink = !chooseLink }, enabled = editable) {
                        Text(linked?.let { stringResource(R.string.util_linked) + " · ${it.title}" } ?: stringResource(R.string.util_link))
                    }
                    if (chooseLink) {
                            TextButton(onClick = {
                                link = null
                                chooseLink = false
                            }, enabled = editable) { Text(stringResource(R.string.util_unlink)) }
                        reminders.forEach { reminder ->
                                TextButton(onClick = {
                                    link = reminder.id
                                    chooseLink = false
                                }, enabled = editable) { Text(reminder.title) }
                        }
                    }
                }
                if (stale) Text(stringResource(R.string.util_stale), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error)
                if (error) Text(stringResource(R.string.util_failed), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error)
                if (checklist && content.lineSequence().count { it.isNotBlank() } > 100) Text(stringResource(R.string.util_limit), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                if (existing != null) TextButton(enabled = !stale && !saving, onClick = { confirmDelete = true }) { Text(stringResource(R.string.pm_delete)) }
            }
        },
        confirmButton = {
            TextButton(enabled = !saving && !stale && content.isNotBlank() &&
                (!checklist || (title.isNotBlank() && content.lineSequence().count { it.isNotBlank() } <= 100)), onClick = {
                val cleanContent = if (checklist) {
                    content.lineSequence().map(String::trim).filter(String::isNotEmpty).joinToString("\n")
                } else content.trim()
                val checked = if (checklist && original?.checklist == true) {
                    reorderedChecks(original.content, checkedItems(original), cleanContent)
                } else ""
                val note = QuickNote(id, title.trim().ifBlank { untitled }, cleanContent, checklist, checked, link, System.currentTimeMillis(), owner)
                change { dao.saveDisplayed(note, original) }
            }) { Text(stringResource(R.string.pm_save)) }
        },
        dismissButton = { TextButton(enabled = !saving, onClick = onDismiss) { Text(stringResource(R.string.pm_cancel)) } },
    )
}
