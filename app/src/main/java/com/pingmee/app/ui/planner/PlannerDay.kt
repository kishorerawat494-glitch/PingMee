package com.pingmee.app.ui.planner

import com.pingmee.app.ui.reminderLabel
import android.app.DatePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.pingmee.app.R
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.WeekFields
import java.util.Locale

@Composable
fun PlannerDay(day: LocalDate, dates: List<LocalDate>, onChange: (LocalDate) -> Unit) {
    val context = LocalContext.current
    var view by rememberSaveable { mutableStateOf("Day") }
    val colors = MaterialTheme.colorScheme
    fun step(by: Long) = onChange(when (view) {
        "Month" -> day.plusMonths(by)
        "Week" -> day.plusWeeks(by)
        else -> day.plusDays(by)
    })
    val locale = context.resources.configuration.locales[0]
    val format = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
    val counts = dates.groupingBy { it }.eachCount()
    val remindersLabel = reminderLabel("Reminders")
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (label in listOf("Day", "Week", "Month")) {
                FilterChip(view == label, { view = label }, { Text(reminderLabel(label)) })
            }
        }
        Surface(shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val prevDesc = stringResource(when (view) {
                        "Month" -> R.string.pm_prev_month
                        "Week" -> R.string.pm_prev_week
                        else -> R.string.pm_prev_day
                    })
                    val nextDesc = stringResource(when (view) {
                        "Month" -> R.string.pm_next_month
                        "Week" -> R.string.pm_next_week
                        else -> R.string.pm_next_day
                    })
                    IconButton({ step(-1) }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, prevDesc) }
                    TextButton(modifier = Modifier.weight(1f), onClick = {
                        DatePickerDialog(context, { _, year, month, date ->
                            onChange(LocalDate.of(year, month + 1, date))
                        }, day.year, day.monthValue - 1, day.dayOfMonth).show()
                    }) { Text(day.format(format)) }
                    IconButton({ step(1) }) { Icon(Icons.AutoMirrored.Filled.ArrowForward, nextDesc) }
                }
                if (view != "Day") {
                    val first = WeekFields.of(locale).firstDayOfWeek
                    val days = calendarDays(day, first, view == "Month")
                    Row {
                        days.take(7).forEach {
                            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                Text(it.format(DateTimeFormatter.ofPattern("EEEEE", locale)), style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                    days.chunked(7).forEach { week ->
                        Row {
                            week.forEach { date ->
                                val count = counts[date] ?: 0
                                val dayDesc = context.resources.getQuantityString(R.plurals.pm_day_reminders, count, date.format(format), count)
                                Surface(onClick = { onChange(date) }, shape = RoundedCornerShape(14.dp),
                                    color = if (date == day) colors.primary else colors.surface,
                                    modifier = Modifier.weight(1f).semantics {
                                        selected = date == day
                                        contentDescription = dayDesc
                                    }) {
                                    Column(Modifier.heightIn(min = 48.dp), verticalArrangement = Arrangement.Center,
                                        horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(date.dayOfMonth.toString(), color = when {
                                            date == day -> colors.onPrimary
                                            view == "Month" && date.month != day.month -> colors.onSurfaceVariant
                                            else -> colors.onSurface
                                        })
                                        if (count > 0) Spacer(Modifier.size(5.dp).background(LocalContentColor.current, CircleShape))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            val count = counts[day] ?: 0
            Text("$remindersLabel · $count", Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.titleMedium)
            TextButton({ onChange(LocalDate.now()) }) { Text(reminderLabel("Today")) }
        }
    }
}
