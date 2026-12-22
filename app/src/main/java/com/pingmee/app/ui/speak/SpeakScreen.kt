package com.pingmee.app.ui.speak

import com.pingmee.app.ui.theme.PingMeeIcons
import com.pingmee.app.ui.theme.CatalogIcon

import android.Manifest
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pingmee.app.R
import com.pingmee.app.alarm.AlarmScheduleReceipt
import com.pingmee.app.data.GUEST_OWNER
import com.pingmee.app.data.ReminderRepository
import com.pingmee.app.data.SpeakDraft
import com.pingmee.app.speak.GeminiLiveSession
import com.pingmee.app.speak.LiveTokenClient
import com.pingmee.app.ui.navigation.reminderClockFormatter
import com.pingmee.app.ui.navigation.resolveReminder24Hour
import com.pingmee.app.ui.theme.Glyph
import com.pingmee.app.ui.theme.PingMeeGradientPillButton
import com.pingmee.app.ui.theme.PingMeeSoftPillButton
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle
import java.time.format.FormatStyle
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpeakScreen(
    session: GeminiLiveSession?,
    owner: String,
    consumeTap: () -> Boolean,
    currentIdentity: suspend () -> LiveTokenClient.Identity?,
    onManualAdd: () -> Unit,
    onSignIn: () -> Unit,
    languageTag: String,
    voiceConsentGranted: Boolean,
    onGrantVoiceConsent: () -> Unit = {},
    modifier: Modifier = Modifier,
    draftRepository: ReminderRepository? = null,
    micWasRequested: Boolean = false,
    onMicRequested: () -> Unit = {},
    timeFormatMode: String = "12h",
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    var job by remember(session, owner) { mutableStateOf<Job?>(null) }
    val identity by rememberUpdatedState(currentIdentity)
    var permissionsDenied by rememberSaveable(owner) {
        mutableStateOf(micWasRequested &&
            context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
    }
    var settingsUnavailable by rememberSaveable(owner) { mutableStateOf(false) }
    // Permission results must belong to this tap, screen instance and owner.
    var requesting by remember(session, owner, languageTag, voiceConsentGranted, timeFormatMode) { mutableStateOf(false) }
    var reportingResponse by rememberSaveable { mutableStateOf(false) }
    var reportSaved by rememberSaveable { mutableStateOf(false) }
    val state = session?.state?.collectAsStateWithLifecycle()?.value ?: GeminiLiveSession.State.Idle
    val notice = session?.notice?.collectAsStateWithLifecycle()?.value
    val receipt = session?.receipt?.collectAsStateWithLifecycle()?.value
    val unsaved = session?.guestUnsaved?.collectAsStateWithLifecycle()?.value.orEmpty()
    val shift = session?.shift?.collectAsStateWithLifecycle()?.value
    val rawLevel = session?.level?.collectAsStateWithLifecycle()?.value ?: 0f
    val batch = session?.batchResult?.collectAsStateWithLifecycle()?.value?.takeIf { it.owner == owner }
    val activeDraftOwner = draftRepository?.activeOwner?.collectAsStateWithLifecycle(initialValue = null)?.value
    val draftFlow = remember(owner, draftRepository) { draftRepository?.observeSpeakDrafts(owner) }
    val guestFlow = remember(owner, draftRepository) {
        draftRepository?.takeIf { owner != GUEST_OWNER }?.observeSpeakDrafts(GUEST_OWNER)
    }
    val drafts = androidx.compose.runtime.key(owner) {
        draftFlow?.collectAsStateWithLifecycle(initialValue = emptyList())?.value.orEmpty()
    }.filter { it.ownerId == owner && activeDraftOwner == owner }
    val guestDrafts = androidx.compose.runtime.key(owner) {
        guestFlow?.collectAsStateWithLifecycle(initialValue = emptyList())?.value.orEmpty()
    }.filter { it.ownerId == GUEST_OWNER && activeDraftOwner == owner }
    var showDrafts by remember(owner) { mutableStateOf(false) }
    var includeGuest by remember(owner) { mutableStateOf(false) }
    var selectedDraft by remember(owner) { mutableStateOf<SpeakDraft?>(null) }
    var completedDraft by remember(owner) { mutableStateOf<GeminiLiveSession.ResultRow?>(null) }

    val listening = state == GeminiLiveSession.State.Listening
    val connecting = !listening && (
        state == GeminiLiveSession.State.Starting ||
            state == GeminiLiveSession.State.Buffering ||
            job != null
        )
    val capturing = state == GeminiLiveSession.State.Buffering || listening
    val signInBlocked = state == GeminiLiveSession.State.SignInRequired ||
        state == GeminiLiveSession.State.TrialExpired ||
        state == GeminiLiveSession.State.GuestSignInUnavailable
    val retry = state == GeminiLiveSession.State.ManualOnly ||
        state == GeminiLiveSession.State.BufferFull ||
        state == GeminiLiveSession.State.MicUnavailable ||
        state == GeminiLiveSession.State.QuotaReached ||
        state == GeminiLiveSession.State.ServiceDisabled

    fun start() {
        completedDraft = null
        if (job != null || session == null || !voiceConsentGranted ||
            !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) ||
            context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
        ) return
        job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                session.listen(owner, languageTag, identity, timeFormatMode)
            } finally {
                job = null
            }
        }
        job?.start()
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!requesting) return@rememberLauncherForActivityResult
        requesting = false
        permissionsDenied = !granted
        if (granted) start()
    }

    fun requestCapture() {
        if (session == null || requesting || !voiceConsentGranted ||
            !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            start()
        } else if (!permissionsDenied) {
            onMicRequested()
            requesting = true
            permission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun openMicSettings() {
        try {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}")))
        } catch (_: ActivityNotFoundException) {
            settingsUnavailable = true
        } catch (_: SecurityException) {
            settingsUnavailable = true
        }
    }

    // Navigation carries a one-shot tap. A restored screen or a resume carries none.
    LaunchedEffect(owner) {
        if (consumeTap()) requestCapture()
    }
    DisposableEffect(lifecycle, session, owner, languageTag, voiceConsentGranted) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                    permissionsDenied = false
                    settingsUnavailable = false
                }
            } else if (event == Lifecycle.Event.ON_STOP) {
                requesting = false
                job?.cancel()
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            job?.cancel()
        }
    }

    val showResult = job == null && !connecting && !capturing && shift == null &&
        (showDrafts || batch != null || unsaved.isNotEmpty() || completedDraft != null) &&
        (draftRepository == null || activeDraftOwner == owner)
    fun dismissResult() {
        showDrafts = false
        includeGuest = false
        completedDraft = null
        session?.clearNotice()
    }
    if (showResult && selectedDraft == null) {
        ModalBottomSheet(onDismissRequest = ::dismissResult) {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 490.dp).verticalScroll(rememberScrollState())
                    .padding(20.dp).testTag("speak_result_sheet"),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(stringResource(R.string.speak_result_title), style = MaterialTheme.typography.titleLarge)
                val saved = batch?.saved.orEmpty() + listOfNotNull(completedDraft)
                if (saved.isNotEmpty()) {
                    Text(stringResource(R.string.voice_receipt_saved, saved.size), style = MaterialTheme.typography.titleMedium)
                    saved.forEach { row ->
                        Text(row.title, style = MaterialTheme.typography.titleSmall)
                        val alert = when (row.alert) {
                            AlarmScheduleReceipt.EXACT, AlarmScheduleReceipt.ALARM_CLOCK ->
                                stringResource(R.string.alarm_exact_saved)
                            AlarmScheduleReceipt.INEXACT -> stringResource(R.string.alarm_inexact)
                            AlarmScheduleReceipt.BLOCKED, AlarmScheduleReceipt.FAILED ->
                                stringResource(R.string.speak_result_no_alert)
                            null -> stringResource(R.string.speak_result_alert_unverified)
                        }
                        Text(alert, style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (drafts.isNotEmpty() || (includeGuest && guestDrafts.isNotEmpty())) {
                    Text(stringResource(R.string.speak_local_drafts), style = MaterialTheme.typography.titleMedium)
                    (drafts + if (includeGuest) guestDrafts else emptyList()).forEach { draft ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(draft.title, Modifier.weight(1f))
                            TextButton(onClick = { selectedDraft = draft }) {
                                Text(stringResource(R.string.pm_edit))
                            }
                        }
                    }
                }
                if (guestDrafts.isNotEmpty() && !includeGuest) {
                    OutlinedButton(onClick = { includeGuest = true }) {
                        Text(stringResource(R.string.speak_review_guest_drafts))
                    }
                }
                val missing = batch?.unsaved.orEmpty().map { (_, title) ->
                    title ?: stringResource(R.string.speak_result_no_details)
                } + unsaved
                if (missing.isNotEmpty()) {
                    Text(stringResource(R.string.guest_voice_unsaved), style = MaterialTheme.typography.titleMedium)
                    missing.distinct().forEach { Text(it) }
                }
                if (batch?.unverified == true) Text(stringResource(R.string.speak_result_item_unverified))
                if (unsaved.isNotEmpty()) {
                    Text(stringResource(R.string.guest_voice_limit), style = MaterialTheme.typography.bodySmall)
                }
                if (receipt != null && (batch == null || receipt.isFamily)) {
                    SpeakReceiptCard(receipt = receipt, onDismiss = null, onReport = {
                        dismissResult()
                        reportSaved = false
                        reportingResponse = true
                    })
                }
                TextButton(onClick = ::dismissResult) {
                    Text(stringResource(R.string.speak_result_dismiss))
                }
            }
        }
    }
    val editing = selectedDraft
    if (editing != null && draftRepository != null && activeDraftOwner == owner) {
        SpeakDraftEditor(
            draft = editing,
            owner = owner,
            repository = draftRepository,
            timeFormatMode = timeFormatMode,
            onDismiss = { selectedDraft = null },
            onSaved = { title, alert ->
                completedDraft = GeminiLiveSession.ResultRow(editing.id, title, alert)
                selectedDraft = null
                showDrafts = true
            },
        )
    }

    shift?.let { request ->
        AlertDialog(
            onDismissRequest = { request.respond(false) },
            title = { Text(stringResource(R.string.voice_review)) },
            text = { Text(request.preview, Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = {
                Button(onClick = { request.respond(true) }) {
                    Text(stringResource(R.string.voice_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { request.respond(false) }) {
                    Text(stringResource(R.string.voice_cancel))
                }
            },
        )
    }

    if (reportingResponse) {
        ReportAiResponseDialog(
            onDismiss = { reportingResponse = false },
            onSubmit = {
                reportingResponse = false
                reportSaved = true
            },
            onEmailSupport = { reason, note ->
                reportingResponse = false
                reportSaved = true
                val body = buildString {
                    append("AI Response Report\nReason: ").append(reason)
                    if (note.isNotBlank()) append("\nNote: ").append(note.trim())
                }
                val mailUri = "mailto:support@pingmeeapp.in?subject=" +
                    Uri.encode("PingMee AI Report") + "&body=" + Uri.encode(body)
                runCatching { uriHandler.openUri(mailUri) }
            },
        )
    }

    val colors = MaterialTheme.colorScheme
    if (!voiceConsentGranted) {
        var consentChecked by rememberSaveable(owner) { mutableStateOf(false) }
        Box(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp), contentAlignment = Alignment.Center) {
            Surface(
                Modifier.widthIn(max = 460.dp).fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = colors.surface,
                border = BorderStroke(1.dp, colors.outlineVariant),
            ) {
                Column(
                    Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text(
                        stringResource(R.string.speak_consent_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface,
                    )
                    Text(
                        stringResource(R.string.speak_consent_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .toggleable(
                                value = consentChecked,
                                role = Role.Checkbox,
                                onValueChange = { consentChecked = it },
                            )
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Checkbox(checked = consentChecked, onCheckedChange = null)
                        Text(
                            stringResource(R.string.setup_cloud_ai_agree),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = colors.primary,
                        )
                    }
                    PingMeeGradientPillButton(
                        text = stringResource(R.string.setup_speak_agree_cta),
                        onClick = onGrantVoiceConsent,
                        enabled = consentChecked,
                    )
                    PingMeeSoftPillButton(
                        text = stringResource(R.string.speak_consent_manual),
                        modifier = Modifier.testTag("speak_manual_button"),
                        onClick = onManualAdd,
                        outlined = true,
                    )
                }
            }
        }
        return
    }
    val smoothLevel by animateFloatAsState(
        targetValue = if (capturing) rawLevel.coerceIn(0f, 1f) else 0f,
        animationSpec = tween(durationMillis = 90, easing = FastOutSlowInEasing),
        label = "speak_voice_level",
    )

    val statusPill = stringResource(when {
        session == null -> R.string.speak_unavailable
        permissionsDenied -> R.string.speak_mic
        requesting -> R.string.voice_starting
        signInBlocked -> R.string.auth_login
        state == GeminiLiveSession.State.QuotaReached || state == GeminiLiveSession.State.GuestDailyLimit -> R.string.speak_limit
        state == GeminiLiveSession.State.ServiceDisabled -> R.string.speak_paused
        listening -> R.string.voice_listening
        connecting -> R.string.speak_connecting
        state == GeminiLiveSession.State.ManualOnly -> R.string.speak_offline
        else -> R.string.speak_ready
    })

    val summary = when {
        session == null -> stringResource(R.string.voice_unavailable)
        permissionsDenied -> stringResource(R.string.voice_denied)
        requesting -> stringResource(R.string.voice_permission)
        state == GeminiLiveSession.State.BufferFull -> stringResource(R.string.voice_slow)
        state == GeminiLiveSession.State.MicUnavailable -> stringResource(R.string.voice_mic_error)
        state == GeminiLiveSession.State.GuestDailyLimit -> stringResource(R.string.guest_voice_limit)
        state == GeminiLiveSession.State.GuestSignInUnavailable ->
            stringResource(R.string.speak_guest_voice_unavailable)
        state == GeminiLiveSession.State.TrialExpired ->
            stringResource(R.string.speak_guest_trial_expired)
        state == GeminiLiveSession.State.SignInRequired ->
            stringResource(R.string.speak_sign_in_for_voice)
        state == GeminiLiveSession.State.QuotaReached ->
            stringResource(R.string.speak_voice_quota_reached)
        state == GeminiLiveSession.State.ServiceDisabled ->
            stringResource(R.string.speak_voice_service_disabled)
        state == GeminiLiveSession.State.ManualOnly -> stringResource(R.string.voice_offline)
        listening -> stringResource(R.string.voice_listening)
        connecting -> stringResource(R.string.voice_connecting)
        else -> stringResource(R.string.voice_prompt)
    }

    val action = stringResource(when {
        job != null -> if (capturing) R.string.voice_stop else R.string.voice_cancel
        permissionsDenied && !settingsUnavailable -> R.string.open_settings
        retry || settingsUnavailable -> R.string.voice_retry
        else -> R.string.voice_start
    })

    Column(
        modifier
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.Start,
    ) {

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.nav_speak),
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Bold,
                )
            }
            StatusBadge(
                label = statusPill,
                active = listening || connecting,
                modifier = Modifier.weight(1f, fill = false).testTag("speak_status_badge"),
            )
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("speak_hero_card"),
            shape = RoundedCornerShape(24.dp),
            color = colors.surfaceContainer,
            border = BorderStroke(
                width = 1.dp,
                color = if (listening || connecting) colors.secondary.copy(alpha = 0.45f)
                else colors.outlineVariant.copy(alpha = 0.65f),
            ),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                if (session != null && !signInBlocked) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        FlankingSoundBars(
                            active = capturing || connecting,
                            amplitude = smoothLevel,
                            mirrored = false,
                            modifier = Modifier
                                .weight(1f)
                                .height(56.dp),
                        )
                        GeminiVoiceOrb(
                            active = job != null,
                            connecting = connecting,
                            listening = listening,
                            amplitude = smoothLevel,
                            enabled = !requesting,
                            actionLabel = action,
                            onClick = {
                                when {
                                    job != null -> job?.cancel()
                                    permissionsDenied -> openMicSettings()
                                    else -> requestCapture()
                                }
                            },
                        )
                        FlankingSoundBars(
                            active = capturing || connecting,
                            amplitude = smoothLevel,
                            mirrored = true,
                            modifier = Modifier
                                .weight(1f)
                                .height(56.dp),
                        )
                    }
                    if (!requesting) {
                        Text(
                            text = if (shift != null) stringResource(R.string.voice_review) else action,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurface,
                            textAlign = TextAlign.Center,
                        )
                    }
                }

                if (session != null && !signInBlocked && (capturing || connecting)) {
                    GeminiVoiceWaveform(
                        amplitude = smoothLevel,
                        connecting = connecting,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("speak_waveform"),
                    )
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = summary,
                        modifier = Modifier
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                            .testTag("speak_status_text")
                            .semantics { liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                        color = colors.onSurfaceVariant,
                    )
                }
                if (voiceConsentGranted && permissionsDenied && !settingsUnavailable) {
                    TextButton(onClick = ::openMicSettings, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                        Text(stringResource(R.string.open_settings))
                    }
                }
            }
        }

        if (drafts.isNotEmpty() || guestDrafts.isNotEmpty()) {
            OutlinedButton(onClick = { showDrafts = true }, enabled = job == null) {
                Text(stringResource(R.string.speak_review_drafts))
            }
        }

        if (receipt != null && batch == null && unsaved.isEmpty()) {
            SpeakReceiptCard(
                receipt = receipt,
                onDismiss = { session.clearNotice() },
                onReport = {
                    reportSaved = false
                    reportingResponse = true
                },
                reportSaved = reportSaved,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("speak_receipt_card"),
            )
        } else if (batch == null && unsaved.isEmpty()) {
            notice?.let { receiptText ->
                SpeakReceiptCard(
                    receipt = GeminiLiveSession.SpeakReceipt(
                        badge = stringResource(R.string.nav_speak),
                        headline = receiptText.lineSequence().firstOrNull().orEmpty(),
                        items = receiptText.lineSequence().drop(1).filter { it.isNotBlank() }.toList(),
                    ),
                    onDismiss = { session.clearNotice() },
                    onReport = {
                        reportSaved = false
                        reportingResponse = true
                    },
                    reportSaved = reportSaved,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("speak_receipt_card"),
                )
            }
        }

        if (receipt == null && shift == null && session != null && state == GeminiLiveSession.State.Idle && job == null && !permissionsDenied && notice == null) {
            SpeakExamplePrompts()
        }

        val guestLimit = state == GeminiLiveSession.State.GuestDailyLimit || unsaved.isNotEmpty()
        if (signInBlocked || guestLimit) {
            PingMeeGradientPillButton(
                text = stringResource(R.string.auth_login),
                onClick = { job?.cancel(); onSignIn() },
                modifier = Modifier.testTag("speak_sign_in_button"),
            )
        }

        PingMeeSoftPillButton(
            text = stringResource(if (guestLimit) R.string.pm_add_task else R.string.voice_type),
            onClick = {
                job?.cancel()
                onManualAdd()
            },
            outlined = true,
            modifier = Modifier.testTag("speak_manual_button"),
        )
    }
}

