package com.pingmee.app.ui.utilities
import com.pingmee.app.R
import androidx.compose.ui.res.stringResource
import com.pingmee.app.ui.theme.EmptyState

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pingmee.app.ui.theme.Glyph
import com.pingmee.app.ui.theme.PingMeeGradientPillButton
import com.pingmee.app.ui.theme.PingMeeSoftPillButton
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
    FOCUS("Focus", 25),
    SHORT_BREAK("Short break", 5),
    LONG_BREAK("Long break", 15),
}

@Composable
private fun HourglassArt(modifier: Modifier = Modifier.size(44.dp)) {
    val colors = MaterialTheme.colorScheme
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        // Top & bottom caps
        drawRoundRect(colors.secondary, Offset(w * 0.22f, h * 0.08f), Size(w * 0.56f, h * 0.12f), CornerRadius(w * 0.06f))
        drawRoundRect(colors.secondary, Offset(w * 0.22f, h * 0.80f), Size(w * 0.56f, h * 0.12f), CornerRadius(w * 0.06f))
        // Glass bulbs
        val glass = Path().apply {
            moveTo(w * 0.28f, h * 0.20f)
            lineTo(w * 0.72f, h * 0.20f)
            lineTo(w * 0.53f, h * 0.50f)
            lineTo(w * 0.72f, h * 0.80f)
            lineTo(w * 0.28f, h * 0.80f)
            lineTo(w * 0.47f, h * 0.50f)
            close()
        }
        drawPath(glass, colors.primaryContainer)
        drawPath(glass, colors.secondary, style = Stroke(w * 0.05f))
    }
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
    val deleteLabel = stringResource(R.string.pm_delete)
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(R.string.ui_focus), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
            Text("Pomodoro", style = MaterialTheme.typography.bodySmall, color = colors.secondary)
        }

        Box(
            Modifier.size(228.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .size(204.dp)
                    .background(colors.surfaceContainer, CircleShape),
            )
            Canvas(Modifier.size(228.dp)) {
                val stroke = 12.dp.toPx()
                drawCircle(
                    color = colors.primaryContainer,
                    style = Stroke(width = stroke),
                )
                val sweep = 360f * if (running || remainingSeconds < totalSeconds) progress else 1f
                drawArc(
                    color = colors.secondary,
                    startAngle = -90f,
                    sweepAngle = sweep,
                    useCenter = false,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HourglassArt()
                Text(
                    formatted,
                    style = (if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.25f)
                        MaterialTheme.typography.displaySmall else MaterialTheme.typography.displayLarge).merge(
                        TextStyle(fontFeatureSettings = "tnum"),
                    ),
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface,
                )
            }
        }

        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        ) {
            PomodoroPreset.entries.forEach { option ->
                val selected = preset == option
                Surface(
                    onClick = {
                        running = false
                        preset = option
                        remainingSeconds = option.minutes * 60
                    },
                    shape = RoundedCornerShape(999.dp),
                    color = if (selected) colors.primary else colors.surfaceContainer,
                    contentColor = if (selected) colors.onPrimary else colors.onSurface,
                    border = if (selected) null else BorderStroke(1.dp, colors.outlineVariant),
                ) {
                    Row(
                        Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (selected) {
                            Glyph("Check", modifier = Modifier.size(14.dp), color = colors.onPrimary)
                        }
                        Text(utilityLabel(option.label), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        PingMeeGradientPillButton(
            text = if (running) stringResource(R.string.ui_pause) else stringResource(R.string.ui_start),
            onClick = {
                if (remainingSeconds == 0) remainingSeconds = preset.minutes * 60
                running = !running
            },
            leadingContent = {
                if (running) {
                    Glyph("Clock", modifier = Modifier.size(18.dp), color = Color.White)
                } else {
                    Canvas(Modifier.size(16.dp)) {
                        val path = Path().apply {
                            moveTo(size.width * 0.25f, size.height * 0.15f)
                            lineTo(size.width * 0.85f, size.height * 0.5f)
                            lineTo(size.width * 0.25f, size.height * 0.85f)
                            close()
                        }
                        drawPath(path, Color.White)
                    }
                }
            },
        )

        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PingMeeSoftPillButton(
                text = stringResource(R.string.ui_reset),
                modifier = Modifier.widthIn(min = 148.dp, max = 180.dp),
                onClick = {
                    running = false
                    remainingSeconds = preset.minutes * 60
                },
                leadingContent = {
                    Glyph("Clock", modifier = Modifier.size(16.dp), color = colors.primary)
                },
            )
            if (running || remainingSeconds < totalSeconds) {
                TextButton(
                    onClick = {
                        val elapsedMin = ((totalSeconds - remainingSeconds) / 60).coerceAtLeast(1)
                        running = false
                        remainingSeconds = preset.minutes * 60
                        recordSession(elapsedMin)
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.ui_log), fontWeight = FontWeight.SemiBold) }
            }
        }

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
                focusedContainerColor = colors.surfaceContainer,
                unfocusedContainerColor = colors.surfaceContainer,
                focusedBorderColor = colors.primary,
                unfocusedBorderColor = colors.outlineVariant,
            ),
            placeholder = { Text(stringResource(R.string.ui_session_label)) },
        )

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.outlineVariant),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.ui_recent_sessions),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "${stringResource(R.string.pm_today)} · $todayMinutes ${stringResource(R.string.ui_minutes)} · $todaySessions",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.primary,
                )
                if (logs.isEmpty()) {
                    EmptyState("Focus", stringResource(R.string.ui_no_sessions))
                } else {
                    logs.take(10).forEach { entry ->
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(utilityLabel(entry.label), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text(
                                    "${entry.dateIso} · ${entry.minutes} ${stringResource(R.string.ui_minutes)}",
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
                                modifier = Modifier.size(48.dp).semantics { contentDescription = deleteLabel },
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
