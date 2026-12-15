package com.pingmee.app.ui.tasks

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.pingmee.app.R
import com.pingmee.app.data.Reminder
import com.pingmee.app.ui.auth.ReminderLanguagePicker
import com.pingmee.app.ui.reminderLabel
import com.pingmee.app.ui.theme.Glyph
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val ALL_CATEGORIES = listOf(
    "Personal", "Work", "Health", "Fitness", "Study",
    "Bills", "Event", "Birthday", "Anniversary", "Other",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReminderEditor(
    existing: Reminder?,
    owner: String,
    languageTag: String,
    initialCategory: String = "Personal",
    initialDay: LocalDate? = null,
    onDismiss: () -> Unit,
    onSave: suspend (Reminder) -> Unit,
) {
    val deviceZone = ZoneId.systemDefault()
    val zone = existing?.zone?.let(ZoneId::of) ?: deviceZone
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

    val colors = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        shape = RoundedCornerShape(24.dp),
        containerColor = colors.surface,
        title = {
            Text(
                when {
                    existing != null -> reminderLabel("Edit reminder")
                    category in listOf("Birthday", "Anniversary", "Event") -> "+ ${reminderLabel(category)}"
                    else -> reminderLabel("Add task")
                },
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val editable = !saving && !stale
                val locale = context.resources.configuration.locales[0]
                val dateText = due.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
                val timeText = due.format(DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a", locale))
                val chooseDateLabel = stringResource(R.string.fam_date)
                val chooseTimeLabel = stringResource(R.string.fam_time)

                if (saving) LinearProgressIndicator(Modifier.fillMaxWidth())

                OutlinedTextField(
                    value = title,
                    onValueChange = { input ->
                        if (input.codePointCount(0, input.length) <= 120 && input.none { Character.isISOControl(it) }) {
                            title = input
                        }
                    },
                    enabled = editable,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = colors.outlineVariant),
                    leadingIcon = { Glyph(category, Modifier.size(20.dp), color = colors.onSurfaceVariant) },
                    label = { Text(reminderLabel("Title")) },
                    modifier = Modifier.fillMaxWidth(),
                )

                // Side-by-side Date & Time pickers
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            DatePickerDialog(
                                context,
                                { _, year, month, day ->
                                    dueValue = LocalDate.of(year, month + 1, day).atTime(due.toLocalTime()).toString()
                                },
                                due.year,
                                due.monthValue - 1,
                                due.dayOfMonth,
                            ).show()
                        },
                        enabled = editable,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, colors.outlineVariant),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).semantics { contentDescription = "$chooseDateLabel · $dateText" },
                    ) {
                        Glyph("Events", Modifier.size(18.dp), color = colors.primary)
                        Spacer(Modifier.width(6.dp))
                        Text(dateText, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            TimePickerDialog(
                                context,
                                { _, hour, minute ->
                                    dueValue = due.toLocalDate().atTime(hour, minute).toString()
                                },
                                due.hour,
                                due.minute,
                                DateFormat.is24HourFormat(context),
                            ).show()
                        },
                        enabled = editable,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, colors.outlineVariant),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).semantics { contentDescription = "$chooseTimeLabel · $timeText" },
                    ) {
                        Glyph("Clock", Modifier.size(18.dp), color = colors.primary)
                        Spacer(Modifier.width(6.dp))
                        Text(timeText, maxLines = 1)
                    }
                }

                // Quick time shortcuts for fast entry
                val quickChipColors = AssistChipDefaults.assistChipColors(
                    containerColor = colors.primaryContainer,
                    labelColor = colors.onPrimaryContainer,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AssistChip(
                        onClick = { dueValue = LocalDateTime.now(zone).plusMinutes(15).withSecond(0).withNano(0).toString() },
                        enabled = editable,
                        shape = RoundedCornerShape(999.dp),
                        colors = quickChipColors,
                        border = null,
                        label = { Text("+15 min") },
                    )
                    AssistChip(
                        onClick = { dueValue = LocalDateTime.now(zone).plusHours(1).withSecond(0).withNano(0).toString() },
                        enabled = editable,
                        shape = RoundedCornerShape(999.dp),
                        colors = quickChipColors,
                        border = null,
                        label = { Text("+1 hr") },
                    )
                    AssistChip(
                        onClick = {
                            val nowLocal = LocalDateTime.now(zone)
                            val target = nowLocal.toLocalDate().atTime(20, 0).let {
                                if (it.isAfter(nowLocal)) it else nowLocal.toLocalDate().plusDays(1).atTime(20, 0)
                            }
                            dueValue = target.toString()
                        },
                        enabled = editable,
                        shape = RoundedCornerShape(999.dp),
                        colors = quickChipColors,
                        border = null,
                        label = { Text("8:00 PM") },
                    )
                    AssistChip(
                        onClick = {
                            dueValue = LocalDateTime.now(zone).toLocalDate().plusDays(1).atTime(9, 0).toString()
                        },
                        enabled = editable,
                        shape = RoundedCornerShape(999.dp),
                        colors = quickChipColors,
                        border = null,
                        label = { Text("${reminderLabel("Tomorrow")} 9 AM") },
                    )
                }

                // Only show a clean timezone note if the reminder is in a different timezone or hits a DST overlap
                val offsets = zone.rules.getValidOffsets(due)
                val offset = if (existing != null && due == initial) {
                    zone.rules.getOffset(Instant.ofEpochMilli(existing.dueAt))
                } else offsets.firstOrNull()
                if (zone != deviceZone || offsets.size > 1) {
                    val friendlyZone = zone.getDisplayName(TextStyle.SHORT, locale)
                    Text(
                        if (offsets.size > 1 && offset != null) "$friendlyZone (UTC$offset)" else friendlyZone,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                // Tappable category chips covering all 10 categories
                Text(
                    reminderLabel("Category"),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ALL_CATEGORIES.forEach { option ->
                        val selected = category == option
                        FilterChip(
                            selected = selected,
                            enabled = editable,
                            shape = RoundedCornerShape(12.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = colors.surface,
                                labelColor = colors.onSurface,
                                selectedContainerColor = colors.primary,
                                selectedLabelColor = colors.onPrimary,
                            ),
                            leadingIcon = {
                                Glyph(
                                    name = option,
                                    modifier = Modifier.size(16.dp),
                                    color = if (selected) colors.onPrimary else colors.primary,
                                )
                            },
                            onClick = {
                                category = option
                                if (option == "Birthday" || option == "Anniversary") repeat = "Yearly"
                                else if (existing == null) repeat = "Once"
                            },
                            label = { Text(reminderLabel(option)) },
                        )
                    }
                }

                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Choice("Priority", priority, listOf("Low", "Normal", "High", "Urgent", "Important"), editable) { priority = it }
                    Choice("Repeat", repeat, listOf("Once", "Daily", "Weekly", "Monthly", "Yearly"), editable) { repeat = it }
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { input ->
                        if (input.codePointCount(0, input.length) <= 1000) notes = input
                    },
                    enabled = editable,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = colors.outlineVariant),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    label = { Text(reminderLabel("Notes (optional)")) },
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = announcement,
                    onValueChange = { input ->
                        if (input.codePointCount(0, input.length) <= 240 && input.none { Character.isISOControl(it) }) {
                            announcement = input
                        }
                    },
                    enabled = editable,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = colors.outlineVariant),
                    leadingIcon = { Glyph("Speak", Modifier.size(18.dp), color = colors.primary) },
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
            Button(
                enabled = !saving && !stale && title.isNotBlank(),
                shape = RoundedCornerShape(999.dp),
                onClick = {
                    val unchangedTime = existing != null && due == initial
                    val offsets = zone.rules.getValidOffsets(due)
                    val at = if (existing != null && unchangedTime) existing.dueAt else offsets.firstOrNull()?.let {
                        due.toInstant(it).toEpochMilli()
                    }
                    if (at == null || at <= System.currentTimeMillis()) {
                        formError = if (at == null) context.getString(R.string.error_time_skipped_dst)
                        else context.getString(R.string.error_choose_future_time)
                        return@Button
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
                },
            ) {
                Text(reminderLabel(if (saving) "Saving…" else "Save"))
            }
        },
        dismissButton = {
            OutlinedButton(enabled = !saving, shape = RoundedCornerShape(999.dp), onClick = onDismiss) {
                Text(reminderLabel("Cancel"))
            }
        },
    )
}

@Composable
private fun Choice(label: String, selected: String, values: List<String>, enabled: Boolean = true, onSelect: (String) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Box {
        OutlinedButton(
            onClick = { expanded = true },
            enabled = enabled,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Text("${reminderLabel(label)} · ${reminderLabel(selected)}")
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            values.forEach { value ->
                DropdownMenuItem(
                    text = { Text(reminderLabel(value)) },
                    onClick = {
                        expanded = false
                        onSelect(value)
                    },
                )
            }
        }
    }
}
