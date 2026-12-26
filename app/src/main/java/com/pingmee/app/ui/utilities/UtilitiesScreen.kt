package com.pingmee.app.ui.utilities

import android.content.ClipData
import com.pingmee.app.ui.theme.PageBackdrop
import com.pingmee.app.ui.theme.pingMeePageBackdrop
import com.pingmee.app.ui.theme.EmptyState

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalContext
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
import com.pingmee.app.data.PersonalSyncWorker
import com.pingmee.app.data.isRejected
import com.pingmee.app.data.QuickNote
import com.pingmee.app.data.QuickNoteDao
import com.pingmee.app.data.Reminder
import com.pingmee.app.ui.navigation.reminderClockFormatter
import com.pingmee.app.ui.navigation.resolveReminder24Hour
import com.pingmee.app.ui.theme.Glyph
import com.pingmee.app.ui.theme.CatalogIcon
import com.pingmee.app.ui.theme.PingMeeIcons
import com.pingmee.app.ui.theme.PingMeeChevron
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle
import java.time.format.FormatStyle
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private enum class UtilityEntry(
    val tag: String,
    val titleRes: Int,
    val hintRes: Int,
    val glyphName: String,
) {
    NOTES("util_menu_notes", R.string.pm_notes, R.string.util_notes_hint, "Notes"),
    TODO("util_menu_todo", R.string.pm_to_do_lists, R.string.util_lists_hint, "Tasks"),
    CALCULATOR("util_menu_calculator", R.string.util_tools, R.string.util_tools_hint, "Calculator"),
    EXPENSES("util_menu_expenses", R.string.ui_expenses, R.string.ui_budget, "Expenses"),
    HABITS("util_menu_habits", R.string.ui_habits, R.string.ui_streak, "Habit"),
    FOCUS("util_menu_focus", R.string.ui_focus, R.string.ui_recent_sessions, "Focus"),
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
    onHabits: () -> Unit = {},
    onFocus: () -> Unit = {},
    onExpenses: () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    val isDark = colors.background.luminance() < 0.5f
    Column(
        Modifier.fillMaxWidth().pingMeePageBackdrop(PageBackdrop.UTILITIES, colors.surface)
            .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.outlineVariant),
        ) {
            Column(
                Modifier.fillMaxWidth().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(bottom = 4.dp),
                ) {
                    Box(
                        Modifier
                            .size(40.dp)
                            .background(colors.primaryContainer, RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Glyph("Utilities", modifier = Modifier.size(20.dp), color = colors.primary)
                    }
                    Text(
                        stringResource(R.string.pm_utilities),
                        Modifier.semantics { heading() },
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface,
                    )
                }
                UtilityEntry.entries.forEach { entry ->
                    val (rowBg, badgeBg, iconInk) = when (entry) {
                        UtilityEntry.NOTES -> if (isDark) Triple(Color(0xFF231B35), Color(0xFF332550), Color(0xFFD7C2FF))
                        else Triple(Color(0xFFF6F1FE), Color(0xFFECE2FD), Color(0xFF5A33A8))
                        UtilityEntry.TODO -> if (isDark) Triple(Color(0xFF182A23), Color(0xFF223D32), Color(0xFF90DFB9))
                        else Triple(Color(0xFFEFFAF3), Color(0xFFDFF4E7), Color(0xFF1D6F4E))
                        UtilityEntry.CALCULATOR -> if (isDark) Triple(Color(0xFF1A2533), Color(0xFF24364B), Color(0xFFB4D4FF))
                        else Triple(Color(0xFFEEF5FD), Color(0xFFDCEBFA), Color(0xFF28578A))
                        UtilityEntry.EXPENSES -> if (isDark) Triple(Color(0xFF2D2316), Color(0xFF42321E), Color(0xFFFFD090))
                        else Triple(Color(0xFFFFF7E9), Color(0xFFFFEBD0), Color(0xFF8C5319))
                        UtilityEntry.HABITS -> if (isDark) Triple(Color(0xFF1E2B1A), Color(0xFF2A3E24), Color(0xFFB9DF9E))
                        else Triple(Color(0xFFF2F8EC), Color(0xFFE1F0D6), Color(0xFF3D6A2F))
                        UtilityEntry.FOCUS -> if (isDark) Triple(Color(0xFF2E1A22), Color(0xFF432531), Color(0xFFFFB4C5))
                        else Triple(Color(0xFFFDF0F3), Color(0xFFF9DFE6), Color(0xFF993A52))
                    }
                    Surface(
                        onClick = {
                            when (entry) {
                                UtilityEntry.NOTES -> onNotes(false)
                                UtilityEntry.TODO -> onNotes(true)
                                UtilityEntry.CALCULATOR -> onCalculator()
                                UtilityEntry.HABITS -> onHabits()
                                UtilityEntry.FOCUS -> onFocus()
                                UtilityEntry.EXPENSES -> onExpenses()
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag(entry.tag),
                        shape = RoundedCornerShape(16.dp),
                        color = rowBg,
                        border = BorderStroke(1.dp, iconInk.copy(alpha = if (isDark) 0.2f else 0.16f)),
                    ) {
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                Modifier
                                    .size(40.dp)
                                    .background(badgeBg, RoundedCornerShape(13.dp)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Glyph(
                                    entry.glyphName,
                                    modifier = Modifier.size(22.dp),
                                    color = iconInk,
                                )
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    stringResource(entry.titleRes),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.onSurface,
                                )
                                Text(
                                    stringResource(entry.hintRes),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                            PingMeeChevron()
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
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    val pending by remember(dao, owner) { dao.pendingSync(owner) }.collectAsStateWithLifecycle(emptyList())
    val byId = remember(pending) { pending.associateBy { it.noteId } }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var query by rememberSaveable(owner, checklistOnly, linkedReminderId) { mutableStateOf("") }
    var error by remember(owner) { mutableStateOf<String?>(null) }
    val locale = LocalConfiguration.current.locales[0]
    val numbers = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    val staleMessage = stringResource(R.string.util_stale)
    val failedMessage = stringResource(R.string.util_failed)

    fun mutate(operation: suspend () -> Unit) {
        error = null
        scope.launch {
            try {
                operation()
                PersonalSyncWorker.enqueue(context, owner)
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
    val rejectedDeletes = remember(pending, allNotes, owner, checklistOnly, linkedReminderId) {
        pending.filter { change ->
            change.owner == owner && change.isRejected && allNotes.none { it.id == change.noteId } &&
                (change.remote?.let(::isVisible) ?: (!checklistOnly && linkedReminderId == null))
        }
    }

    LazyColumn(
        modifier.fillMaxWidth().testTag("util_notes_screen"),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "notes_header") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                                    "${stringResource(R.string.pm_completed)} · ${numbers.format(totalChecked)}",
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
                                    numbers.format(notes.size),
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
                    leadingIcon = { CatalogIcon(PingMeeIcons.Search, null) },
                    trailingIcon = if (query.isNotEmpty()) {
                        {
                            val clearLabel = stringResource(R.string.util_clear)
                            IconButton(onClick = { query = "" }, modifier = Modifier.semantics { contentDescription = clearLabel }) {
                                CatalogIcon(PingMeeIcons.Close, null)
                            }
                        }
                    } else null,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    placeholder = { Text(stringResource(if (checklistOnly) R.string.util_search_lists else R.string.util_search)) },
                )
                error?.let {
                    Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error)
                }
            }
        }
        items(visibleConflicts, key = { "conflict_" + it.first.noteId }) { (change, local) ->
            ConflictCard(change, local) { cloud -> mutate { dao.resolveConflict(change, local, cloud) } }
        }
        items(rejectedDeletes, key = { "rejected_delete_" + it.noteId }) { change ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(change.remote?.title ?: stringResource(R.string.util_deleted), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.util_note_sync_rejected), color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = { mutate { dao.retryRejected(change) } }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.util_note_retry_sync))
                    }
                }
            }
        }
        if (loading) {
            item(key = "notes_loading") { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        } else if (matches.isEmpty() && visibleConflicts.isEmpty() && rejectedDeletes.isEmpty()) {
            item(key = "notes_empty") {
                EmptyState(if (checklistOnly) "Tasks" else "Notes",
                    when {
                        trimmedQuery.isNotEmpty() -> stringResource(R.string.util_none)
                        checklistOnly -> stringResource(R.string.util_empty_lists)
                        else -> stringResource(R.string.util_empty_notes)
                    },
                )
            }
        }
        items(matches.filter { byId[it.id]?.conflictStamp == null }, key = { it.id }) { note ->
            val change = byId[note.id]
            NoteCard(
                note, reminderTitles[note.reminderId], change != null,
                onEdit = { onEdit(note.id) },
                onRetry = change?.takeIf { it.isRejected }?.let { rejected ->
                    { mutate { dao.retryRejected(rejected) } }
                },
            ) { index -> mutate { dao.toggle(note, index) } }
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
private fun NoteCard(note: QuickNote, link: String?, pending: Boolean, onEdit: () -> Unit, onRetry: (() -> Unit)? = null, onToggle: (Int) -> Unit) {
    val displayTitle = note.title.ifBlank { stringResource(R.string.util_untitled) }
    val editLabel = stringResource(R.string.pm_edit)
    val locale = LocalConfiguration.current.locales[0]
    val numbers = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    val dateFormatter = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).withDecimalStyle(DecimalStyle.of(locale))
    }
    val colors = MaterialTheme.colorScheme
    val configuration = LocalConfiguration.current
    val narrowCard = configuration.screenWidthDp < 380 || configuration.fontScale >= 1.3f
    var expanded by rememberSaveable(note.id) { mutableStateOf(true) }
    val toggleLabel = stringResource(if (expanded) R.string.util_collapse else R.string.util_expand)
    val noteActions: @Composable () -> Unit = {
        if (note.checklist) {
            IconButton(
                onClick = { expanded = !expanded },
                modifier = Modifier.size(48.dp).semantics { contentDescription = toggleLabel },
            ) {
                CatalogIcon(
                    if (expanded) PingMeeIcons.Collapse else PingMeeIcons.Expand,
                    null, tint = colors.onSurfaceVariant,
                )
            }
        }
        IconButton(
            onClick = onEdit,
            modifier = Modifier
                .size(48.dp)
                .testTag("util_note_edit_${note.id}")
                .semantics { contentDescription = "$editLabel · $displayTitle" },
        ) {
            CatalogIcon(PingMeeIcons.Edit, null, Modifier.size(20.dp), colors.primary)
        }
    }
    Surface(
        Modifier.fillMaxWidth().testTag("util_note_card_${note.id}"),
        shape = RoundedCornerShape(20.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant),
        shadowElevation = 2.dp,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        displayTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (note.checklist) {
                        val lines = checklistLines(note)
                        val checked = checkedItems(note).count { it in lines.indices }
                        Text(
                            "${stringResource(R.string.pm_completed)} · ${numbers.format(checked)}/${numbers.format(lines.size)}",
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
                if (!narrowCard) noteActions()
            }
            if (narrowCard) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) { noteActions() }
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
                                .heightIn(min = 48.dp)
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
            if (link != null) {
                Surface(shape = RoundedCornerShape(8.dp), color = colors.secondaryContainer) {
                    Text(stringResource(R.string.util_linked) + " · $link", Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelMedium, color = colors.onSecondaryContainer)
                }
            }
            val date = Instant.ofEpochMilli(note.updatedAt).atZone(ZoneId.systemDefault()).format(dateFormatter)
            Text(if (pending && onRetry == null) "$date · " + stringResource(R.string.util_pending) else date,
                style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            if (onRetry != null) {
                Text(stringResource(R.string.util_note_sync_rejected), color = colors.error,
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                TextButton(onClick = onRetry, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.util_note_retry_sync))
                }
            }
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
    timeFormatMode: String = "12h",
    onCreateReminder: ((String) -> Unit)? = null,
    reminderEditorOpen: Boolean = false,
    createdReminderId: String? = null,
    onCreatedReminderConsumed: () -> Unit = {},
    onSaved: ((String) -> Unit)? = null,
    editingNoteId: String? = existing?.id,
    onDismiss: () -> Unit,
) {
    val untitled = stringResource(R.string.util_untitled)
    val id = rememberSaveable(owner, editingNoteId) { editingNoteId ?: UUID.randomUUID().toString() }
    var original by remember(id) { mutableStateOf(existing) }
    var initialStamp by rememberSaveable(id) { mutableStateOf(existing?.updatedAt ?: 0L) }
    val stale = (editingNoteId != null && existing == null) ||
        original != existing || initialStamp != (existing?.updatedAt ?: 0L)
    var title by rememberSaveable(id) { mutableStateOf(existing?.title.orEmpty()) }
    var content by rememberSaveable(id) { mutableStateOf(existing?.content.orEmpty()) }
    var checklist by rememberSaveable(id) { mutableStateOf(existing?.checklist ?: startChecklist) }
    var link by rememberSaveable(id) { mutableStateOf(existing?.reminderId ?: linkedReminder) }
    var saving by remember(id) { mutableStateOf(false) }
    var error by rememberSaveable(id) { mutableStateOf(false) }
    var confirmDelete by rememberSaveable(id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboard.current

    var newlyCreatedLink by rememberSaveable(id) { mutableStateOf<String?>(null) }
    var chooseLink by rememberSaveable(id) { mutableStateOf(false) }
    var linkQuery by rememberSaveable(id) { mutableStateOf("") }
    var splitTooLong by rememberSaveable(id) { mutableStateOf(false) }
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val dateFormatter = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).withDecimalStyle(DecimalStyle.of(locale))
    }
    val use24Hour = resolveReminder24Hour(context, timeFormatMode)
    val clock = remember(locale, use24Hour) { reminderClockFormatter(locale, use24Hour) }
    val availableReminders = remember(reminders, owner, link) {
        reminders.filter { it.owner == owner && (!it.done || it.id == link) }.sortedBy { it.dueAt }
    }
    val activeLink = link?.takeIf { targetId ->
        targetId == newlyCreatedLink || availableReminders.any { it.id == targetId }
    }
    val filteredReminders = remember(availableReminders, linkQuery, dateFormatter, clock) {
        val query = linkQuery.trim()
        availableReminders.map { reminder ->
            val due = Instant.ofEpochMilli(reminder.dueAt).atZone(ZoneId.systemDefault())
            reminder to "${due.format(dateFormatter)} · ${due.format(clock)}"
        }.filter { (reminder, due) ->
            query.isEmpty() || reminder.title.contains(query, ignoreCase = true) || due.contains(query, ignoreCase = true)
        }
    }

    val nonBlankLineCount = remember(content, checklist) {
        if (checklist) content.lineSequence().count { it.isNotBlank() } else 0
    }
    val contentCharCount = content.codePointLength()
    val numbers = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    val canSave = !saving && !stale && content.isNotBlank() && contentCharCount <= 500 &&
        (!checklist || (title.isNotBlank() && nonBlankLineCount in 1..100))
    fun reloadLatest() {
        val latest = existing ?: return
        original = latest
        initialStamp = latest.updatedAt
        title = latest.title
        content = latest.content
        checklist = latest.checklist
        link = latest.reminderId
        newlyCreatedLink = null
        chooseLink = false
        linkQuery = ""
        splitTooLong = false
        error = false
    }

    fun saveNote(reminderId: String?): QuickNote {
        val cleanContent = if (checklist) {
            content.lineSequence().map(String::trim).filter(String::isNotEmpty).joinToString("\n")
        } else content.trim()
        val baseline = original
        val checked = if (checklist && baseline?.checklist == true) {
            reorderedChecks(baseline.content, checkedItems(baseline), cleanContent)
        } else ""
        return QuickNote(
            id = id,
            title = title.trim().ifBlank { untitled },
            content = cleanContent,
            checklist = checklist,
            checkedItems = checked,
            reminderId = reminderId,
            updatedAt = System.currentTimeMillis(),
            owner = owner,
        )
    }

    fun splitToChecklist() {
        val lines = splitChecklistItems(content)
        splitTooLong = lines.size > 100
        if (!splitTooLong) {
            content = lines.joinToString("\n")
            checklist = true
        }
    }

    fun change(noteSaved: Boolean = false, operation: suspend () -> Unit) {
        saving = true
        error = false
        scope.launch {
            try {
                operation()
                PersonalSyncWorker.enqueue(context, owner)
                if (noteSaved && onSaved != null) onSaved(id) else onDismiss()
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: Exception) {
                error = true
            } finally {
                saving = false
            }
        }
    }

    LaunchedEffect(id, createdReminderId, reminderEditorOpen) {
        if (!reminderEditorOpen && createdReminderId != null) {
            newlyCreatedLink = createdReminderId
            link = createdReminderId
            chooseLink = false
            onCreatedReminderConsumed()
            if (canSave) {
                val note = saveNote(createdReminderId)
                change(noteSaved = true) { dao.saveDisplayed(note, original) }
            }
        }
    }
    if (reminderEditorOpen) return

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

    val colors = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        shape = RoundedCornerShape(24.dp),
        containerColor = colors.surface,
        title = {
            Text(
                stringResource(when {
                    checklist && existing != null -> R.string.ui_edit_checklist
                    checklist -> R.string.pm_add_checklist
                    existing != null -> R.string.util_edit_note
                    else -> R.string.pm_add_note
                }),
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
                                onClick = {
                                    if (editable && isList != checklist) {
                                        if (isList) splitToChecklist() else checklist = false
                                    }
                                },
                                enabled = editable,
                                shape = RoundedCornerShape(999.dp),
                                color = if (selected) colors.primary else Color.Transparent,
                                contentColor = if (selected) colors.onPrimary else colors.onPrimaryContainer,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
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
                    isError = checklist && title.isBlank(),
                    supportingText = if (checklist && title.isBlank()) {
                        { Text(stringResource(R.string.util_note_title_required)) }
                    } else null,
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
                    {
                        content = it
                        splitTooLong = false
                    },
                    label = { Text(if (checklist) stringResource(R.string.util_line) else stringResource(R.string.util_note)) },
                    supportingText = {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(stringResource(R.string.util_note_char_limit, numbers.format(contentCharCount)))
                            if (checklist) Text(stringResource(R.string.util_limit))
                        }
                    },
                    isError = contentCharCount > 500 || (checklist && nonBlankLineCount > 100),
                    enabled = editable,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = colors.surfaceContainerLow,
                        unfocusedContainerColor = colors.surfaceContainerLow,
                        unfocusedBorderColor = colors.outlineVariant,
                    ),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    minLines = 4,
                    modifier = Modifier.fillMaxWidth().testTag("util_note_editor_content"),
                )
                if (checklist && content.isNotBlank() && splitChecklistItems(content).size > nonBlankLineCount) {
                    TextButton(enabled = editable, onClick = ::splitToChecklist) {
                        Text(stringResource(R.string.util_split_checklist))
                    }
                }
                val linked = availableReminders.firstOrNull { it.id == activeLink }
                TextButton(onClick = { chooseLink = !chooseLink }, enabled = editable) {
                    Text(linked?.let { stringResource(R.string.util_linked) + " · ${it.title}" }
                        ?: stringResource(R.string.util_link))
                }
                if (chooseLink) {
                    if (onCreateReminder != null) {
                        OutlinedButton(
                            enabled = canSave,
                            onClick = { onCreateReminder(title.trim().ifBlank { untitled }) },
                        ) { Text(stringResource(R.string.util_create_link_reminder)) }
                    }
                    if (link != null) {
                        TextButton(
                            onClick = {
                                link = null
                                newlyCreatedLink = null
                                chooseLink = false
                            },
                            enabled = editable,
                        ) { Text(stringResource(R.string.util_unlink)) }
                    }
                    OutlinedTextField(
                        value = linkQuery,
                        onValueChange = { linkQuery = it },
                        enabled = editable,
                        singleLine = true,
                        label = { Text(stringResource(R.string.util_search_reminders)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (filteredReminders.isEmpty()) Text(stringResource(R.string.util_none))
                    filteredReminders.forEach { (reminder, due) ->
                        TextButton(
                            onClick = {
                                link = reminder.id
                                chooseLink = false
                            },
                            enabled = editable,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(reminder.title, style = MaterialTheme.typography.bodyLarge)
                                Text(due, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                            }
                        }
                    }
                }
                if (stale) {
                    Text(stringResource(R.string.util_stale), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.error)
                    TextButton(
                        onClick = {
                            scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("", listOf(title, content).filter(String::isNotBlank).joinToString("\n\n")))) }
                        },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("util_note_copy_draft"),
                    ) { Text(stringResource(R.string.util_note_copy_draft)) }
                    if (existing != null) TextButton(
                        onClick = ::reloadLatest,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("util_note_reload_latest"),
                    ) { Text(stringResource(R.string.util_note_reload_latest)) }
                }
                if (error) Text(stringResource(R.string.util_failed), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error)
                if (splitTooLong || (checklist && nonBlankLineCount > 100)) Text(stringResource(R.string.util_limit), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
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
                modifier = Modifier.heightIn(min = 48.dp).testTag("util_note_editor_save"),
                enabled = canSave,
                onClick = {
                    val note = saveNote(activeLink)
                    change(noteSaved = true) { dao.saveDisplayed(note, original) }
                },
            ) { Text(stringResource(R.string.pm_save)) }
        },
        dismissButton = {
            TextButton(
                modifier = Modifier.heightIn(min = 48.dp),
                enabled = !saving,
                onClick = onDismiss,
            ) { Text(stringResource(R.string.pm_cancel)) }
        },
    )
}
