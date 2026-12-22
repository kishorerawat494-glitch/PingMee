package com.pingmee.app.ui.tasks

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import com.pingmee.app.ui.navigation.reminderClockFormatter
import com.pingmee.app.ui.navigation.resolveReminder24Hour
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.platform.testTag
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import com.pingmee.app.ui.theme.CatalogIcon
import com.pingmee.app.ui.theme.PingMeeIcons
import com.pingmee.app.ui.theme.Glyph
import com.pingmee.app.data.EventRules
import com.pingmee.app.ui.theme.PingMeeChevron
import com.pingmee.app.ui.theme.PingMeeGradientPillButton
import com.pingmee.app.ui.theme.PingMeeSoftPillButton
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val ALL_CATEGORIES = listOf(
    "Personal", "Work", "Health", "Fitness", "Study",
    "Bills", "Event", "Birthday", "Anniversary", "Other",
)

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ReminderEditor(
    existing: Reminder?,
    owner: String,
    languageTag: String,
    initialCategory: String = "Personal",
    initialTitle: String = "",
    initialRepeat: String? = null,
    linkedNoteCount: Int = 0,
    linkedChecklistCount: Int = 0,
    onOpenLinkedNotes: (() -> Unit)? = null,
    initialDay: LocalDate? = null,
    quickAdd: Boolean = false,
    onDismiss: () -> Unit,
    timeFormatMode: String = "12h",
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
    var title by rememberSaveable { mutableStateOf(existing?.title ?: initialTitle) }
    var notes by rememberSaveable { mutableStateOf(existing?.notes.orEmpty()) }
    var announcement by rememberSaveable {
        mutableStateOf(existing?.takeIf { it.announcementText != it.title }?.announcementText.orEmpty())
    }
    var spokenLanguage by rememberSaveable { mutableStateOf(existing?.languageTag?.ifBlank { languageTag } ?: languageTag) }
    val revision = rememberSaveable { existing?.revision ?: 1L }
    var category by rememberSaveable {
        mutableStateOf(if (existing?.category == "Event" && existing.eventCategory == "Other") "Other"
            else existing?.category ?: initialCategory)
    }
    var workAnniversary by rememberSaveable {
        mutableStateOf(existing?.category == "Anniversary" && existing.eventCategory == "Work")
    }
    var priority by rememberSaveable { mutableStateOf(existing?.priority ?: "Normal") }
    val fromEvents = EventRules.isEvent(existing?.category ?: initialCategory)
    val storedCategory = EventRules.categoryForEditor(category, fromEvents)
    var repeat by rememberSaveable {
        mutableStateOf(existing?.repeatRule ?: initialRepeat?.takeIf { EventRules.validNewRepeat(storedCategory, it) }
            ?: EventRules.defaultRepeat(storedCategory))
    }
    var formError by rememberSaveable { mutableStateOf<String?>(null) }
    val stale = existing != null && existing.revision != revision
    var saving by remember { mutableStateOf(false) }

    val colors = MaterialTheme.colorScheme
    var expanded by rememberSaveable { mutableStateOf(!quickAdd) }
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { !saving },
    )
    ModalBottomSheet(
        onDismissRequest = { if (!saving) onDismiss() },
        sheetState = sheetState,
        containerColor = colors.surface,
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (quickAdd) {
                    Glyph("Quick add", Modifier.size(24.dp))
                } else {
                    CatalogIcon(
                        if (existing != null) PingMeeIcons.Edit else PingMeeIcons.Add,
                        contentDescription = null,
                        tint = colors.primary,
                    )
                }
                Text(
                    when {
                        quickAdd -> stringResource(R.string.pm_quick_add)
                        existing != null -> reminderLabel("Edit reminder")
                        EventRules.isEvent(storedCategory) -> reminderLabel(storedCategory)
                        else -> reminderLabel("Add task")
                    },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
            }
            val editable = !saving && !stale
            val locale = context.resources.configuration.locales[0]
            if (onOpenLinkedNotes != null) {
                val number = remember(locale) { NumberFormat.getIntegerInstance(locale) }
                val linkedParts = buildList {
                    if (linkedNoteCount > 0) add("${number.format(linkedNoteCount)} ${reminderLabel("Notes")}")
                    if (linkedChecklistCount > 0) add("${number.format(linkedChecklistCount)} ${reminderLabel("To-dos")}")
                }
                if (linkedParts.isNotEmpty()) {
                    TextButton(onClick = onOpenLinkedNotes, enabled = !saving) {
                        Text(linkedParts.joinToString(" · "))
                    }
                } else if (existing != null) {
                    TextButton(onClick = onOpenLinkedNotes, enabled = !saving) {
                        Text(reminderLabel("View notes"))
                    }
                }
            }
            val dateFormat = remember(locale) {
                DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
                    .withLocale(locale)
                    .withDecimalStyle(DecimalStyle.of(locale))
            }
            val dateText = due.format(dateFormat)
            val use24Hour = resolveReminder24Hour(context, timeFormatMode)
            val timeFormat = remember(locale, use24Hour) { reminderClockFormatter(locale, use24Hour) }
            val timeText = due.format(timeFormat)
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
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = colors.surfaceContainerLow,
                    unfocusedContainerColor = colors.surfaceContainerLow,
                    unfocusedBorderColor = colors.outlineVariant,
                ),
                leadingIcon = { Glyph(category, Modifier.size(20.dp), color = colors.onSurfaceVariant) },
                label = { Text(reminderLabel("Title")) },
                modifier = Modifier.fillMaxWidth().testTag("reminder_title"),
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
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(8.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).semantics { contentDescription = "$chooseDateLabel · $dateText" },
                ) {
                    Glyph("Date", Modifier.size(18.dp), color = colors.primary)
                    Spacer(Modifier.width(6.dp))
                    Text(dateText, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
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
                            use24Hour,
                        ).show()
                    },
                    enabled = editable,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, colors.outlineVariant),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(8.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).semantics { contentDescription = "$chooseTimeLabel · $timeText" },
                ) {
                    Glyph("Clock", Modifier.size(18.dp), color = colors.primary)
                    Spacer(Modifier.width(6.dp))
                    Text(timeText, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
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
                    label = { Text(stringResource(R.string.quick_plus_15m)) },
                )
                AssistChip(
                    onClick = { dueValue = LocalDateTime.now(zone).plusHours(1).withSecond(0).withNano(0).toString() },
                    enabled = editable,
                    shape = RoundedCornerShape(999.dp),
                    colors = quickChipColors,
                    border = null,
                    label = { Text(stringResource(R.string.quick_plus_1h)) },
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
                    label = { Text(due.withHour(20).withMinute(0).format(timeFormat)) },
                )
                AssistChip(
                    onClick = {
                        dueValue = LocalDateTime.now(zone).toLocalDate().plusDays(1).atTime(9, 0).toString()
                    },
                    enabled = editable,
                    shape = RoundedCornerShape(999.dp),
                    colors = quickChipColors,
                    border = null,
                    label = { Text("${reminderLabel("Tomorrow")} ${due.withHour(9).withMinute(0).format(timeFormat)}") },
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

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val categories = if (fromEvents && existing == null) EventRules.editorCategories else ALL_CATEGORIES
                Choice("Category", category, categories, editable) { option ->
                    if (category != option) {
                        val next = EventRules.categoryForEditor(option, fromEvents)
                        if (next != storedCategory && (EventRules.isEvent(next) || EventRules.isEvent(storedCategory))) {
                            repeat = existing?.takeIf { it.category == next }?.repeatRule ?: EventRules.defaultRepeat(next)
                        }
                        category = option
                    }
                }
                if (storedCategory == "Anniversary") {
                    Choice("Anniversary", if (workAnniversary) "Work" else "Personal",
                        listOf("Personal", "Work"), editable) { workAnniversary = it == "Work" }
                }
                Choice("Priority", priority, listOf("Low", "Normal", "High", "Urgent", "Important"), editable) { priority = it }
                if (expanded) Choice("Repeat", repeat, EventRules.options(storedCategory, existing), editable,
                    eventRepeat = EventRules.isEvent(storedCategory)) { repeat = it }
            }

            if (!expanded) {
                TextButton(onClick = { expanded = true }, modifier = Modifier.testTag("reminder_more")) {
                    Text(stringResource(R.string.pm_more_options))
                }
            } else {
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

            }

            if (stale) Text(
                stringResource(R.string.reminder_changed_reopen_save),
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = MaterialTheme.colorScheme.error,
            )
            formError?.let {
                Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error)
            }
            PingMeeGradientPillButton(
                text = if (saving) reminderLabel("Saving…") else reminderLabel("Save"),
                modifier = Modifier.testTag("reminder_save"),
                enabled = !saving && !stale && title.isNotBlank(),
                leadingContent = { CatalogIcon(PingMeeIcons.Check, null, Modifier.size(18.dp), Color.White) },
                onClick = {
                    val unchangedTime = existing != null && due == initial
                    val offsets = zone.rules.getValidOffsets(due)
                    val at = if (existing != null && unchangedTime) existing.dueAt else offsets.firstOrNull()?.let {
                        due.toInstant(it).toEpochMilli()
                    }
                    if (at == null || at <= System.currentTimeMillis()) {
                        formError = if (at == null) context.getString(R.string.error_time_skipped_dst)
                        else context.getString(R.string.error_choose_future_time)
                        return@PingMeeGradientPillButton
                    }
                    val reminder = Reminder(
                        id = id,
                        title = title.trim(),
                        dueAt = at,
                        anchorAt = if (existing != null && unchangedTime && existing.repeatRule == repeat) existing.anchorAt else at,
                        zone = zone.id,
                        category = storedCategory,
                        eventCategory = when {
                            storedCategory == "Anniversary" && workAnniversary -> "Work"
                            storedCategory == "Anniversary" && existing?.eventCategory == "Work" -> "Personal"
                            fromEvents && category == "Other" -> "Other"
                            storedCategory == "Event" && existing?.eventCategory == "Other" -> null
                            existing?.category == storedCategory -> existing.eventCategory
                            else -> null
                        },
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
            )
            PingMeeSoftPillButton(
                text = reminderLabel("Cancel"),
                enabled = !saving,
                outlined = true,
                onClick = onDismiss,
            )
        }
    }
}

@Composable
private fun Choice(label: String, selected: String, values: List<String>, enabled: Boolean = true,
                   eventRepeat: Boolean = false, onSelect: (String) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    @Composable fun optionLabel(value: String) =
        if (eventRepeat && value == "Once") stringResource(R.string.event_one_time) else reminderLabel(value)
    Box {
        OutlinedButton(
            onClick = { expanded = true },
            enabled = enabled,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Text("${reminderLabel(label)} · ${optionLabel(selected)}")
            Spacer(Modifier.width(6.dp))
            PingMeeChevron()
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            values.forEach { value ->
                DropdownMenuItem(
                    text = { Text(optionLabel(value)) },
                    onClick = {
                        expanded = false
                        onSelect(value)
                    },
                )
            }
        }
    }
}