@Composable
private fun SpeakDraftEditor(
    draft: SpeakDraft,
    owner: String,
    repository: ReminderRepository,
    timeFormatMode: String,
    onDismiss: () -> Unit,
    onSaved: (String, AlarmScheduleReceipt) -> Unit,
) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val use24Hour = resolveReminder24Hour(context, timeFormatMode)
    val clock = remember(locale, use24Hour) { reminderClockFormatter(locale, use24Hour) }
    val dateFormat = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
            .withLocale(locale)
            .withDecimalStyle(DecimalStyle.of(locale))
    }
    val scope = rememberCoroutineScope()
    var title by remember(draft.id) { mutableStateOf(draft.title) }
    var notes by remember(draft.id) { mutableStateOf(draft.notes) }
    var date by remember(draft.id) { mutableStateOf<LocalDate?>(null) }
    var time by remember(draft.id) { mutableStateOf<LocalTime?>(null) }
    var error by remember(draft.id) { mutableIntStateOf(0) }
    var saving by remember(draft.id) { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(stringResource(R.string.pm_edit_reminder)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title, onValueChange = { if (it.codePointCount(0, it.length) <= 120) title = it },
                    enabled = !saving, singleLine = true, label = { Text(stringResource(R.string.pm_title)) },
                )
                OutlinedTextField(
                    value = notes, onValueChange = { if (it.codePointCount(0, it.length) <= 1000) notes = it },
                    enabled = !saving, label = { Text(stringResource(R.string.pm_notes_optional)) },
                )
                OutlinedButton(enabled = !saving, onClick = {
                    val initial = date ?: LocalDate.now()
                    DatePickerDialog(context, { _, year, month, day -> date = LocalDate.of(year, month + 1, day) },
                        initial.year, initial.monthValue - 1, initial.dayOfMonth).show()
                }) {
                    Text(date?.format(dateFormat)
                        ?: stringResource(R.string.fam_date))
                }
                OutlinedButton(enabled = !saving, onClick = {
                    val initial = time ?: LocalTime.now()
                    TimePickerDialog(context, { _, hour, minute -> time = LocalTime.of(hour, minute) },
                        initial.hour, initial.minute, use24Hour).show()
                }) {
                    Text(time?.format(clock)
                        ?: stringResource(R.string.fam_time))
                }
                if (draft.ownerId != owner) Text(stringResource(R.string.speak_guest_draft_import_hint))
                if (error != 0) Text(stringResource(error), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            Button(enabled = !saving && title.isNotBlank() && date != null && time != null, onClick = {
                val whenLocal = LocalDateTime.of(requireNotNull(date), requireNotNull(time))
                val offset = ZoneId.systemDefault().rules.getValidOffsets(whenLocal).singleOrNull()
                if (offset == null || whenLocal.toInstant(offset).toEpochMilli() <= System.currentTimeMillis()) {
                    error = R.string.error_choose_future_time
                    return@Button
                }
                val name = title.trim()
                saving = true
                error = 0
                scope.launch {
                    try {
                        val alarm = repository.completeSpeakDraft(owner, draft, name, notes.trim(),
                            whenLocal, importGuest = draft.ownerId != owner)
                        onSaved(name, alarm)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        error = R.string.error_save_reminder
                    } finally {
                        saving = false
                    }
                }
            }) { Text(stringResource(R.string.pm_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !saving) { Text(stringResource(R.string.pm_cancel)) } },
    )
}

@Composable
private fun StatusBadge(
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val transition = rememberInfiniteTransition(label = "status_dot")
    val dotAlpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "dot_alpha",
    )
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = if (active) colors.primaryContainer else colors.surfaceVariant,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Canvas(Modifier.size(8.dp)) {
                drawCircle(
                    color = if (active) colors.primary.copy(alpha = dotAlpha) else colors.outline,
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (active) colors.onPrimaryContainer else colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun GeminiVoiceOrb(
    active: Boolean,
    connecting: Boolean,
    listening: Boolean,
    amplitude: Float,
    enabled: Boolean,
    actionLabel: String,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val transition = rememberInfiniteTransition(label = "gemini_orb_motion")
    val breathe by transition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2_100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "orb_breathe",
    )
    val orbitAngle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2_200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "orb_orbit",
    )

    Box(
        modifier = Modifier.size(192.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(192.dp)) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val baseRadius = size.minDimension / 2f
            val reactiveScale = when {
                listening -> 0.80f + (amplitude * 0.20f)
                connecting -> 0.86f
                else -> 0.78f * breathe
            }
            val glowRadius = (baseRadius * reactiveScale).coerceAtMost(baseRadius)

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        colors.primary.copy(alpha = if (listening) 0.34f + amplitude * 0.22f else 0.22f),
                        colors.tertiary.copy(alpha = if (listening) 0.20f else 0.12f),
                        colors.surface.copy(alpha = 0f),
                    ),
                    center = center,
                    radius = glowRadius,
                ),
                radius = glowRadius,
                center = center,
            )

            if (connecting || listening) {
                val ringRadius = baseRadius * (0.64f + if (listening) amplitude * 0.08f else 0.03f)
                rotate(degrees = orbitAngle, pivot = center) {
                    drawCircle(
                        brush = Brush.sweepGradient(
                            colors = listOf(
                                colors.primary,
                                colors.tertiary,
                                colors.secondary,
                                colors.primary,
                            ),
                            center = center,
                        ),
                        radius = ringRadius,
                        center = center,
                        style = Stroke(width = if (listening) 4.dp.toPx() else 3.dp.toPx()),
                    )
                }
            }
        }

        Surface(
            enabled = enabled,
            onClick = onClick,
            shape = CircleShape,
            color = colors.primary,
            contentColor = colors.onPrimary,
            shadowElevation = 2.dp,
            modifier = Modifier
                .size(104.dp)
                .testTag("speak_mic_button")
                .semantics { contentDescription = actionLabel },
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (active) {
                    CatalogIcon(
                        PingMeeIcons.Close,
                        contentDescription = null,
                        modifier = Modifier.size(40.dp),
                        tint = colors.onPrimary,
                    )
                } else {
                    Glyph("Speak", modifier = Modifier.size(44.dp), color = colors.onPrimary)
                }
            }
        }
    }
}

