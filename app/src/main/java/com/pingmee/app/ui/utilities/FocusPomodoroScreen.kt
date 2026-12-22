package com.pingmee.app.ui.utilities
import com.pingmee.app.R
import androidx.compose.ui.res.stringResource
import com.pingmee.app.ui.theme.EmptyState

import java.text.NumberFormat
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
import androidx.compose.ui.platform.LocalConfiguration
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
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay
import java.time.format.DecimalStyle
import java.time.format.FormatStyle

data class FocusSessionLog(
    val id: String,
    val label: String,
    val minutes: Int,
    val dateIso: String,
    val preset: String? = null,
    val awaySeconds: Long = 0L,
    val leaveCount: Int = 0,
)

internal fun formatAwayDuration(
    seconds: Long,
    locale: java.util.Locale,
    secFormat: String = "%1\$ss",
    minSecFormat: String = "%1\$sm %2\$ss",
): String {
    val safe = seconds.coerceAtLeast(0L)
    val integers = NumberFormat.getIntegerInstance(locale)
    val mins = safe / 60L
    val secs = safe % 60L
    return if (mins > 0L) {
        String.format(locale, minSecFormat, integers.format(mins), integers.format(secs))
    } else {
        String.format(locale, secFormat, integers.format(secs))
    }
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

@Composable
fun FocusPomodoroScreen(
    owner: String,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current.applicationContext
    val locale = LocalConfiguration.current.locales[0]
    val integers = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    val dateFormatter = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
            .withLocale(locale)
            .withDecimalStyle(DecimalStyle.of(locale))
    }
    var todayIso by remember(owner) { mutableStateOf(LocalDate.now().toString()) }
    var logs by remember(owner) { mutableStateOf(FocusTimerStore.loadLogs(context, owner)) }
    var timer by remember(owner) { mutableStateOf(FocusTimerStore.load(context, owner)) }
    var now by remember(owner) { mutableStateOf(System.currentTimeMillis()) }

    fun refresh(reloadLogs: Boolean = false) {
        now = System.currentTimeMillis()
        todayIso = LocalDate.now().toString()
        val previous = timer
        val stored = FocusTimerStore.load(context, owner)
        val id = stored.runId
        val finished = id != null && FocusTimerStore.finishIfDue(context, owner, id, now)
        if (finished) {
            playFocusCompletionChime()
        }
        val completedInBackground = previous.runId != null &&
            stored.runId == null &&
            previous.endTimeEpochMs?.let { it <= now } == true
        timer = if (finished) FocusTimerStore.load(context, owner) else stored
        if (reloadLogs || finished || completedInBackground) {
            logs = FocusTimerStore.loadLogs(context, owner)
        }
    }

    fun updateTimer(transform: (FocusTimerState) -> FocusTimerState) {
        refresh()
        timer = FocusTimerStore.update(context, owner, transform)
    }

    LaunchedEffect(owner, timer.runId) {
        while (true) {
            refresh()
            val remaining = timer.remainingAt(now)
            val delayMs = if (timer.endTimeEpochMs == null) 30_000L else (remaining % 1000L).takeIf { it > 0 } ?: 1000L
            delay(delayMs)
        }
    }

    val preset = timer.preset
    val running = timer.endTimeEpochMs != null
    val totalSeconds = preset.minutes * 60
    val remainingSeconds = focusDisplayedSeconds(timer.remainingAt(now))
    val progress = (totalSeconds - remainingSeconds).coerceAtLeast(0).toFloat() / totalSeconds.toFloat()
    val formatted = String.format(locale, "%02d:%02d", remainingSeconds / 60, remainingSeconds % 60)
    val todayMinutes = integers.format(logs.filter { it.dateIso == todayIso }.sumOf { it.minutes })
    val todaySessions = integers.format(logs.count { it.dateIso == todayIso })

    val colors = MaterialTheme.colorScheme
    val deleteLabel = stringResource(R.string.pm_delete)
    val durationSecFormat = stringResource(R.string.util_duration_sec)
    val durationMinSecFormat = stringResource(R.string.util_duration_min_sec)
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(R.string.ui_focus), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.util_pomodoro), style = MaterialTheme.typography.bodySmall, color = colors.secondary)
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
                        updateTimer { state ->
                            if (state.preset == option) state
                            else FocusTimerState(preset = option, sessionLabel = state.sessionLabel)
                        }
                    },
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.heightIn(min = 48.dp),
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
                updateTimer { state ->
                    val instant = System.currentTimeMillis()
                    if (state.endTimeEpochMs != null) state.pause(instant) else state.start(instant)
                }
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
                    updateTimer { state -> FocusTimerState(preset = state.preset, sessionLabel = state.sessionLabel) }
                },
                leadingContent = {
                    Glyph("Clock", modifier = Modifier.size(16.dp), color = colors.primary)
                },
            )
            if (running || remainingSeconds in 1 until totalSeconds) {
                TextButton(
                    onClick = {
                        refresh()
                        FocusTimerStore.logAndReset(context, owner, System.currentTimeMillis())
                        refresh(reloadLogs = true)
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.ui_log), fontWeight = FontWeight.SemiBold) }
            }
        }

        OutlinedTextField(
            value = timer.sessionLabel,
            onValueChange = { label ->
                timer = FocusTimerStore.update(context, owner) { it.copy(sessionLabel = label.take(60)) }
            },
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
                if (timer.leaveCount > 0 || timer.awaySeconds > 0L) {
                    Text(
                        stringResource(
                            R.string.focus_away_summary,
                            integers.format(timer.leaveCount),
                            formatAwayDuration(timer.awaySeconds, locale, durationSecFormat, durationMinSecFormat),
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.secondary,
                    )
                }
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
                                val label = if (entry.preset == null) utilityLabel(entry.label)
                                    else entry.label.ifBlank {
                                        utilityLabel(PomodoroPreset.entries.firstOrNull { it.name == entry.preset }?.label ?: "Focus")
                                    }
                                val date = remember(entry.dateIso, dateFormatter) {
                                    runCatching { LocalDate.parse(entry.dateIso).format(dateFormatter) }.getOrDefault(entry.dateIso)
                                }
                                Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text(
                                    "$date · ${integers.format(entry.minutes)} ${stringResource(R.string.ui_minutes)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant,
                                )
                                if (entry.leaveCount > 0 || entry.awaySeconds > 0L) {
                                    Text(
                                        stringResource(
                                            R.string.focus_away_summary,
                                            integers.format(entry.leaveCount),
                                            formatAwayDuration(entry.awaySeconds, locale, durationSecFormat, durationMinSecFormat),
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.secondary,
                                    )
                                }
                            }
                            IconButton(
                                onClick = {
                                    FocusTimerStore.deleteLog(context, owner, entry.id)
                                    refresh(reloadLogs = true)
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
