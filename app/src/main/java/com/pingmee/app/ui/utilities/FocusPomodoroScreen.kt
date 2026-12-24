package com.pingmee.app.ui.utilities
import com.pingmee.app.R
import androidx.compose.ui.res.stringResource
import com.pingmee.app.ui.theme.EmptyState

import java.text.NumberFormat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pingmee.app.ui.theme.Glyph
import com.pingmee.app.ui.theme.PingMeeGradientPillButton
import com.pingmee.app.ui.theme.PingMeeSoftPillButton
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.format.DecimalStyle
import java.time.format.FormatStyle

private val focusIoScope = CoroutineScope(SupervisorJob() + UtilitiesIo.dispatcher)

private data class FocusDiscardRequest(val expected: FocusTimerState, val replacement: PomodoroPreset)
private const val FOCUS_HISTORY_PAGE_SIZE = 10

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
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    val locale = LocalConfiguration.current.locales[0]
    val fontScale = LocalDensity.current.fontScale
    val integers = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    val dateFormatter = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
            .withLocale(locale)
            .withDecimalStyle(DecimalStyle.of(locale))
    }
    var todayIso by remember(owner) { mutableStateOf(LocalDate.now().toString()) }
    var logs by remember(owner) { mutableStateOf<List<FocusSessionLog>>(emptyList()) }
    var timer by remember(owner) { mutableStateOf(FocusTimerState()) }
    var sessionLabelDraft by remember(owner) { mutableStateOf("") }
    var labelDirty by remember(owner) { mutableStateOf(false) }
    var loaded by remember(owner) { mutableStateOf(false) }
    var now by remember(owner) { mutableStateOf(System.currentTimeMillis()) }
    var mutating by remember(owner) { mutableStateOf(false) }
    var discardRequest by remember(owner) { mutableStateOf<FocusDiscardRequest?>(null) }
    var deleteRequest by remember(owner) { mutableStateOf<FocusSessionLog?>(null) }
    var visibleLimit by remember(owner) { mutableStateOf(FOCUS_HISTORY_PAGE_SIZE) }

    val latestDraft by rememberUpdatedState(sessionLabelDraft)
    val latestDirty by rememberUpdatedState(labelDirty)
    val latestLoaded by rememberUpdatedState(loaded)

    suspend fun syncWithStore(reloadLogs: Boolean = false, applyInitialLabel: Boolean = false) {
        val currentNow = System.currentTimeMillis()
        val previous = timer
        val result = withContext(UtilitiesIo.dispatcher) {
            val stored = FocusTimerStore.load(context, owner)
            // Use the same atomic completion path as boot, alarm, and worker deliveries.
            if (classifyFocusRestore(stored, currentNow) == FocusRestoreAction.DELIVER_OVERDUE) {
                stored.runId?.let { FocusTimerStore.deliver(context, owner, it, inForeground = true) }
            }
            val latestTimer = FocusTimerStore.load(context, owner)
            val completed = previous.runId != null && latestTimer.runId == null &&
                previous.endTimeEpochMs?.let { it <= currentNow } == true
            val latestLogs = if (reloadLogs || completed) {
                FocusTimerStore.loadLogs(context, owner)
            } else null
            latestTimer to latestLogs
        }
        now = currentNow
        todayIso = LocalDate.now().toString()
        timer = result.first
        if (applyInitialLabel || !labelDirty) {
            sessionLabelDraft = result.first.sessionLabel
            labelDirty = false
        }
        result.second?.let { logs = it }
        loaded = true
    }

    fun flushLabel() {
        val draft = sessionLabelDraft.take(60)
        labelDirty = false
        timer = timer.copy(sessionLabel = draft)
        focusIoScope.launch {
            FocusTimerStore.update(context, owner) { it.copy(sessionLabel = draft) }
        }
    }

    fun updateTimer(transform: (FocusTimerState) -> FocusTimerState) {
        if (!loaded || mutating) return
        mutating = true
        val draft = sessionLabelDraft.take(60)
        labelDirty = false
        scope.launch {
            try {
                val currentNow = System.currentTimeMillis()
                val pair = withContext(UtilitiesIo.dispatcher) {
                    val stored = FocusTimerStore.load(context, owner)
                    if (classifyFocusRestore(stored, currentNow) == FocusRestoreAction.DELIVER_OVERDUE) {
                        stored.runId?.let { FocusTimerStore.deliver(context, owner, it, inForeground = true) }
                    }
                    val updated = FocusTimerStore.update(context, owner) { state ->
                        transform(state.copy(sessionLabel = draft))
                    }
                    updated to FocusTimerStore.loadLogs(context, owner)
                }
                now = currentNow
                todayIso = LocalDate.now().toString()
                timer = pair.first
                logs = pair.second
            } finally {
                mutating = false
            }
        }
    }

    fun applyDiscard(request: FocusDiscardRequest) {
        updateTimer { current ->
            // Ignore a stale confirmation if another run has completed/started meanwhile.
            if (!request.expected.sameSessionAs(current)) current
            else FocusTimerState(preset = request.replacement, sessionLabel = current.sessionLabel)
        }
    }

    fun requestDiscard(replacement: PomodoroPreset) {
        if (!loaded || mutating) return
        val request = FocusDiscardRequest(timer, replacement)
        if (timer.hasUnloggedProgress(System.currentTimeMillis())) discardRequest = request
        else applyDiscard(request)
    }

    LaunchedEffect(owner) {
        syncWithStore(reloadLogs = true, applyInitialLabel = true)
    }

    DisposableEffect(owner, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && latestLoaded) {
                scope.launch { syncWithStore(reloadLogs = true) }
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            if (latestLoaded && latestDirty) {
                val draft = latestDraft.take(60)
                focusIoScope.launch {
                    FocusTimerStore.update(context, owner) { it.copy(sessionLabel = draft) }
                }
            }
        }
    }

    LaunchedEffect(owner, sessionLabelDraft, labelDirty, loaded) {
        if (!loaded || !labelDirty) return@LaunchedEffect
        delay(400L)
        val draft = sessionLabelDraft.take(60)
        val updated = withContext(UtilitiesIo.dispatcher) {
            FocusTimerStore.update(context, owner) { it.copy(sessionLabel = draft) }
        }
        timer = updated
        if (sessionLabelDraft.take(60) == draft) {
            labelDirty = false
        }
    }

    // Tick locally off cached endTimeEpochMs without hitting SharedPreferences every second.
    LaunchedEffect(owner, loaded, timer.endTimeEpochMs, timer.runId) {
        if (!loaded) return@LaunchedEffect
        val end = timer.endTimeEpochMs
        if (end == null) {
            while (true) {
                delay(30_000L)
                todayIso = LocalDate.now().toString()
            }
        } else {
            while (true) {
                val currentNow = System.currentTimeMillis()
                now = currentNow
                todayIso = LocalDate.now().toString()
                if (currentNow >= end) {
                    syncWithStore(reloadLogs = true)
                    if (timer.endTimeEpochMs != end) break
                    // A temporary storage error must not strand a due timer on the screen.
                    delay(1_500L)
                    continue
                }
                val remaining = focusRemainingMillis(end, currentNow)
                val delayMs = (remaining % 1000L).takeIf { it > 0L } ?: 1000L
                delay(delayMs.coerceAtMost(remaining))
            }
        }
    }

    val preset = timer.preset
    val running = timer.endTimeEpochMs != null
    val totalSeconds = preset.minutes * 60
    val remainingSeconds = focusDisplayedSeconds(timer.remainingAt(now))
    val progress = (totalSeconds - remainingSeconds).coerceAtLeast(0).toFloat() / totalSeconds.toFloat()
    val animatedProgress by animateFloatAsState(
        targetValue = if (running || remainingSeconds < totalSeconds) progress else 1f,
        animationSpec = tween(250),
        label = "focus_progress",
    )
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
            Text(stringResource(R.string.ui_focus), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.util_pomodoro), style = MaterialTheme.typography.bodySmall, color = colors.secondary)
        }

        BoxWithConstraints(
            Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            val ringSize = minOf(maxWidth, if (fontScale > 1.5f) 248.dp else 228.dp)
            val innerSize = (ringSize - 24.dp).coerceAtLeast(0.dp)
            Box(
                Modifier.size(ringSize),
                contentAlignment = Alignment.Center,
            ) {
            Box(
                Modifier
                    .size(innerSize)
                    .background(colors.surfaceContainer, CircleShape),
            )
            Canvas(Modifier.size(ringSize)) {
                val stroke = 12.dp.toPx()
                drawCircle(
                    color = colors.primaryContainer,
                    radius = (size.minDimension - stroke).coerceAtLeast(0f) / 2f,
                    style = Stroke(width = stroke),
                )
                if (animatedProgress > 0f) {
                    drawArc(
                        color = colors.secondary,
                        startAngle = -90f,
                        sweepAngle = 360f * animatedProgress,
                        useCenter = false,
                        topLeft = Offset(stroke / 2f, stroke / 2f),
                        size = Size((size.width - stroke).coerceAtLeast(0f), (size.height - stroke).coerceAtLeast(0f)),
                        style = Stroke(width = stroke, cap = StrokeCap.Round),
                    )
                }
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (fontScale <= 1.5f && ringSize >= 200.dp) {
                    HourglassArt()
                }
                Text(
                    formatted,
                    maxLines = 1,
                    style = (when {
                        fontScale > 2f || ringSize < 200.dp -> MaterialTheme.typography.headlineSmall
                        fontScale > 1.5f -> MaterialTheme.typography.headlineMedium
                        fontScale > 1.25f -> MaterialTheme.typography.displaySmall
                        else -> MaterialTheme.typography.displayLarge
                    }).merge(
                        TextStyle(fontFeatureSettings = "tnum"),
                    ),
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface,
                )
            }
            }
        }

        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        ) {
            PomodoroPreset.entries.forEach { option ->
                val selected = preset == option
                Surface(
                    onClick = { if (preset != option) requestDiscard(option) },
                    enabled = loaded && !mutating,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("focus_preset_" + option.name.lowercase(java.util.Locale.ROOT)),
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
            enabled = loaded && !mutating,
            modifier = Modifier.testTag("focus_start_pause"),
            onClick = {
                val expected = timer
                updateTimer { state ->
                    if (!expected.sameSessionAs(state)) state else {
                        val instant = System.currentTimeMillis()
                        if (state.endTimeEpochMs != null) state.pause(instant) else state.start(instant)
                    }
                }
            },
            leadingContent = {
                Glyph(if (running) "Pause" else "Play", Modifier.size(20.dp), Color.White)
            },
        )

        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PingMeeSoftPillButton(
                text = stringResource(R.string.ui_reset),
                modifier = Modifier.testTag("focus_reset"),
                enabled = loaded && !mutating,
                onClick = { requestDiscard(preset) },
                leadingContent = {
                    Glyph("Clock", modifier = Modifier.size(16.dp), color = colors.primary)
                },
            )
            if (running || remainingSeconds in 1 until totalSeconds) {
                TextButton(
                    enabled = loaded && !mutating,
                    onClick = {
                        if (mutating) return@TextButton
                        mutating = true
                        val draft = sessionLabelDraft.take(60)
                        labelDirty = false
                        scope.launch {
                            try {
                                val currentNow = System.currentTimeMillis()
                                val snapshot = withContext(UtilitiesIo.dispatcher) {
                                    val stored = FocusTimerStore.load(context, owner)
                                    if (classifyFocusRestore(stored, currentNow) == FocusRestoreAction.DELIVER_OVERDUE) {
                                        stored.runId?.let { FocusTimerStore.deliver(context, owner, it, inForeground = true) }
                                    } else {
                                        FocusTimerStore.update(context, owner) { it.copy(sessionLabel = draft) }
                                        FocusTimerStore.logAndReset(context, owner, currentNow)
                                    }
                                    FocusTimerStore.load(context, owner) to FocusTimerStore.loadLogs(context, owner)
                                }
                                now = currentNow
                                todayIso = LocalDate.now().toString()
                                timer = snapshot.first
                                logs = snapshot.second
                            } finally {
                                mutating = false
                            }
                        }
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.ui_log), fontWeight = FontWeight.SemiBold) }
            }
        }

        OutlinedTextField(
            value = sessionLabelDraft,
            enabled = loaded && !mutating,
            onValueChange = { label ->
                sessionLabelDraft = label.take(60)
                labelDirty = true
            },
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { focusState ->
                    if (!focusState.isFocused && loaded && labelDirty) flushLabel()
                },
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
                    "${stringResource(R.string.pm_today)} · $todayMinutes ${stringResource(R.string.ui_minutes)} · ${stringResource(R.string.pm_completed)}: $todaySessions",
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
                    logs.take(visibleLimit).forEachIndexed { index, entry ->
                        if (index > 0) HorizontalDivider(color = colors.outlineVariant)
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
                                onClick = { deleteRequest = entry },
                                enabled = loaded && !mutating,
                                modifier = Modifier.size(48.dp).testTag("focus_delete_" + entry.id)
                                    .semantics { contentDescription = deleteLabel },
                            ) {
                                Glyph("Delete", Modifier.size(20.dp), colors.error)
                            }
                        }
                    }
                    if (logs.size > visibleLimit) {
                        TextButton(
                            onClick = { visibleLimit += FOCUS_HISTORY_PAGE_SIZE },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("focus_show_more"),
                        ) { Text(stringResource(R.string.util_show_more)) }
                    }
                }
            }
        }
    }

    discardRequest?.let { request ->
        AlertDialog(
            onDismissRequest = { discardRequest = null },
            title = { Text(stringResource(R.string.util_focus_discard_title)) },
            text = { Text(stringResource(R.string.util_focus_discard_body)) },
            modifier = Modifier.testTag("focus_discard_dialog"),
            confirmButton = {
                TextButton(
                    onClick = { discardRequest = null; applyDiscard(request) },
                    modifier = Modifier.testTag("focus_discard_confirm"),
                ) { Text(stringResource(R.string.voice_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { discardRequest = null }, modifier = Modifier.testTag("focus_discard_cancel")) {
                    Text(stringResource(R.string.pm_cancel))
                }
            },
        )
    }

    deleteRequest?.let { request ->
        AlertDialog(
            onDismissRequest = { deleteRequest = null },
            title = { Text(stringResource(R.string.util_focus_delete_session)) },
            modifier = Modifier.testTag("focus_delete_dialog"),
            confirmButton = {
                TextButton(
                    onClick = {
                        deleteRequest = null
                        scope.launch {
                            logs = withContext(UtilitiesIo.dispatcher) {
                                FocusTimerStore.deleteLog(context, owner, request.id)
                                FocusTimerStore.loadLogs(context, owner)
                            }
                        }
                    },
                    modifier = Modifier.testTag("focus_delete_confirm"),
                ) { Text(deleteLabel, color = colors.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleteRequest = null }, modifier = Modifier.testTag("focus_delete_cancel")) {
                    Text(stringResource(R.string.pm_cancel))
                }
            },
        )
    }
}
