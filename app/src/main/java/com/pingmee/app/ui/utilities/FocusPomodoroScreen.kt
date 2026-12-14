package com.pingmee.app.ui.utilities

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject

data class FocusSessionLog(
    val id: String,
    val label: String,
    val minutes: Int,
    val dateIso: String,
)

private enum class PomodoroPreset(val label: String, val minutes: Int) {
    FOCUS("Focus 25m", 25),
    SHORT_BREAK("Break 5m", 5),
    LONG_BREAK("Long Break 15m", 15),
    DEEP_WORK("Deep 50m", 50),
}

private object FocusStore {
    private const val PREF_NAME = "pingmee_p2_utilities"

    private fun key(owner: String) = "focus_logs_${owner.ifBlank { "guest" }}"

    fun load(context: Context, owner: String): List<FocusSessionLog> {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(key(owner), null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        FocusSessionLog(
                            id = o.optString("id", UUID.randomUUID().toString()),
                            label = o.optString("label", "Focus"),
                            minutes = o.optInt("minutes", 25),
                            dateIso = o.optString("dateIso", LocalDate.now().toString()),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun save(context: Context, owner: String, logs: List<FocusSessionLog>) {
        val arr = JSONArray()
        logs.take(120).forEach { s ->
            arr.put(
                JSONObject()
                    .put("id", s.id)
                    .put("label", s.label)
                    .put("minutes", s.minutes)
                    .put("dateIso", s.dateIso),
            )
        }
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(key(owner), arr.toString())
            .apply()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FocusPomodoroScreen(
    owner: String,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val todayIso = remember { LocalDate.now().toString() }
    var logs by remember(owner) { mutableStateOf(FocusStore.load(context, owner)) }
    var preset by remember { mutableStateOf(PomodoroPreset.FOCUS) }
    var remainingSeconds by remember { mutableIntStateOf(PomodoroPreset.FOCUS.minutes * 60) }
    var running by remember { mutableStateOf(false) }
    var sessionLabel by remember { mutableStateOf("") }

    fun recordSession(minutesCompleted: Int) {
        if (minutesCompleted <= 0) return
        val next = listOf(
            FocusSessionLog(
                id = UUID.randomUUID().toString(),
                label = sessionLabel.trim().ifEmpty { preset.label },
                minutes = minutesCompleted,
                dateIso = todayIso,
            ),
        ) + logs
        logs = next
        FocusStore.save(context, owner, next)
    }

    LaunchedEffect(running, preset) {
        while (running && remainingSeconds > 0) {
            delay(1000L)
            remainingSeconds -= 1
            if (remainingSeconds == 0) {
                running = false
                recordSession(preset.minutes)
            }
        }
    }

    val totalSeconds = preset.minutes * 60
    val progress = ((totalSeconds - remainingSeconds).coerceAtLeast(0)).toFloat() / totalSeconds.toFloat()
    val mm = remainingSeconds / 60
    val ss = remainingSeconds % 60
    val formatted = String.format(Locale.ROOT, "%02d:%02d", mm, ss)
    val todayMinutes = logs.filter { it.dateIso == todayIso }.sumOf { it.minutes }
    val todaySessions = logs.count { it.dateIso == todayIso }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
        ) {
            Column(
                Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(preset.label, style = MaterialTheme.typography.titleMedium)
                Text(
                    formatted,
                    style = MaterialTheme.typography.displayMedium,
                    fontWeight = FontWeight.Bold,
                )
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            if (remainingSeconds == 0) remainingSeconds = preset.minutes * 60
                            running = !running
                        },
                    ) { Text(if (running) "Pause" else "Start") }
                    OutlinedButton(
                        onClick = {
                            running = false
                            remainingSeconds = preset.minutes * 60
                        },
                    ) { Text("Reset") }
                    if (running || remainingSeconds < totalSeconds) {
                        TextButton(
                            onClick = {
                                val elapsedMin = ((totalSeconds - remainingSeconds) / 60).coerceAtLeast(1)
                                running = false
                                remainingSeconds = preset.minutes * 60
                                recordSession(elapsedMin)
                            },
                        ) { Text("Log Now") }
                    }
                }
            }
        }

        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PomodoroPreset.entries.forEach { option ->
                FilterChip(
                    selected = preset == option,
                    onClick = {
                        running = false
                        preset = option
                        remainingSeconds = option.minutes * 60
                    },
                    label = { Text(option.label) },
                )
            }
        }

        OutlinedTextField(
            value = sessionLabel,
            onValueChange = { sessionLabel = it.take(60) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            label = { Text("What are you focusing on? (optional)") },
        )

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Today: $todayMinutes min · $todaySessions session(s)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                if (logs.isEmpty()) {
                    Text(
                        "Completed focus sessions will appear here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    logs.take(10).forEach { entry ->
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(entry.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text(
                                    "${entry.dateIso} · ${entry.minutes} min",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            TextButton(
                                onClick = {
                                    val next = logs.filterNot { it.id == entry.id }
                                    logs = next
                                    FocusStore.save(context, owner, next)
                                },
                            ) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                        }
                    }
                }
            }
        }
    }
}
