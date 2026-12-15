package com.pingmee.app.ui.utilities

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pingmee.app.ui.theme.Glyph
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

    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Focus", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        OutlinedTextField(
            value = sessionLabel,
            onValueChange = { sessionLabel = it.take(60) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(999.dp),
            leadingIcon = {
                Glyph("Quick Notes", modifier = Modifier.size(18.dp), color = colors.primary)
            },
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = colors.primaryContainer,
                unfocusedContainerColor = colors.primaryContainer,
                focusedBorderColor = colors.primary,
                unfocusedBorderColor = colors.outlineVariant,
            ),
            placeholder = { Text("What are you focusing on? (optional)") },
        )

        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PomodoroPreset.entries.forEach { option ->
                FilterChip(
                    selected = preset == option,
                    onClick = {
                        running = false
                        preset = option
                        remainingSeconds = option.minutes * 60
                    },
                    shape = RoundedCornerShape(999.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = colors.primary,
                        selectedLabelColor = colors.onPrimary,
                        containerColor = colors.surface,
                        labelColor = colors.onSurfaceVariant,
                    ),
                    label = { Text(option.label) },
                )
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.outlineVariant),
        ) {
            Column(
                Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Box(Modifier.size(204.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        progress = { 1f },
                        modifier = Modifier.size(204.dp),
                        color = colors.primaryContainer,
                        strokeWidth = 10.dp,
                        strokeCap = StrokeCap.Round,
                    )
                    CircularProgressIndicator(
                        progress = { if (running || remainingSeconds < totalSeconds) progress else 1f },
                        modifier = Modifier.size(204.dp),
                        color = colors.primary,
                        strokeWidth = 10.dp,
                        strokeCap = StrokeCap.Round,
                    )
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            formatted,
                            style = MaterialTheme.typography.displayMedium,
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurface,
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = colors.primaryContainer,
                            contentColor = colors.onPrimaryContainer,
                        ) {
                            Row(
                                Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Glyph("Clock", modifier = Modifier.size(14.dp), color = colors.onPrimaryContainer)
                                Text(
                                    if (running) "Focused" else "Ready",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
                Button(
                    onClick = {
                        if (remainingSeconds == 0) remainingSeconds = preset.minutes * 60
                        running = !running
                    },
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primary,
                        contentColor = colors.onPrimary,
                    ),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                ) {
                    if (running) {
                        Glyph("Clock", modifier = Modifier.size(18.dp), color = colors.onPrimary)
                    } else {
                        Canvas(Modifier.size(16.dp)) {
                            val path = Path().apply {
                                moveTo(size.width * 0.25f, size.height * 0.15f)
                                lineTo(size.width * 0.85f, size.height * 0.5f)
                                lineTo(size.width * 0.25f, size.height * 0.85f)
                                close()
                            }
                            drawPath(path, colors.onPrimary)
                        }
                    }
                    Text(if (running) " Pause" else " Start", fontWeight = FontWeight.SemiBold)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = {
                            running = false
                            remainingSeconds = preset.minutes * 60
                        },
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, colors.outlineVariant),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) {
                        Glyph("Clock", modifier = Modifier.size(16.dp), color = colors.primary)
                        Text(" Reset")
                    }
                    if (running || remainingSeconds < totalSeconds) {
                        TextButton(
                            onClick = {
                                val elapsedMin = ((totalSeconds - remainingSeconds) / 60).coerceAtLeast(1)
                                running = false
                                remainingSeconds = preset.minutes * 60
                                recordSession(elapsedMin)
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        ) { Text("Log Now", fontWeight = FontWeight.SemiBold) }
                    }
                }
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.outlineVariant),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Recent sessions",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "Today: $todayMinutes min · $todaySessions session(s)",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.primary,
                )
                if (logs.isEmpty()) {
                    Text(
                        "Completed focus sessions will appear here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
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
                                    color = colors.onSurfaceVariant,
                                )
                            }
                            IconButton(
                                onClick = {
                                    val next = logs.filterNot { it.id == entry.id }
                                    logs = next
                                    FocusStore.save(context, owner, next)
                                },
                                modifier = Modifier.size(40.dp).semantics { contentDescription = "Delete session" },
                            ) {
                                Canvas(Modifier.size(16.dp)) {
                                    val sw = size.width * 0.12f
                                    drawLine(colors.error, Offset(size.width * 0.22f, size.height * 0.22f), Offset(size.width * 0.78f, size.height * 0.78f), sw, StrokeCap.Round)
                                    drawLine(colors.error, Offset(size.width * 0.78f, size.height * 0.22f), Offset(size.width * 0.22f, size.height * 0.78f), sw, StrokeCap.Round)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
