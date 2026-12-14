package com.pingmee.app.ui.tasks

import com.pingmee.app.R
import com.pingmee.app.ui.reminderLabel
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.pingmee.app.data.Reminder
import com.pingmee.app.ui.auth.ReminderLanguagePicker
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReminderEditor(
    existing: Reminder?,
    owner: String,
    languageTag: String,
    initialCategory: String = "Personal",
    initialDay: java.time.LocalDate? = null,
    onDismiss: () -> Unit,
    onSave: suspend (Reminder) -> Unit,
) {
    val zone = existing?.zone?.let(ZoneId::of) ?: ZoneId.systemDefault()
    val id = rememberSaveable { existing?.id ?: UUID.randomUUID().toString() }
    val initial = existing?.let { Instant.ofEpochMilli(it.dueAt).atZone(zone).toLocalDateTime() }
        ?: LocalDateTime.now(zone).plusHours(1).withSecond(0).withNano(0).let { next ->
            if (initialDay != null && initialDay > next.toLocalDate()) initialDay.atTime(next.toLocalTime()) else next
        }
    var dueValue by rememberSaveable { mutableStateOf(initial.toString()) }
    val due = LocalDateTime.parse(dueValue)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var title by rememberSaveable { mutableStateOf(existing?.title.orEmpty()) }
    var notes by rememberSaveable { mutableStateOf(existing?.notes.orEmpty()) }
    var announcement by rememberSaveable {
        mutableStateOf(existing?.takeIf { it.announcementText != it.title }?.announcementText.orEmpty())
    }
    var spokenLanguage by rememberSaveable { mutableStateOf(existing?.languageTag?.ifBlank { languageTag } ?: languageTag) }
    val revision = rememberSaveable { existing?.revision ?: 1L }
    var category by rememberSaveable { mutableStateOf(existing?.category ?: initialCategory) }
    var priority by rememberSaveable { mutableStateOf(existing?.priority ?: "Normal") }
    var repeat by rememberSaveable { mutableStateOf(existing?.repeatRule ?: if (category in listOf("Birthday", "Anniversary")) "Yearly" else "Once") }
    var formError by rememberSaveable { mutableStateOf<String?>(null) }
    val stale = existing != null && existing.revision != revision
    var saving by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(when {
            existing != null -> reminderLabel("Edit reminder")
            category in listOf("Birthday", "Anniversary", "Event") -> "+ ${reminderLabel(category)}"
            else -> reminderLabel("Add task")
        }) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val editable = !saving && !stale
                val dateText = due.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(context.resources.configuration.locales[0]))
                val timeText = due.format(DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a", context.resources.configuration.locales[0]))
                val chooseDateLabel = stringResource(R.string.fam_date)
                val chooseTimeLabel = stringResource(R.string.fam_time)
                if (saving) LinearProgressIndicator(Modifier.fillMaxWidth())
                OutlinedTextField(
                    value = title, onValueChange = { input ->
                        if (input.length <= 120 && input.none { Character.isISOControl(it) }) title = input
                    },
                    enabled = editable,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                    singleLine = true, label = { Text(reminderLabel("Title")) }, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedButton(
                    onClick = {
                        DatePickerDialog(context, { _, year, month, day ->
                            dueValue = java.time.LocalDate.of(year, month + 1, day).atTime(due.toLocalTime()).toString()
                        }, due.year, due.monthValue - 1, due.dayOfMonth).show()
                    },
                    enabled = editable,
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = "$chooseDateLabel · $dateText" },
                ) {
                    Text(dateText)
                }
                OutlinedButton(
                    onClick = {
                        TimePickerDialog(context, { _, hour, minute ->
                            dueValue = due.toLocalDate().atTime(hour, minute).toString()
                        }, due.hour, due.minute, DateFormat.is24HourFormat(context)).show()
                    },
                    enabled = editable,
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = "$chooseTimeLabel · $timeText" },
                ) {
                    Text(timeText)
                }
                val offsets = zone.rules.getValidOffsets(due)
                val offset = if (existing != null && due == initial) {
                    zone.rules.getOffset(Instant.ofEpochMilli(existing.dueAt))
                } else offsets.firstOrNull()
                Text(
                    if (offsets.size > 1) "${zone.id} (UTC$offset)" else zone.id,
                    style = MaterialTheme.typography.labelMedium,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Choice("Category", category, listOf("Personal", "Work", "Event", "Birthday", "Anniversary"), editable) {
                        category = it
                        if (it == "Birthday" || it == "Anniversary") repeat = "Yearly"
                        else if (existing == null) repeat = "Once"
                    }
                    Choice("Priority", priority, listOf("Low", "Normal", "High", "Urgent", "Important"), editable) { priority = it }
                }
                Choice("Repeat", repeat, listOf("Once", "Daily", "Weekly", "Monthly", "Yearly"), editable) { repeat = it }
                OutlinedTextField(
                    value = notes, onValueChange = { notes = it.take(1000) },
                    enabled = editable,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    label = { Text(reminderLabel("Notes (optional)")) }, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = announcement, onValueChange = { input ->
                        if (input.codePointCount(0, input.length) <= 240 && input.none { Character.isISOControl(it) }) {
                            announcement = input
                        }
                    },
                    enabled = editable,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    label = { Text(reminderLabel("Spoken announcement (optional)")) },
                    supportingText = { Text(stringResource(R.string.announcement_uses_title_when_blank, announcement.codePointCount(0, announcement.length))) },
                    modifier = Modifier.fillMaxWidth(),
                )
                ReminderLanguagePicker(spokenLanguage, { spokenLanguage = it }, enabled = editable)
                if (stale) Text(
                    stringResource(R.string.reminder_changed_reopen_save),
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    color = MaterialTheme.colorScheme.error,
                )
                formError?.let {
                    Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !saving && !stale && title.isNotBlank(), onClick = {
                val unchangedTime = existing != null && due == initial
                val offsets = zone.rules.getValidOffsets(due)
                val at = if (existing != null && unchangedTime) existing.dueAt else offsets.firstOrNull()?.let {
                    due.toInstant(it).toEpochMilli()
                }
                if (at == null || at <= System.currentTimeMillis()) {
                    formError = if (at == null) context.getString(R.string.error_time_skipped_dst)
                    else context.getString(R.string.error_choose_future_time)
                    return@TextButton
                }
                val reminder = Reminder(
                    id = id,
                    title = title.trim(),
                    dueAt = at,
                    anchorAt = if (existing != null && unchangedTime && existing.repeatRule == repeat) existing.anchorAt else at,
                    zone = zone.id,
                    category = category,
                    priority = priority,
                    repeatRule = repeat,
                    notes = notes.trim(),
                    announcementText = announcement.trim().ifBlank { title.trim() },
                    languageTag = spokenLanguage,
                    revision = revision,
                    owner = owner,
                )
                saving = true
                formError = null
                scope.launch {
                    try {
                        onSave(reminder)
                    } catch (failure: CancellationException) {
                        throw failure
                    } catch (_: Exception) {
                        formError = context.getString(R.string.error_save_reminder)
                    } finally {
                        saving = false
                    }
                }
            }) { Text(reminderLabel(if (saving) "Saving…" else "Save")) }
        },
        dismissButton = { TextButton(enabled = !saving, onClick = onDismiss) { Text(reminderLabel("Cancel")) } },
    )
}

@Composable
private fun Choice(label: String, selected: String, values: List<String>, enabled: Boolean = true, onSelect: (String) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    androidx.compose.foundation.layout.Box {
        OutlinedButton(onClick = { expanded = true }, enabled = enabled) { Text("${reminderLabel(label)} · ${reminderLabel(selected)}") }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            values.forEach { value ->
                DropdownMenuItem(text = { Text(reminderLabel(value)) }, onClick = {
                    expanded = false
                    onSelect(value)
                })
            }
        }
    }
}
