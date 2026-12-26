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
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.pingmee.app.R
import com.pingmee.app.alarm.stripSpeechTags
import com.pingmee.app.alarm.announcementForEditorSave
import com.pingmee.app.data.Reminder
import com.pingmee.app.ui.auth.ReminderLanguagePicker
import com.pingmee.app.ui.reminderLabel
import com.pingmee.app.ui.theme.PageBackdrop
import com.pingmee.app.ui.theme.pingMeePageBackdrop
import com.pingmee.app.ui.theme.CatalogIcon
import com.pingmee.app.ui.theme.PingMeeIcons
import com.pingmee.app.ui.theme.Glyph
import com.pingmee.app.data.EventRules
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
private val ANNOUNCEMENT_COUNT_REGEX = Regex("[0-9\\u0660-\\u0669\\u06F0-\\u06F9\\u0966-\\u096F\\u0BE6-\\u0BEF]+/240")

internal fun sanitizeReminderLine(input: String, maxCodePoints: Int): String {
    val clean = input.filterNot(Character::isISOControl)
    return if (clean.codePointCount(0, clean.length) <= maxCodePoints) clean
    else clean.substring(0, clean.offsetByCodePoints(0, maxCodePoints))
}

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
    val zone = existing?.zone?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: deviceZone
    val id = rememberSaveable(existing?.id) { existing?.id ?: UUID.randomUUID().toString() }
    val initial = existing?.let { Instant.ofEpochMilli(it.dueAt).atZone(zone).toLocalDateTime() }
        ?: LocalDateTime.now(zone).plusHours(1).withSecond(0).withNano(0).let { next ->
            if (initialDay != null && initialDay > next.toLocalDate()) initialDay.atTime(next.toLocalTime()) else next
        }
    var dueValue by rememberSaveable(existing?.id) { mutableStateOf(initial.toString()) }
    val due = LocalDateTime.parse(dueValue)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var title by rememberSaveable(existing?.id) { mutableStateOf(existing?.title ?: initialTitle) }
    var notes by rememberSaveable(existing?.id) { mutableStateOf(existing?.notes.orEmpty()) }
    var announcement by rememberSaveable(existing?.id) {
        mutableStateOf(stripSpeechTags(existing?.takeIf { it.announcementText != it.title }?.announcementText.orEmpty()))
    }
    var spokenLanguage by rememberSaveable(existing?.id) { mutableStateOf(existing?.languageTag?.ifBlank { languageTag } ?: languageTag) }
    val revision = rememberSaveable(existing?.id) { existing?.revision ?: 1L }
    var category by rememberSaveable(existing?.id) {
        mutableStateOf(if (existing?.category == "Event" && existing.eventCategory == "Other") "Other"
            else existing?.category ?: initialCategory)
    }
    var workAnniversary by rememberSaveable(existing?.id) {
        mutableStateOf(existing?.category == "Anniversary" && existing.eventCategory == "Work")
    }
    var priority by rememberSaveable(existing?.id) { mutableStateOf(existing?.priority ?: "Normal") }
    val fromEvents = EventRules.isEvent(existing?.category ?: initialCategory)
    val storedCategory = EventRules.categoryForEditor(category, fromEvents)
    var repeat by rememberSaveable(existing?.id) {
        mutableStateOf(existing?.repeatRule ?: initialRepeat?.takeIf { EventRules.validNewRepeat(storedCategory, it) }
            ?: EventRules.defaultRepeat(storedCategory))
    }
    var formError by rememberSaveable(existing?.id) { mutableStateOf<String?>(null) }
    val stale = existing != null && existing.revision != revision
    var saving by remember { mutableStateOf(false) }

    val colors = MaterialTheme.colorScheme
    var expanded by rememberSaveable(existing?.id, quickAdd) { mutableStateOf(!quickAdd) }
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
            Modifier.fillMaxWidth().pingMeePageBackdrop(
                if (EventRules.isEvent(storedCategory)) PageBackdrop.EVENTS else PageBackdrop.FORM,
                colors.surface,
            ).verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = colors.primaryContainer,
                    contentColor = colors.onPrimaryContainer,
                ) {
                    Box(Modifier.size(42.dp), contentAlignment = Alignment.Center) {
                        if (quickAdd) {
                            Glyph("Quick add", Modifier.size(22.dp), colors.onPrimaryContainer)
                        } else {
                            CatalogIcon(
                                if (existing != null) PingMeeIcons.Edit else PingMeeIcons.Add,
                                contentDescription = null,
                            )
                        }
                    }
                }
                Text(
                    when {
                        quickAdd -> stringResource(R.string.pm_quick_add)
                        existing != null -> reminderLabel("Edit reminder")
                        EventRules.isEvent(storedCategory) -> reminderLabel(storedCategory)
                        else -> reminderLabel("Add task")
                    },
                    modifier = Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                IconButton(onClick = onDismiss, enabled = !saving) {
                    CatalogIcon(PingMeeIcons.Close, reminderLabel("Cancel"))
                }
            }
            val editable = !saving && !stale
            val configuration = LocalConfiguration.current
            val locale = configuration.locales[0]
            val number = remember(locale) { NumberFormat.getIntegerInstance(locale) }
            if (onOpenLinkedNotes != null) {
                val linkedParts = buildList {
                    if (linkedNoteCount > 0) add("${number.format(linkedNoteCount)} ${reminderLabel("Notes")}")
                    if (linkedChecklistCount > 0) add("${number.format(linkedChecklistCount)} ${reminderLabel("To-dos")}")
                }
                if (linkedParts.isNotEmpty() || existing != null) {
                    TextButton(onClick = onOpenLinkedNotes, enabled = !saving) {
                        Glyph("Notes", Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (linkedParts.isEmpty()) reminderLabel("View notes") else linkedParts.joinToString(" · "))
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
                onValueChange = { input -> title = sanitizeReminderLine(input, 120) },
                enabled = editable,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = colors.surfaceContainerLow,
                    unfocusedContainerColor = colors.surfaceContainerLow,
                    unfocusedBorderColor = colors.outlineVariant,
                ),
                textStyle = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                label = { Text(reminderLabel("Title")) },
                modifier = Modifier.fillMaxWidth().testTag("reminder_title"),
            )

            val chooseDate = {
                DatePickerDialog(
                    context,
                    { _, year, month, day ->
                        dueValue = LocalDate.of(year, month + 1, day).atTime(due.toLocalTime()).toString()
                    },
                    due.year,
                    due.monthValue - 1,
                    due.dayOfMonth,
                ).show()
            }
            val chooseTime = {
                TimePickerDialog(
                    context,
                    { _, hour, minute ->
                        dueValue = due.toLocalDate().atTime(hour, minute).toString()
                    },
                    due.hour,
                    due.minute,
                    use24Hour,
                ).show()
            }
            if (configuration.screenWidthDp / configuration.fontScale < 340f) {
                SchedulePicker("Date", chooseDateLabel, dateText, editable, Modifier.fillMaxWidth(), chooseDate)
                SchedulePicker("Clock", chooseTimeLabel, timeText, editable, Modifier.fillMaxWidth(), chooseTime)
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val cell = Modifier.weight(1f).fillMaxHeight()
                    SchedulePicker("Date", chooseDateLabel, dateText, editable, cell, chooseDate)
                    SchedulePicker("Clock", chooseTimeLabel, timeText, editable, cell, chooseTime)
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

            Surface(
                shape = MaterialTheme.shapes.medium,
                color = colors.surface,
                border = BorderStroke(1.dp, colors.outlineVariant),
            ) {
                Column {
                    val categories = if (fromEvents && existing == null) EventRules.editorCategories else ALL_CATEGORIES
                    val categoryIcon = PingMeeIcons.reminderKey(storedCategory, if (workAnniversary) "Work" else null, title)
                    Choice("Category", categoryIcon, category, categories, editable) { option ->
                        if (category != option) {
                            val next = EventRules.categoryForEditor(option, fromEvents)
                            if (next != storedCategory && (EventRules.isEvent(next) || EventRules.isEvent(storedCategory))) {
                                repeat = existing?.takeIf { it.category == next }?.repeatRule ?: EventRules.defaultRepeat(next)
                            }
                            category = option
                        }
                    }
                    if (storedCategory == "Anniversary") {
                        val kind = if (workAnniversary) "Work" else "Personal"
                        Choice("Anniversary", PingMeeIcons.reminderKey("Anniversary", kind), kind, listOf("Personal", "Work"), editable) { workAnniversary = it == "Work" }
                    }
                    Choice("Priority", "Important", priority, listOf("Low", "Normal", "High", "Urgent", "Important"), editable) { priority = it }
                    if (expanded) Choice("Repeat", "Repeat", repeat, EventRules.options(storedCategory, existing), editable,
                        eventRepeat = EventRules.isEvent(storedCategory)) { repeat = it }
                }
            }

            if (!expanded) {
                TextButton(onClick = { expanded = true }, modifier = Modifier.testTag("reminder_more")) {
                    Text(stringResource(R.string.pm_more_options))
                    CatalogIcon(PingMeeIcons.Expand, null, Modifier.padding(start = 4.dp).size(20.dp))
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
                    leadingIcon = { Glyph("Notes", Modifier.size(20.dp)) },
                    label = { Text(reminderLabel("Notes (optional)")) },
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = announcement,
                    onValueChange = { input -> announcement = sanitizeReminderLine(input, 240) },
                    enabled = editable,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = colors.outlineVariant),
                    leadingIcon = { Glyph("Speak", Modifier.size(20.dp)) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    label = { Text(reminderLabel("Spoken announcement (optional)")) },
                    supportingText = {
                        val count = announcement.codePointCount(0, announcement.length)
                        val rawHint = stringResource(R.string.announcement_uses_title_when_blank, count)
                        Text(
                            remember(rawHint, count, number) {
                                rawHint.replace(
                                    ANNOUNCEMENT_COUNT_REGEX,
                                    "${number.format(count)}/${number.format(240)}",
                                )
                            },
                        )
                    },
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
                        announcementText = announcementForEditorSave(existing?.announcementText, existing?.title, announcement.trim(), title.trim()),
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
private fun SchedulePicker(
    icon: String,
    label: String,
    value: String,
    enabled: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.alpha(if (enabled) 1f else 0.55f).semantics { contentDescription = "$label · $value" },
        shape = RoundedCornerShape(14.dp),
        color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(
            modifier = Modifier.clearAndSetSemantics { }.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Glyph(icon, Modifier.size(18.dp), colors.secondary)
                Text(label, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            }
            Text(value, style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Choice(
    label: String,
    icon: String,
    current: String,
    values: List<String>,
    enabled: Boolean,
    eventRepeat: Boolean = false,
    onSelect: (String) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    @Composable fun optionLabel(value: String) =
        if (eventRepeat && value == "Once") stringResource(R.string.event_one_time) else reminderLabel(value)
    if (label != "Category") HorizontalDivider(Modifier.padding(start = 44.dp, end = 12.dp), color = colors.outlineVariant)
    Box {
        Surface(
            onClick = { expanded = true },
            enabled = enabled,
            modifier = Modifier.alpha(if (enabled) 1f else 0.55f),
            color = colors.surface,
        ) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Glyph(icon, Modifier.size(20.dp))
                FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(reminderLabel(label), Modifier.padding(end = 8.dp), style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant)
                    Text(optionLabel(current), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                }
                CatalogIcon(if (expanded) PingMeeIcons.Collapse else PingMeeIcons.Expand, null, Modifier.size(20.dp), colors.onSurfaceVariant)
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            values.forEach { value ->
                DropdownMenuItem(
                    modifier = Modifier.semantics { selected = current == value },
                    text = { Text(optionLabel(value)) },
                    leadingIcon = if (label == "Category" || label == "Anniversary") {
                        {
                            val key = when {
                                value == current -> icon
                                label == "Anniversary" -> PingMeeIcons.reminderKey("Anniversary", value)
                                value == "Other" -> PingMeeIcons.reminderKey("Other")
                                else -> PingMeeIcons.reminderKey(value)
                            }
                            Glyph(key, Modifier.size(20.dp))
                        }
                    } else null,
                    trailingIcon = if (current == value) {
                        { CatalogIcon(PingMeeIcons.Check, null, Modifier.size(20.dp), colors.primary) }
                    } else null,
                    onClick = {
                        expanded = false
                        onSelect(value)
                    },
                )
            }
        }
    }
}
