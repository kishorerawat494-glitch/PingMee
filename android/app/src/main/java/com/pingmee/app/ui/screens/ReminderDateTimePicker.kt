package com.pingmee.app.ui.screens

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pingmee.app.R
import com.pingmee.app.ui.data.ReminderRepository
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

private enum class Picker { Date, Time }

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun ReminderDateTimePicker(
    date: LocalDate,
    time: LocalTime? = null,
    onDate: (LocalDate) -> Unit,
    onTime: ((LocalTime) -> Unit)? = null,
    enabled: Boolean = true,
) {
    val context = LocalContext.current
    var picker by remember { mutableStateOf<Picker?>(null) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { picker = Picker.Date }, enabled = enabled) {
            Text(ReminderRepository.dateText(context, date))
        }
        if (time != null && onTime != null) OutlinedButton(onClick = { picker = Picker.Time }, enabled = enabled) {
            Text(ReminderRepository.timeText(context, time))
        }
    }

    when (picker) {
        Picker.Date -> {
            val calendar = rememberDatePickerState(
                initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            )
            DatePickerDialog(
                onDismissRequest = { picker = null },
                confirmButton = {
                    TextButton(
                        enabled = enabled && calendar.selectedDateMillis != null,
                        onClick = {
                            calendar.selectedDateMillis?.let { selected ->
                                onDate(Instant.ofEpochMilli(selected).atZone(ZoneOffset.UTC).toLocalDate())
                            }
                            picker = null
                        },
                    ) { Text(stringResource(R.string.pm_set_date)) }
                },
                dismissButton = {
                    TextButton(onClick = { picker = null }) { Text(stringResource(R.string.pm_cancel)) }
                },
            ) { DatePicker(calendar, showModeToggle = false) }
        }
        Picker.Time -> {
            if (time == null || onTime == null) return
            val clock = rememberTimePickerState(time.hour, time.minute, DateFormat.is24HourFormat(context))
            AlertDialog(
                onDismissRequest = { picker = null },
                title = { Text(stringResource(R.string.pm_choose_time)) },
                text = { TimePicker(clock) },
                confirmButton = {
                    TextButton(enabled = enabled, onClick = {
                        onTime(LocalTime.of(clock.hour, clock.minute))
                        picker = null
                    }) { Text(stringResource(R.string.pm_set_time)) }
                },
                dismissButton = {
                    TextButton(onClick = { picker = null }) { Text(stringResource(R.string.pm_cancel)) }
                },
            )
        }
        null -> Unit
    }
}