@Composable
private fun FlankingSoundBars(
    active: Boolean,
    amplitude: Float,
    mirrored: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val transition = rememberInfiniteTransition(label = "flanking_bars")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "flank_phase",
    )
    Canvas(modifier) {
        val weights = listOf(0.22f, 0.34f, 0.56f, 0.88f, 0.62f, 0.40f, 0.24f)
        val ordered = if (mirrored) weights.reversed() else weights
        val count = ordered.size
        val step = size.width / (count + 1)
        val barWidth = (step * 0.42f).coerceIn(3.dp.toPx(), 6.dp.toPx())
        val midY = size.height / 2f
        ordered.forEachIndexed { idx, baseWeight ->
            val wave = if (active) {
                val offset = sin(phase + idx * 0.85f) * 0.28f
                (baseWeight * (0.65f + amplitude * 0.6f) + offset).coerceIn(0.18f, 1f)
            } else {
                baseWeight * 0.85f
            }
            val barH = size.height * wave
            val x = step * (idx + 1)
            drawLine(
                color = colors.secondary.copy(alpha = if (active) 0.72f else 0.35f),
                start = Offset(x, midY - barH / 2f),
                end = Offset(x, midY + barH / 2f),
                strokeWidth = barWidth,
                cap = StrokeCap.Round,
            )
        }
    }
}

