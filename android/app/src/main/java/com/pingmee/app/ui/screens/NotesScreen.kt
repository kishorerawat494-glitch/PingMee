package com.pingmee.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pingmee.app.R
import com.pingmee.app.feature.reminder.data.ReminderStore
import com.pingmee.app.feature.reminder.data.ReminderNoteLinks
import com.pingmee.app.ui.AppLocale
import com.pingmee.app.ui.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private sealed interface NotesState {
    data object Loading : NotesState
    data class Ready(val notes: List<NativeNote>) : NotesState
    data class Unavailable(val reason: UtilityError) : NotesState
}
private sealed interface NoteEditor {
    data object New : NoteEditor
    data class Existing(val note: NativeNote) : NoteEditor
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun NotesScreen(store: NativeUtilityStore?, back: () -> Unit) = key(store?.scope) {
    val repository = remember(store) { store?.let(::NotesRepository) }
    val jobs = rememberCoroutineScope()
    val writes = remember { Mutex() }
    var state by remember { mutableStateOf<NotesState>(NotesState.Loading) }
    var version by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var editor by remember { mutableStateOf<NoteEditor?>(null) }
    var deleting by remember { mutableStateOf<NativeNote?>(null) }
    var linking by remember { mutableStateOf<NativeNote?>(null) }
    var linkedTargets by remember { mutableStateOf<List<ReminderStore.Reminder>?>(null) }
    var committingLink by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    var savingNew by remember { mutableStateOf(false) }
    var busyIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var error by remember { mutableIntStateOf(0) }
    var utilityError by remember { mutableStateOf<UtilityError?>(null) }
    val context = LocalContext.current
    val locale = AppLocale.locale(context)

    LaunchedEffect(repository, version) {
        state = NotesState.Loading
        error = 0
        utilityError = null
        val active = repository ?: run {
            state = NotesState.Unavailable(UtilityError.ACCOUNT)
            return@LaunchedEffect
        }
        state = try {
            NotesState.Ready(withContext(Dispatchers.IO) { writes.withLock { active.list() } })
        } catch (e: CancellationException) { throw e }
        catch (e: UtilityException) { NotesState.Unavailable(e.kind) }
        catch (_: Exception) { NotesState.Unavailable(UtilityError.INVALID) }
    }
    LaunchedEffect(linking, store?.scope) {
        linkedTargets = null
        if (linking == null) return@LaunchedEffect
        val scope = store?.scope ?: return@LaunchedEffect
        linkedTargets = withContext(Dispatchers.IO) {
            try {
                ReminderStore(context, scope.owner, scope.binding).use { db ->
                    db.all().filter { it.state() == "pending" && it.due() > System.currentTimeMillis() }.take(50)
                }
            } catch (e: CancellationException) { throw e }
            catch (_: RuntimeException) { emptyList() }
        }
    }
    fun clearError() { error = 0; utilityError = null }
    fun submit(change: NoteChange, id: String? = null, completed: () -> Unit = {}) {
        val active = repository ?: return
        if (id == null && savingNew || id != null && id in busyIds) return
        if (id == null) savingNew = true else busyIds = busyIds + id
        clearError()
        jobs.launch {
            try {
                writes.withLock {
                    val notes = withContext(Dispatchers.IO) { active.change(change) }
                    state = NotesState.Ready(notes)
                    completed()
                }
            } catch (e: CancellationException) { throw e }
            catch (_: NoteConflict) { error = R.string.pm_notes_conflict }
            catch (_: InvalidNote) { error = R.string.pm_notes_invalid }
            catch (e: UtilityException) { utilityError = e.kind }
            catch (_: Exception) { error = R.string.pm_notes_write_failed }
            finally { if (id == null) savingNew = false else busyIds = busyIds - id }
        }
    }
    val ready = state as? NotesState.Ready
    val unavailable = state as? NotesState.Unavailable
    val errorText = utilityError?.let { utilityErrorText(it) } ?: if (error != 0) stringResource(error) else null
    val filtered = remember(ready?.notes, query, locale) {
        val needle = query.trim().lowercase(locale)
        ready?.notes.orEmpty().filter { needle.isEmpty() || it.text.lowercase(locale).contains(needle) }
            .sortedByDescending(NativeNote::pinned)
    }
    val working = savingNew || busyIds.isNotEmpty()
    Scaffold(containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            UtilityReviewHeader(R.string.pm_notes_module, R.drawable.pm_nav_notes, back) {
                if (ready != null) TextButton(onClick = { version++ }, enabled = !working) {
                    Text(stringResource(R.string.pm_refresh))
                }
            }
        }
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (state is NotesState.Loading || working) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            if (unavailable != null) item {
                Text(utilityErrorText(unavailable.reason))
                if (repository != null) TextButton(onClick = { version++ }) { Text(stringResource(R.string.pm_retry)) }
            }
            if (errorText != null && editor == null && deleting == null) item {
                Text(errorText, color = MaterialTheme.colorScheme.error)
            }
            if (ready != null) {
                item {
                    OutlinedTextField(value = query, onValueChange = { query = it.take(500) },
                        label = { Text(stringResource(R.string.pm_notes_search)) },
                        singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                if (filtered.isEmpty()) item {
                    Text(stringResource(if (query.isBlank()) R.string.pm_notes_empty else R.string.pm_notes_no_matches))
                }
                items(filtered, key = { it.id }) { note ->
                    val blocked = note.id in busyIds
                    UtilityReviewCard {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            val firstLine = note.text.lineSequence().first()
                            val rest = note.text.substring(firstLine.length).trimStart('\n', '\r')
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(firstLine, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontFamily = homeTitle)
                                if (note.pinned) Surface(shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer) {
                                    Text(stringResource(R.string.pm_notes_pinned), Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                }
                            }
                            if (rest.isNotEmpty()) Text(rest, style = MaterialTheme.typography.bodyMedium)
                            note.date?.let { Text(ReminderRepository.dateText(context, it), style = MaterialTheme.typography.bodySmall) }
                            FlowRow {
                                TextButton(onClick = { draft = note.text; clearError(); editor = NoteEditor.Existing(note) },
                                    enabled = !blocked) { Text(stringResource(R.string.pm_notes_edit)) }
                                TextButton(onClick = { submit(NoteChange.Pin(note), note.id) }, enabled = !blocked) {
                                    Text(stringResource(if (note.pinned) R.string.pm_notes_unpin else R.string.pm_notes_pin))
                                }
                                TextButton(onClick = { clearError(); linking = note }, enabled = !blocked) {
                                    Text(stringResource(R.string.pm_link_to_reminder))
                                }
                                TextButton(onClick = { clearError(); deleting = note }, enabled = !blocked) {
                                    Text(stringResource(R.string.pm_delete))
                                }
                            }
                        }
                    }
                }
                item {
                    Button(enabled = !working, modifier = Modifier.fillMaxWidth(), onClick = {
                        draft = ""; clearError(); editor = NoteEditor.New
                    }) { Text(stringResource(R.string.pm_notes_new)) }
                }
            }
        }
    }
    linking?.let { note ->
        val targets = linkedTargets
        AlertDialog(onDismissRequest = { if (!committingLink) linking = null },
            title = { Text(stringResource(R.string.pm_link_to_reminder)) },
            text = {
                when {
                    committingLink || targets == null -> LinearProgressIndicator()
                    targets.isEmpty() -> Text(stringResource(R.string.pm_no_reminders_to_link))
                    else -> LazyColumn(Modifier.heightIn(max = 360.dp)) {
                        items(targets, key = { it.id() }) { reminder ->
                            TextButton(enabled = !committingLink, onClick = {
                                val scope = store?.scope ?: return@TextButton
                                committingLink = true
                                jobs.launch {
                                    try {
                                        val ok = withContext(Dispatchers.IO) {
                                            ReminderNoteLinks.link(context, scope.owner, scope.binding, reminder.id(), reminder.rev(), note.id)
                                        }
                                        if (!ok) error = R.string.pm_notes_write_failed
                                        linking = null
                                    } finally { committingLink = false }
                                }
                            }) { Text(reminder.title()) }
                        }
                    }
                }
            },
            confirmButton = { TextButton(enabled = !committingLink, onClick = { linking = null }) {
                Text(stringResource(R.string.pm_cancel))
            } })
    }
    editor?.let { active ->
        val note = (active as? NoteEditor.Existing)?.note
        val submitting = if (note == null) savingNew else note.id in busyIds
        AlertDialog(onDismissRequest = { if (!submitting) editor = null },
            title = { Text(stringResource(if (note == null) R.string.pm_notes_new else R.string.pm_notes_edit)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = draft, onValueChange = { if (it.length <= NotesRepository.MAX_TEXT) draft = it },
                        label = { Text(stringResource(R.string.pm_notes_body)) }, enabled = !submitting, minLines = 3)
                    if (errorText != null) Text(errorText, color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                TextButton(enabled = !submitting && draft.isNotBlank() && draft.length <= NotesRepository.MAX_TEXT,
                    onClick = {
                        submit(if (note == null) NoteChange.Create(draft) else NoteChange.Edit(note, draft), note?.id) {
                            if (editor == active) editor = null
                        }
                    }) { Text(stringResource(R.string.pm_notes_save)) }
            },
            dismissButton = { TextButton(onClick = { editor = null }, enabled = !submitting) { Text(stringResource(R.string.pm_cancel)) } })
    }
    deleting?.let { note ->
        val submitting = note.id in busyIds
        AlertDialog(onDismissRequest = { if (!submitting) deleting = null },
            title = { Text(stringResource(R.string.pm_notes_delete_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.pm_notes_delete_body))
                    if (errorText != null) Text(errorText, color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                TextButton(enabled = !submitting, onClick = { submit(NoteChange.Delete(note), note.id) { deleting = null } }) {
                    Text(stringResource(R.string.pm_delete))
                }
            },
            dismissButton = { TextButton(onClick = { deleting = null }, enabled = !submitting) { Text(stringResource(R.string.pm_cancel)) } })
    }
}
