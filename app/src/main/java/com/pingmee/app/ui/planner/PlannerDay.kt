package com.pingmee.app.ui.planner

import android.app.DatePickerDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pingmee.app.R
import com.pingmee.app.ui.reminderLabel
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.WeekFields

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
    fun step(by: Long) = onChange(
        when (view) {
            "Month" -> day.plusMonths(by)
            "Week" -> day.plusWeeks(by)
            else -> day.plusDays(by)
        },
    )
    val locale = context.resources.configuration.locales[0]
    val format = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
    val counts = dates.groupingBy { it }.eachCount()
    val remindersLabel = reminderLabel("Reminders")

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (label in listOf("Day", "Week", "Month")) {
                    FilterChip(
                        selected = view == label,
                        onClick = { view = label },
                        label = { Text(reminderLabel(label)) },
                    )
                }
            }
            if (day != today) {
                TextButton(onClick = { onChange(today) }) {
                    Text(reminderLabel("Today"), fontWeight = FontWeight.SemiBold)
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(20.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.outlineVariant),
        ) {
            Column(Modifier.fillMaxWidth().padding(vertical = 10.dp, horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (view != "Day") {
                    val first = WeekFields.of(locale).firstDayOfWeek
                    val days = calendarDays(day, first, view == "Month")
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colors.surfaceContainerLow,
                    ) {
                        Column(Modifier.fillMaxWidth().padding(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (view == "Month") {
                                Row(Modifier.padding(bottom = 2.dp)) {
                                    days.take(7).forEach {
                                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                            Text(
                                                it.format(DateTimeFormatter.ofPattern("EEEEE", locale)),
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
                                        val dayDesc = context.resources.getQuantityString(
                                            R.plurals.pm_day_reminders,
                                            count,
                                            date.format(format),
                                            count,
                                        )
                                        Surface(
                                            onClick = { onChange(date) },
                                            shape = RoundedCornerShape(14.dp),
                                            color = if (isSelected) colors.primary else androidx.compose.ui.graphics.Color.Transparent,
                                            border = if (isToday && !isSelected) BorderStroke(1.5.dp, colors.primary) else null,
                                            modifier = Modifier.weight(1f).semantics {
                                                selected = isSelected
                                                contentDescription = dayDesc
                                            },
                                        ) {
                                            Column(
                                                Modifier.heightIn(min = if (view == "Week") 54.dp else 44.dp).padding(vertical = 4.dp),
                                                verticalArrangement = Arrangement.Center,
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                            ) {
                                                if (view == "Week") {
                                                    Text(
                                                        date.format(DateTimeFormatter.ofPattern("EEE", locale)),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = if (isSelected) colors.onPrimary.copy(alpha = 0.88f) else colors.onSurfaceVariant,
                                                        maxLines = 1,
                                                    )
                                                }
                                                Text(
                                                    date.dayOfMonth.toString(),
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.SemiBold,
                                                    color = when {
                                                        isSelected -> colors.onPrimary
                                                        isToday -> colors.primary
                                                        view == "Month" && date.month != day.month -> colors.onSurfaceVariant
                                                        else -> colors.onSurface
                                                    },
                                                )
                                                if (count > 0) {
                                                    Spacer(
                                                        Modifier
                                                            .padding(top = 2.dp)
                                                            .size(4.dp)
                                                            .background(
                                                                if (isSelected) colors.onPrimary else colors.primary,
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
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    val prevDesc = stringResource(
                        when (view) {
                            "Month" -> R.string.pm_prev_month
                            "Week" -> R.string.pm_prev_week
                            else -> R.string.pm_prev_day
                        },
                    )
                    val nextDesc = stringResource(
                        when (view) {
                            "Month" -> R.string.pm_next_month
                            "Week" -> R.string.pm_next_week
                            else -> R.string.pm_next_day
                        },
                    )
                    IconButton(onClick = { step(-1) }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, prevDesc)
                    }
                    TextButton(
                        modifier = Modifier.weight(1f),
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
                            day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale)),
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.onSurface,
                        )
                    }
                    IconButton(onClick = { step(1) }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, nextDesc)
                    }
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            val count = counts[day] ?: 0
            Text(
                "$remindersLabel · $count",
                Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            if (day == today) {
                Text(
                    reminderLabel("Today"),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.primary,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}