@Composable
private fun GeminiVoiceWaveform(
    amplitude: Float,
    connecting: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val transition = rememberInfiniteTransition(label = "gemini_waveform")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "wave_phase",
    )

    Canvas(modifier) {
        val width = size.width
        val midY = size.height / 2f
        val effectiveAmp = if (connecting) 0.28f else (0.20f + amplitude * 0.80f)
        val maxHeight = size.height * 0.44f * effectiveAmp
        val steps = 64

        val barCount = 24
        val slotWidth = width / barCount
        val barWidth = (slotWidth * 0.42f).coerceIn(3.dp.toPx(), 7.dp.toPx())
        for (idx in 0 until barCount) {
            val fraction = (idx + 0.5f) / barCount
            val envelope = sin(fraction * PI).toFloat()
            val harmonic = 0.45f + 0.55f * abs(sin(phase * 1.4f + idx * 0.52f)).toFloat()
            val barHalf = (maxHeight * harmonic * envelope).coerceAtLeast(4.dp.toPx())
            val x = idx * slotWidth + slotWidth / 2f
            drawLine(
                color = if (connecting) colors.secondary.copy(alpha = 0.45f)
                else colors.primary.copy(alpha = 0.28f + 0.48f * effectiveAmp),
                start = Offset(x, midY - barHalf),
                end = Offset(x, midY + barHalf),
                strokeWidth = barWidth,
                cap = StrokeCap.Round,
            )
        }

        fun drawWave(
            frequency: Float,
            phaseShift: Float,
            heightScale: Float,
            strokeWidthPx: Float,
            brush: Brush,
        ) {
            val path = Path()
            for (i in 0..steps) {
                val fraction = i / steps.toFloat()
                val x = fraction * width
                // Taper ends smoothly so the ribbon floats gracefully inside the card.
                val envelope = sin(fraction * PI).toFloat()
                val angle = (fraction * frequency * 2f * PI.toFloat()) + phase + phaseShift
                val y = midY + sin(angle) * maxHeight * heightScale * envelope
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(
                path = path,
                brush = brush,
                style = Stroke(width = strokeWidthPx, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }

        drawWave(
            frequency = 1.6f,
            phaseShift = 1.8f,
            heightScale = 0.65f,
            strokeWidthPx = 2.5.dp.toPx(),
            brush = Brush.horizontalGradient(
                listOf(
                    colors.secondary.copy(alpha = 0.15f),
                    colors.tertiary.copy(alpha = 0.55f),
                    colors.secondary.copy(alpha = 0.15f),
                ),
            ),
        )
        drawWave(
            frequency = 2.2f,
            phaseShift = 0.9f,
            heightScale = 0.85f,
            strokeWidthPx = 3.5.dp.toPx(),
            brush = Brush.horizontalGradient(
                listOf(
                    colors.primary.copy(alpha = 0.2f),
                    colors.secondary.copy(alpha = 0.8f),
                    colors.tertiary.copy(alpha = 0.8f),
                    colors.primary.copy(alpha = 0.2f),
                ),
            ),
        )
        drawWave(
            frequency = 1.9f,
            phaseShift = 0f,
            heightScale = 1.0f,
            strokeWidthPx = 4.5.dp.toPx(),
            brush = Brush.horizontalGradient(
                listOf(
                    colors.tertiary.copy(alpha = 0.25f),
                    colors.primary,
                    colors.tertiary,
                    colors.primary.copy(alpha = 0.25f),
                ),
            ),
        )
    }
}

@Composable
private fun SpeakReceiptCard(
    receipt: GeminiLiveSession.SpeakReceipt,
    onDismiss: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onReport: (() -> Unit)? = null,
    reportSaved: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val isDark = colors.background.luminance() < 0.5f
    val mintBg = if (isDark) Color(0xFF1F382E) else Color(0xFFE3F5ED)
    val mintInk = if (isDark) Color(0xFF90DFB9) else Color(0xFF1D6F4E)
    Surface(
        modifier = modifier,
        color = colors.surface,
        contentColor = colors.onSurface,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, colors.outlineVariant),
        shadowElevation = 2.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    modifier = Modifier.size(38.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = if (receipt.isFamily) colors.primaryContainer else mintBg,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Glyph(
                            if (receipt.isFamily) "Family" else "Check",
                            modifier = Modifier.size(18.dp),
                            color = if (receipt.isFamily) colors.primary else mintInk,
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (receipt.isFamily) colors.primaryContainer else mintBg,
                ) {
                    Text(
                        receipt.badge,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (receipt.isFamily) colors.onPrimaryContainer else mintInk,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = colors.secondaryContainer,
                ) {
                    Text(
                        stringResource(R.string.speak_ai_generated_badge),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSecondaryContainer,
                    )
                }
                Spacer(Modifier.weight(1f))
                if (onDismiss != null) {
                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        CatalogIcon(
                            PingMeeIcons.Close,
                            contentDescription = stringResource(R.string.voice_cancel),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
            Text(
                text = receipt.headline,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface,
            )
            if (receipt.items.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    receipt.items.forEachIndexed { idx, item ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = colors.surfaceContainerLow,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Glyph(
                                    name = if (idx == 0) "Events" else "Clock",
                                    modifier = Modifier.size(18.dp),
                                    color = colors.primary,
                                )
                                Text(
                                    text = item,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = colors.onSurface,
                                )
                            }
                        }
                    }
                }
            }
            receipt.note?.let { extra ->
                Text(
                    text = extra,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
            if (reportSaved) {
                Text(
                    text = stringResource(R.string.speak_report_saved),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.primary,
                )
            }
            if (onReport != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = onReport,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("speak_report_button"),
                    ) {
                        Text(stringResource(R.string.speak_report_action))
                    }
                }
            }
        }
    }
}

@Composable
private fun ReportAiResponseDialog(
    onDismiss: () -> Unit,
    onSubmit: () -> Unit,
    onEmailSupport: (String, String) -> Unit,
) {
    val reasons = listOf(
        stringResource(R.string.speak_report_reason_time),
        stringResource(R.string.speak_report_reason_family),
        stringResource(R.string.speak_report_reason_inaccurate),
        stringResource(R.string.speak_report_reason_inappropriate),
    )
    var selectedIdx by rememberSaveable { mutableIntStateOf(0) }
    var note by rememberSaveable { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.speak_report_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.speak_report_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Column(Modifier.selectableGroup()) {
                    reasons.forEachIndexed { idx, label ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .selectable(
                                    selected = selectedIdx == idx,
                                    role = Role.RadioButton,
                                    onClick = { selectedIdx = idx },
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = selectedIdx == idx, onClick = null)
                            Text(
                                text = label,
                                modifier = Modifier.padding(start = 8.dp),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(240) },
                    label = { Text(stringResource(R.string.speak_report_note_label)) },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 3,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onSubmit) {
                Text(stringResource(R.string.speak_report_submit))
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { onEmailSupport(reasons[selectedIdx], note) }) {
                    Text(stringResource(R.string.speak_report_email))
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.voice_cancel))
                }
            }
        },
    )
}

@Composable
private fun SpeakExamplePrompts() {
    val examples = listOf(
        stringResource(R.string.speak_medicine),
        stringResource(R.string.speak_schedule),
        stringResource(R.string.speak_move),
    )
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("speak_examples_card"),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.speak_try),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
            examples.forEach { sample ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = sample,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
        }
    }
}
