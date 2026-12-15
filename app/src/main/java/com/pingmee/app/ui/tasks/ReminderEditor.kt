package com.pingmee.app.ui.tasks

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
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
import com.pingmee.app.ui.theme.PingMeeChevron
import com.pingmee.app.ui.theme.PingMeeGradientPillButton
import com.pingmee.app.ui.theme.PingMeeSoftPillButton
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

                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    ReminderEditorHeroIllustration(
                        isEdit = existing != null,
                        modifier = Modifier.size(width = 164.dp, height = 88.dp),
                    )
                }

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
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PingMeeGradientPillButton(
                    text = if (saving) reminderLabel("Saving…") else if (existing != null) "Save changes" else reminderLabel("Save"),
                    enabled = !saving && !stale && title.isNotBlank(),
                    leadingContent = { Glyph("Check", Modifier.size(18.dp), color = Color.White) },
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
                )
                PingMeeSoftPillButton(
                    text = reminderLabel("Cancel"),
                    enabled = !saving,
                    outlined = true,
                    onClick = onDismiss,
                )
            }
        },
        dismissButton = {},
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
            Spacer(Modifier.width(6.dp))
            PingMeeChevron()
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

@Composable
private fun ReminderEditorHeroIllustration(
    isEdit: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        drawOval(
            color = colors.primaryContainer.copy(alpha = 0.7f),
            topLeft = Offset(w * 0.16f, h * 0.76f),
            size = Size(w * 0.68f, h * 0.18f),
        )
        if (!isEdit) {
            // Ringing bell hero
            drawArc(
                brush = Brush.verticalGradient(listOf(Color(0xFF8347EB), Color(0xFF56189A))),
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = true,
                topLeft = Offset(w * 0.32f, h * 0.12f),
                size = Size(w * 0.36f, h * 0.62f),
            )
            drawRoundRect(
                color = colors.primary,
                topLeft = Offset(w * 0.28f, h * 0.64f),
                size = Size(w * 0.44f, h * 0.10f),
                cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx()),
            )
            drawCircle(colors.secondary, radius = w * 0.045f, center = Offset(w * 0.50f, h * 0.78f))
            listOf(
                Offset(w * 0.24f, h * 0.26f) to Offset(w * 0.16f, h * 0.18f),
                Offset(w * 0.21f, h * 0.42f) to Offset(w * 0.12f, h * 0.42f),
                Offset(w * 0.76f, h * 0.26f) to Offset(w * 0.84f, h * 0.18f),
                Offset(w * 0.79f, h * 0.42f) to Offset(w * 0.88f, h * 0.42f),
            ).forEach { (start, end) ->
                drawLine(colors.secondary, start, end, 3.dp.toPx(), StrokeCap.Round)
            }
        } else {
            // Briefcase + bell + calendar hero
            drawRoundRect(
                brush = Brush.verticalGradient(listOf(Color(0xFF8347EB), Color(0xFF56189A))),
                topLeft = Offset(w * 0.30f, h * 0.24f),
                size = Size(w * 0.40f, h * 0.52f),
                cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
            )
            drawRoundRect(
                color = colors.primary,
                topLeft = Offset(w * 0.42f, h * 0.10f),
                size = Size(w * 0.16f, h * 0.18f),
                cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                style = Stroke(width = 3.5.dp.toPx()),
            )
            // Mini calendar on right
            drawRoundRect(
                color = colors.surface,
                topLeft = Offset(w * 0.60f, h * 0.42f),
                size = Size(w * 0.24f, h * 0.36f),
                cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx()),
            )
            drawRoundRect(
                color = colors.secondary,
                topLeft = Offset(w * 0.60f, h * 0.42f),
                size = Size(w * 0.24f, h * 0.12f),
                cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx()),
            )
            // Mini bell on left
            drawCircle(colors.primaryContainer, radius = w * 0.11f, center = Offset(w * 0.26f, h * 0.62f))
        }
    }
}
