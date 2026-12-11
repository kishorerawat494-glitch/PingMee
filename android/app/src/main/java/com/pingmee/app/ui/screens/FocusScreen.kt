package com.pingmee.app.ui.screens

import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.pingmee.app.R
import com.pingmee.app.ui.AppLocale
import com.pingmee.app.ui.data.*
import java.text.NumberFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val presets = listOf(15, 25, 45)
private val focusCategories = listOf("Work" to R.string.pm_work, "Study" to R.string.pm_study,
    "Coding" to R.string.pm_focus_coding, "Reading" to R.string.pm_focus_reading, "Calm" to R.string.pm_focus_calm)

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun FocusScreen(store: NativeUtilityStore?, back: () -> Unit) = key(store?.scope) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val appContext = context.applicationContext
    val jobScope = rememberCoroutineScope()
    val repository = remember(store) { store?.let(::FocusRepository) }
    var snapshot by remember(repository) { mutableStateOf<FocusSessionState?>(null) }
    var error by remember(repository) { mutableStateOf<UtilityError?>(null) }
    var busy by remember(repository) { mutableStateOf(false) }
    var clock by remember(repository) { mutableStateOf(focusClock(appContext)) }
    var minutes by rememberSaveable { mutableIntStateOf(25) }
    var category by rememberSaveable { mutableStateOf(focusCategories.first().first) }
    var custom by rememberSaveable { mutableStateOf(false) }
    var customText by rememberSaveable { mutableStateOf("") }
    var categoriesOpen by remember { mutableStateOf(false) }
    val locale = AppLocale.locale(context)
    val integers = remember(locale) { NumberFormat.getIntegerInstance(locale).apply { isGroupingUsed = false } }
    val secondsFormat = remember(locale) {
        NumberFormat.getIntegerInstance(locale).apply { isGroupingUsed = false; minimumIntegerDigits = 2 }
    }

    suspend fun load() {
        val repo = repository ?: return
        busy = true
        try {
            snapshot = withContext(Dispatchers.IO) { repo.reconcile(focusClock(appContext)) }
            error = null
        } catch (e: UtilityException) {
            if (e.kind == UtilityError.ACCOUNT) snapshot = null
            error = e.kind
        } finally {
            busy = false
        }
    }

    LaunchedEffect(repository) { load() }
    val run = snapshot?.active
    LaunchedEffect(lifecycleOwner, repository, run, error) {
        if (run?.running != true || error != null) return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val epoch = focusClock(appContext)
            while (true) {
                clock = epoch.copy(elapsedMs = SystemClock.elapsedRealtime(), wallMs = System.currentTimeMillis())
                if (run.shouldPauseAfterBoot(clock) || run.remaining(clock) == 0L) {
                    if (!busy) { load(); break }
                }
                delay(250)
            }
        }
    }
    fun act(action: FocusAction) {
        val repo = repository ?: return
        if (busy) return // This timer control is already disabled until its pending action settles.
        val expected = run
        busy = true
        jobScope.launch {
            try {
                val now = focusClock(appContext)
                clock = now
                snapshot = withContext(Dispatchers.IO) { repo.change(expected, action, now, minutes, category) }
                error = null
            } catch (e: UtilityException) {
                if (e.kind == UtilityError.ACCOUNT) snapshot = null
                error = e.kind
            } finally {
                busy = false
            }
        }
    }

    val history = remember(snapshot?.history) { snapshot?.history.orEmpty().sortedByDescending { it.finishedAt } }
    val stateReady = snapshot != null && error == null
    val clockAvailable = clock.boot != null
    Scaffold(topBar = { UtilityReviewHeader(R.string.pm_focus_title, R.drawable.pm_nav_focus, back) }) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (repository == null) item { Text(stringResource(R.string.pm_focus_sign_in)) }
            if (busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            error?.let { failure -> item {
                Text(utilityErrorText(failure), color = MaterialTheme.colorScheme.error)
                TextButton(enabled = !busy, onClick = { jobScope.launch { load() } }) {
                    Text(stringResource(R.string.pm_refresh))
                }
            } }
            if (stateReady) {
                if (run == null) {
                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            presets.forEach { preset ->
                                FilterChip(selected = minutes == preset, enabled = !busy,
                                    onClick = { minutes = preset }, modifier = Modifier.weight(1f),
                                    label = { Text(stringResource(R.string.pm_focus_minutes, integers.format(preset))) })
                            }
                        }
                    }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(enabled = !busy, onClick = {
                                customText = integers.format(minutes)
                                custom = true
                            }) { Text(stringResource(R.string.pm_focus_custom)) }
                            Box {
                                OutlinedButton(enabled = !busy, onClick = { categoriesOpen = true }) {
                                    Text(focusCategoryLabel(category))
                                }
                                DropdownMenu(expanded = categoriesOpen, onDismissRequest = { categoriesOpen = false }) {
                                    focusCategories.forEach { (value, res) ->
                                        DropdownMenuItem(text = { Text(stringResource(res)) },
                                            onClick = { category = value; categoriesOpen = false })
                                    }
                                }
                            }
                        }
                    }
                }
                item {
                    UtilityReviewCard {
                        Column(Modifier.fillMaxWidth().padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            val duration = run?.durationMs ?: minutes * 60_000L
                            val left = run?.remaining(clock) ?: duration
                            val seconds = (left + 999L) / 1_000L
                            Box(Modifier.size(184.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(progress = { (left.toDouble() / duration).toFloat().coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxSize(), strokeWidth = 9.dp,
                                    trackColor = MaterialTheme.colorScheme.surfaceVariant)
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(stringResource(R.string.pm_focus_countdown,
                                        integers.format(seconds / 60), secondsFormat.format(seconds % 60)),
                                        fontFamily = homeTitle, style = MaterialTheme.typography.displayMedium)
                                    Text(stringResource(when {
                                        run == null -> R.string.pm_ready
                                        run.running -> R.string.pm_focus_running
                                        else -> R.string.pm_focus_paused
                                    }))
                                }
                            }
                            if (run != null) Text(focusCategoryLabel(run.category))
                            if (!clockAvailable && run?.running != true) Text(stringResource(R.string.pm_focus_clock_unavailable))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(enabled = !busy && (clockAvailable || run?.running == true),
                                    onClick = { act(when {
                                        run == null -> FocusAction.START
                                        run.running -> FocusAction.PAUSE
                                        else -> FocusAction.RESUME
                                    }) }) {
                                    Text(stringResource(when {
                                        run == null -> R.string.pm_focus_start
                                        run.running -> R.string.pm_focus_pause
                                        else -> R.string.pm_focus_resume
                                    }))
                                }
                                OutlinedButton(enabled = run != null && !busy, onClick = { act(FocusAction.RESET) }) {
                                    Text(stringResource(R.string.pm_focus_reset))
                                }
                            }
                        }
                    }
                }
                item { Text(stringResource(R.string.pm_focus_history), style = MaterialTheme.typography.titleMedium) }
                if (history.isEmpty()) item { Text(stringResource(R.string.pm_focus_empty)) }
                items(history, key = { it.id }) { result ->
                    ListItem(headlineContent = { Text(focusCategoryLabel(result.category)) },
                        supportingContent = { Text(ReminderRepository.dueText(context, result.finishedAt)) },
                        trailingContent = {
                            Text(stringResource(R.string.pm_focus_minutes,
                                integers.format((result.durationMs + 30_000L) / 60_000L)))
                        })
                }
            }
        }
    }
    if (custom && stateReady && run == null) {
        val normalized = customText.map { it.digitToIntOrNull() }.takeIf { digits -> digits.all { it != null } }
            ?.joinToString("")?.toIntOrNull()
        AlertDialog(onDismissRequest = { custom = false },
            title = { Text(stringResource(R.string.pm_focus_custom)) },
            text = { OutlinedTextField(customText, { if (it.length <= 4 && it.all(Char::isDigit)) customText = it },
                label = { Text(stringResource(R.string.pm_focus_duration_input)) }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)) },
            confirmButton = { TextButton(enabled = normalized != null && normalized in 1..FocusSessionState.MAX_MINUTES,
                onClick = { minutes = requireNotNull(normalized); custom = false }) {
                Text(stringResource(R.string.pm_focus_apply))
            } },
            dismissButton = { TextButton(onClick = { custom = false }) { Text(stringResource(R.string.pm_cancel)) } })
    }
}

@Composable private fun focusCategoryLabel(category: String): String =
    focusCategories.firstOrNull { it.first == category }?.second?.let { stringResource(it) } ?: category
