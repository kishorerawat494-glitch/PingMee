package com.pingmee.app.ui.planner

import com.pingmee.app.ui.theme.PingMeeIcons
import com.pingmee.app.ui.theme.CatalogIcon

import android.app.DatePickerDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pingmee.app.R
import com.pingmee.app.ui.reminderLabel
import com.pingmee.app.ui.theme.Glyph
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle
import java.time.format.FormatStyle
import java.time.temporal.WeekFields

private val PLURAL_COUNT_REGEX = Regex(": [0-9\\u0660-\\u0669\\u06F0-\\u06F9\\u0966-\\u096F\\u0BE6-\\u0BEF]+ ")

internal fun formatDayReminderDescription(raw: String, formattedCount: String): String =
    raw.replace(PLURAL_COUNT_REGEX, ": $formattedCount ")

@Composable
fun PlannerDay(
    day: LocalDate,
    dates: List<LocalDate>,
    today: LocalDate = LocalDate.now(),
    onChange: (LocalDate) -> Unit,
) {
    val context = LocalContext.current
    var view by rememberSaveable { mutableStateOf("Week") }
    val colors = MaterialTheme.colorScheme
    val configuration = LocalConfiguration.current
    val locale = configuration.locales[0]
    val numberFormat = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    val decimalStyle = remember(locale) { DecimalStyle.of(locale) }
    val fullDateFormat = remember(locale, decimalStyle) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale).withDecimalStyle(decimalStyle)
    }
    val monthHeaderFormatter = remember(locale, decimalStyle) {
        DateTimeFormatter.ofPattern("EEEEE", locale).withDecimalStyle(decimalStyle)
    }
    val compactWeek = configuration.screenWidthDp / configuration.fontScale < 400f
    val weekday = remember(locale, decimalStyle, compactWeek) {
        DateTimeFormatter.ofPattern(if (compactWeek) "EEEEE" else "EEE", locale).withDecimalStyle(decimalStyle)
    }
    val counts = remember(dates) { dates.groupingBy { it }.eachCount() }
    val remindersLabel = reminderLabel("Reminders")

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)
                .background(colors.primaryContainer, RoundedCornerShape(18.dp))
                .padding(4.dp).selectableGroup(),
        ) {
            for (label in listOf("Day", "Week", "Month")) {
                val active = view == label
                Box(
                    Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (active) colors.primary else Color.Transparent)
                        .selectable(selected = active, onClick = { view = label }, role = Role.Tab)
                        .padding(horizontal = 4.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        reminderLabel(label),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (active) colors.onPrimary else colors.onPrimaryContainer,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    )
                }
            }
        }

        Surface(
            shape = MaterialTheme.shapes.large,
            color = colors.surface,
            border = BorderStroke(1.dp, colors.outlineVariant),
        ) {
            Column(
                Modifier.fillMaxWidth().padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                DateNavigator(day, view, day.format(fullDateFormat), onChange)
                if (view != "Day") {
                    val first = WeekFields.of(locale).firstDayOfWeek
                    val days = remember(day, first, view) { calendarDays(day, first, view == "Month") }
                    HorizontalDivider(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), color = colors.outlineVariant)
                    if (view == "Month") {
                        Row(Modifier.padding(bottom = 2.dp).clearAndSetSemantics { }) {
                            days.take(7).forEach {
                                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                    Text(
                                        it.format(monthHeaderFormatter),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                    days.chunked(7).forEach { week ->
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            week.forEach { date ->
                                val count = counts[date] ?: 0
                                val isSelected = date == day
                                val isToday = date == today
                                val rawDayDesc = context.resources.getQuantityString(
                                    R.plurals.pm_day_reminders,
                                    count,
                                    date.format(fullDateFormat),
                                    count,
                                )
                                val dayDesc = formatDayReminderDescription(rawDayDesc, numberFormat.format(count))
                                Surface(
                                    onClick = { onChange(date) },
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (isSelected) colors.primary else Color.Transparent,
                                    border = if (isToday && !isSelected) BorderStroke(1.5.dp, colors.primary) else null,
                                    modifier = Modifier.weight(1f).semantics {
                                        selected = isSelected
                                        contentDescription = dayDesc
                                    },
                                ) {
                                    Column(
                                        Modifier.heightIn(min = if (view == "Week") 64.dp else 48.dp)
                                            .padding(vertical = 4.dp)
                                            .clearAndSetSemantics { },
                                        verticalArrangement = Arrangement.Center,
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        if (view == "Week") {
                                            Text(
                                                date.format(weekday),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (isSelected) colors.onPrimary.copy(alpha = 0.88f) else colors.onSurfaceVariant,
                                                maxLines = 1,
                                            )
                                        }
                                        Text(
                                            numberFormat.format(date.dayOfMonth),
                                            style = if (configuration.fontScale > 1.4f) MaterialTheme.typography.labelMedium
                                                else MaterialTheme.typography.titleSmall,
                                            fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.SemiBold,
                                            color = when {
                                                isSelected -> colors.onPrimary
                                                isToday -> colors.primary
                                                view == "Month" && date.month != day.month -> colors.onSurfaceVariant
                                                else -> colors.onSurface
                                            },
                                        )
                                        // Reserve the marker slot to keep every numeral on the same baseline.
                                        Spacer(
                                            Modifier.padding(top = 3.dp).size(5.dp).background(
                                                when {
                                                    count == 0 -> Color.Transparent
                                                    isSelected -> colors.onPrimary
                                                    else -> colors.secondary
                                                },
                                                CircleShape,
                                            ),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            val count = counts[day] ?: 0
            Text(
                "$remindersLabel · ${numberFormat.format(count)}",
                Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            if (day == today) {
                Text(
                    reminderLabel("Today"),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.secondary,
                )
            } else {
                TextButton(onClick = { onChange(today) }) {
                    Glyph("Date", Modifier.size(18.dp))
                    Text(reminderLabel("Today"), Modifier.padding(start = 6.dp))
                }
            }
        }
    }
}

@Composable
private fun DateNavigator(
    day: LocalDate,
    view: String,
    fullDate: String,
    onChange: (LocalDate) -> Unit,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    fun step(by: Long) = onChange(
        when (view) {
            "Month" -> day.plusMonths(by)
            "Week" -> day.plusWeeks(by)
            else -> day.plusDays(by)
        },
    )
    val (previous, next) = when (view) {
        "Month" -> R.string.pm_prev_month to R.string.pm_next_month
        "Week" -> R.string.pm_prev_week to R.string.pm_next_week
        else -> R.string.pm_prev_day to R.string.pm_next_day
    }
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { step(-1) }) {
            CatalogIcon(PingMeeIcons.KeyboardArrowLeft, stringResource(previous))
        }
        TextButton(
            modifier = Modifier.weight(1f).semantics { heading() },
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
            onClick = {
                DatePickerDialog(
                    context,
                    { _, year, month, date -> onChange(LocalDate.of(year, month + 1, date)) },
                    day.year,
                    day.monthValue - 1,
                    day.dayOfMonth,
                ).show()
            },
        ) {
            Text(
                fullDate,
                Modifier.weight(1f, fill = false),
                style = MaterialTheme.typography.titleSmall,
                textAlign = TextAlign.Center,
                color = colors.onSurface,
            )
            CatalogIcon(PingMeeIcons.Expand, null, Modifier.padding(start = 4.dp).size(18.dp))
        }
        IconButton(onClick = { step(1) }) {
            CatalogIcon(PingMeeIcons.KeyboardArrowRight, stringResource(next))
        }
    }
}
