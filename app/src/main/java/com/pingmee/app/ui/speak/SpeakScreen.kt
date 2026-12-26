package com.pingmee.app.ui.speak

import com.pingmee.app.ui.theme.PingMeeIcons
import com.pingmee.app.ui.theme.CatalogIcon

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.core.app.ActivityCompat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.core.MutableTransitionState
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider

import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pingmee.app.R
import com.pingmee.app.alarm.AlarmScheduleReceipt
import com.pingmee.app.data.GUEST_OWNER
import com.pingmee.app.data.ReminderRepository
import com.pingmee.app.data.SpeakDraft
import com.pingmee.app.data.UserPrefs
import com.pingmee.app.data.completedSpeakDraftReminderId
import com.pingmee.app.speak.GeminiLiveSession
import com.pingmee.app.speak.LiveTokenClient
import com.pingmee.app.ui.navigation.reminderClockFormatter
import com.pingmee.app.ui.navigation.resolveReminder24Hour
import com.pingmee.app.ui.theme.Glyph
import com.pingmee.app.ui.theme.Art
import com.pingmee.app.ui.theme.PingMeeGradientPillButton
import com.pingmee.app.ui.theme.PingMeeSoftPillButton
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle
import java.time.format.FormatStyle
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import com.pingmee.app.util.AppLog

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
    onEditReminder: ((String) -> Unit)? = null,
    voiceStyle: String = "Auto",
    onSpeakVoiceChanged: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    val identity by rememberUpdatedState(currentIdentity)
    var micRequestedLocal by rememberSaveable(owner) { mutableStateOf(micWasRequested) }
    var micEverDenied by rememberSaveable(owner) {
        mutableStateOf(micWasRequested &&
            context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
    }
    val hasMicPermission = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    var permissionsDenied by rememberSaveable(owner) {
        mutableStateOf(!hasMicPermission && micWasRequested &&
            (activity == null || !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.RECORD_AUDIO)))
    }
    var settingsUnavailable by rememberSaveable(owner) { mutableStateOf(false) }
    // Permission results must belong to this tap, screen instance and owner.
    var requesting by remember(session, owner, languageTag, voiceConsentGranted, timeFormatMode, voiceStyle) { mutableStateOf(false) }
    var reportingResponse by rememberSaveable(owner) { mutableStateOf(false) }
    var reportSaved by rememberSaveable(owner) { mutableStateOf(false) }
    var draftSavingId by remember(owner) { mutableStateOf<String?>(null) }
    var draftSaveError by remember(owner) { mutableIntStateOf(0) }
    val sessionRunning = session?.isRunning?.collectAsStateWithLifecycle()?.value == true
    val speaking = session?.isSpeaking?.collectAsStateWithLifecycle()?.value == true
    val startupFailure = session?.startupFailed?.collectAsStateWithLifecycle()?.value == true
    val state = session?.state?.collectAsStateWithLifecycle()?.value ?: GeminiLiveSession.State.Idle
    val resultOwner = session?.resultOwner?.collectAsStateWithLifecycle()?.value
    val notice = session?.notice?.collectAsStateWithLifecycle()?.value?.takeIf { resultOwner == owner }
    val receipt = session?.receipt?.collectAsStateWithLifecycle()?.value?.takeIf { resultOwner == owner }
    val unsaved = session?.guestUnsaved?.collectAsStateWithLifecycle()?.value.orEmpty().takeIf { resultOwner == owner }.orEmpty()
    val shift = session?.shift?.collectAsStateWithLifecycle()?.value?.takeIf { resultOwner == owner }
    val batch = session?.batchResult?.collectAsStateWithLifecycle()?.value?.takeIf { it.owner == owner && resultOwner == owner }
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
    val reminderFlow = remember(owner, draftRepository) { draftRepository?.reminders(owner) }
    val editableIds = androidx.compose.runtime.key(owner) {
        reminderFlow?.collectAsStateWithLifecycle(initialValue = emptyList())?.value.orEmpty()
    }.filter { it.owner == owner && !it.done && activeDraftOwner == owner }.mapTo(mutableSetOf()) { it.id }
    var showDrafts by rememberSaveable(owner) { mutableStateOf(false) }
    var includeGuest by rememberSaveable(owner) { mutableStateOf(false) }
    var selectedDraftId by rememberSaveable(owner) { mutableStateOf<String?>(null) }
    val selectedDraft = (drafts + if (includeGuest) guestDrafts else emptyList()).firstOrNull { it.id == selectedDraftId }
    var completedDraftData by rememberSaveable(owner) { mutableStateOf<ArrayList<String>?>(null) }
    val completedDraft = completedDraftData?.takeIf { it.size == 5 && it[0] == owner }?.let {
        GeminiLiveSession.ResultRow(it[1], it[2], runCatching { AlarmScheduleReceipt.valueOf(it[3]) }.getOrNull(), it[4].toLongOrNull())
    }
    fun rememberCompletedDraft(row: GeminiLiveSession.ResultRow?) {
        completedDraftData = row?.let { arrayListOf(owner, it.id, it.title, it.alert?.name.orEmpty(), it.dueAt?.toString().orEmpty()) }
    }
    var showVoicePicker by rememberSaveable(owner) { mutableStateOf(false) }
    LaunchedEffect(sessionRunning, voiceConsentGranted, owner) {
        if (sessionRunning || !voiceConsentGranted) showVoicePicker = false
    }
    if (showVoicePicker && !sessionRunning && voiceConsentGranted) {
        SpeakVoicePicker(voiceStyle, { style ->
            showVoicePicker = false
            onSpeakVoiceChanged(style)
        }, { showVoicePicker = false })
    }

    // The first audio frame is already captured while the socket opens.
    // The microphone can buffer opening words before Gemini acknowledges setup.
    // Do not advertise a connected listening session until frames can be sent.
    val listening = state == GeminiLiveSession.State.Listening
    val connecting = !listening && !speaking && (state == GeminiLiveSession.State.Starting || sessionRunning)
    val capturing = listening || state == GeminiLiveSession.State.Buffering
    val signInBlocked = state == GeminiLiveSession.State.SignInRequired ||
        state == GeminiLiveSession.State.TrialExpired ||
        state == GeminiLiveSession.State.GuestSignInUnavailable
    val connectionRetry = startupFailure || state == GeminiLiveSession.State.ManualOnly ||
        state == GeminiLiveSession.State.BufferFull || state == GeminiLiveSession.State.MicUnavailable ||
        state == GeminiLiveSession.State.ServiceDisabled || state == GeminiLiveSession.State.ClockChanged
    val quotaBlocked = state == GeminiLiveSession.State.QuotaReached || state == GeminiLiveSession.State.GuestDailyLimit
    val retry = connectionRetry

    fun start() {
        rememberCompletedDraft(null)
        if (sessionRunning || session == null || !voiceConsentGranted ||
            !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) ||
            context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
        ) return
        session.start(owner, languageTag, identity, timeFormatMode, voiceStyle = voiceStyle)
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!requesting) return@rememberLauncherForActivityResult
        requesting = false
        if (granted) {
            micEverDenied = false
            permissionsDenied = false
            start()
        } else {
            micEverDenied = true
            val canAskAgain = activity != null &&
                ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.RECORD_AUDIO)
            permissionsDenied = !canAskAgain
        }
    }

    fun requestCapture() {
        if (session == null || requesting || !voiceConsentGranted ||
            !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            micEverDenied = false
            permissionsDenied = false
            start()
        } else if (!permissionsDenied) {
            requesting = true
            try {
                permission.launch(Manifest.permission.RECORD_AUDIO)
                micRequestedLocal = true
                onMicRequested()
            } catch (failure: Exception) {
                AppLog.w("SpeakScreen", "requestMic", failure)
                requesting = false
            }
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
    var startAfterConsent by remember(owner, lifecycle) { mutableStateOf(false) }
    LaunchedEffect(owner, lifecycle, session, voiceConsentGranted, startAfterConsent) {
        if (!voiceConsentGranted || session == null) return@LaunchedEffect
        // A navigation tap may compose before RESUMED. Do not consume it until
        // capture can start. Disposing the screen cancels this one-shot wait.
        lifecycle.currentStateFlow.first { it == Lifecycle.State.DESTROYED || it.isAtLeast(Lifecycle.State.RESUMED) }
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && (consumeTap() || startAfterConsent)) {
            startAfterConsent = false
            requestCapture()
        }
    }
    DisposableEffect(lifecycle, session, owner, languageTag, voiceConsentGranted) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                    micEverDenied = false
                    permissionsDenied = false
                    settingsUnavailable = false
                } else if (micRequestedLocal && activity != null &&
                    !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.RECORD_AUDIO) &&
                    micEverDenied
                ) {
                    permissionsDenied = true
                }
            } else if (event == Lifecycle.Event.ON_STOP) {
                startAfterConsent = false
                requesting = false
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            // Keep an active Speak session alive across in-app navigation; MainActivity.onStop()
            // shuts off the mic when leaving the app.
            lifecycle.removeObserver(observer)
        }
    }

    var dismissWhenStopped by rememberSaveable(owner) { mutableStateOf(false) }
    LaunchedEffect(sessionRunning, dismissWhenStopped) {
        if (!sessionRunning && dismissWhenStopped) {
            session?.clearNotice()
            dismissWhenStopped = false
        }
    }
    val showResult = !dismissWhenStopped && !sessionRunning && !connecting && !capturing && shift == null &&
        (batch != null || unsaved.isNotEmpty() || completedDraft != null || receipt != null) &&
        (draftRepository == null || activeDraftOwner == owner)
    fun dismissResult() {
        showDrafts = false
        includeGuest = false
        rememberCompletedDraft(null)
        reportSaved = false
        session?.clearNotice()
    }
    fun dismissDraftReview() {
        showDrafts = false
        includeGuest = false
    }
    BackHandler(voiceConsentGranted && shift == null && selectedDraft == null &&
        !reportingResponse && !sessionRunning && (showDrafts || showResult)) {
        if (showDrafts) dismissDraftReview() else dismissResult()
    }
    val editing = selectedDraft
    if (editing != null && draftRepository != null && activeDraftOwner == owner) {
        SpeakDraftEditor(
            draft = editing,
            owner = owner,
            timeFormatMode = timeFormatMode,
            saving = draftSavingId == editing.id,
            errorRes = if (draftSavingId == editing.id || draftSaveError != 0) draftSaveError else 0,
            onClearError = { draftSaveError = 0 },
            onDismiss = {
                draftSaveError = 0
                selectedDraftId = null
            },
            onSave = { name, notesText, whenLocal ->
                draftSavingId = editing.id
                draftSaveError = 0
                scope.launch {
                    try {
                        val alarm = draftRepository.completeSpeakDraft(
                            owner, editing, name, notesText, whenLocal,
                            importGuest = editing.ownerId != owner,
                        )
                        session?.clearNotice()
                        rememberCompletedDraft(completedSpeakDraftRow(completedSpeakDraftReminderId(owner, editing.id), name, alarm, whenLocal))
                        selectedDraftId = null
                        dismissDraftReview()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: com.pingmee.app.data.GuestVoiceLimit) {
                        draftSaveError = R.string.guest_voice_limit
                    } catch (_: Exception) {
                        draftSaveError = R.string.error_save_reminder
                    } finally {
                        if (draftSavingId == editing.id) draftSavingId = null
                    }
                }
            },
        )
    }

    shift?.let { request ->
        SpeakConfirmDialog(request)
    }

    if (reportingResponse) {
        ReportAiResponseDialog(
            onDismiss = { reportingResponse = false },
            onEmailSupport = { reason, note ->
                val body = buildString {
                    append("AI Response Report\nReason: ").append(reason)
                    if (note.isNotBlank()) append("\nNote: ").append(note.trim())
                }
                val mailIntent = Intent(Intent.ACTION_SENDTO).apply {
                    data = Uri.parse(
                        "mailto:support@pingmeeapp.in?subject=" +
                            Uri.encode("PingMee AI Report") + "&body=" + Uri.encode(body),
                    )
                }
                val launched = runCatching { context.startActivity(mailIntent) }.isSuccess
                if (launched) {
                    reportingResponse = false
                    reportSaved = true
                }
                launched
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
                        onClick = {
                            startAfterConsent = true
                            onGrantVoiceConsent()
                        },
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
    if (showDrafts && !sessionRunning && activeDraftOwner == owner) {
        SpeakDraftReviewPanel(
            drafts = drafts,
            guestDrafts = guestDrafts,
            includeGuest = includeGuest,
            onReviewGuest = { includeGuest = true },
            onEditDraft = { selectedDraftId = it.id },
            onDismiss = ::dismissDraftReview,
            modifier = modifier,
        )
        return
    }
    if (showResult) {
        SpeakResultSheet(
            saved = batch?.saved.orEmpty() + listOfNotNull(completedDraft),
            receipt = receipt,
            timeFormatMode = timeFormatMode,
            onDismiss = ::dismissResult,
            reportSaved = reportSaved,
            onReport = { reportSaved = false; reportingResponse = true },
            modifier = modifier,
            editableIds = editableIds,
            onEditReminder = onEditReminder?.let { open -> { id: String ->
                dismissResult()
                open(id)
            } },
            onReviewDrafts = if (drafts.isNotEmpty() || guestDrafts.isNotEmpty()) {
                { showDrafts = true }
            } else null,
        ) {
            val missing = batch?.unsaved.orEmpty().map { (_, title) ->
                title ?: stringResource(R.string.speak_result_no_details)
            } + unsaved
            if (missing.isNotEmpty()) {
                Text(stringResource(R.string.guest_voice_unsaved), style = MaterialTheme.typography.titleMedium)
                missing.distinct().forEach { Text(it) }
            }
            if (batch?.unverified == true) Text(stringResource(R.string.speak_result_item_unverified))
            if (unsaved.isNotEmpty()) Text(stringResource(R.string.guest_voice_limit), style = MaterialTheme.typography.bodySmall)
            if (batch != null && batch.saved.isEmpty() && batch.unsaved.isEmpty() &&
                !batch.unverified && receipt == null && completedDraft == null && drafts.isNotEmpty()) {
                Text(stringResource(R.string.voice_receipt_more), style = MaterialTheme.typography.bodySmall)
            }
        }
        return
    }
    val statusPill = stringResource(when {
        session == null -> R.string.speak_unavailable
        permissionsDenied || micEverDenied -> R.string.speak_mic
        requesting -> R.string.voice_starting
        signInBlocked -> R.string.auth_login
        state == GeminiLiveSession.State.QuotaReached || state == GeminiLiveSession.State.GuestDailyLimit -> R.string.speak_limit
        state == GeminiLiveSession.State.ServiceDisabled -> R.string.speak_paused
        state == GeminiLiveSession.State.ClockChanged -> R.string.voice_retry
        speaking -> R.string.speak_voice_speaking
        listening -> R.string.voice_listening
        connecting -> R.string.speak_connecting
        startupFailure || state == GeminiLiveSession.State.ManualOnly -> R.string.speak_offline
        state == GeminiLiveSession.State.BufferFull || state == GeminiLiveSession.State.MicUnavailable -> R.string.voice_retry
        else -> R.string.speak_ready
    })

    val summary = when {
        session == null -> stringResource(R.string.voice_unavailable)
        permissionsDenied -> stringResource(R.string.voice_denied)
        micEverDenied -> stringResource(R.string.voice_permission)
        requesting -> stringResource(R.string.voice_permission)
        state == GeminiLiveSession.State.BufferFull -> stringResource(R.string.voice_slow)
        state == GeminiLiveSession.State.MicUnavailable -> stringResource(R.string.voice_mic_error)
        state == GeminiLiveSession.State.ClockChanged -> stringResource(R.string.voice_receipt_review)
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
        startupFailure || state == GeminiLiveSession.State.ManualOnly -> stringResource(R.string.voice_offline)
        state == GeminiLiveSession.State.Buffering -> stringResource(R.string.speak_connecting)
        speaking -> stringResource(R.string.speak_voice_speaking)
        listening -> stringResource(R.string.voice_listening)
        connecting -> stringResource(R.string.speak_connecting)
        else -> stringResource(R.string.voice_prompt)
    }

    val action = stringResource(when {
        sessionRunning -> if (capturing) R.string.voice_stop else R.string.voice_cancel
        quotaBlocked -> R.string.speak_limit
        permissionsDenied && !settingsUnavailable -> R.string.open_settings
        retry || settingsUnavailable -> R.string.voice_retry
        else -> R.string.voice_start
    })

    // Full-height B listening layout. Errors, consent, and retry stay in their
    // original paths so a running transport cannot hide actionable information.
    if (sessionRunning && session != null && !signInBlocked && !quotaBlocked &&
        !connectionRetry && !permissionsDenied && !micEverDenied && !requesting
    ) {
        BoxWithConstraints(modifier.fillMaxSize()) {
            val hasLiveResult = !dismissWhenStopped &&
                (batch?.saved.orEmpty().isNotEmpty() || receipt != null || unsaved.isNotEmpty())
            val ribbonHeight = if (hasLiveResult) 88.dp else (maxHeight * 0.43f).coerceIn(104.dp, 280.dp)
            val topSpace = if (hasLiveResult) 0.dp else (maxHeight * 0.12f).coerceIn(12.dp, 80.dp)
            Column(
                Modifier.fillMaxSize().padding(vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Scroll the content, not the Stop/Cancel control. The result
                // sheet stays reachable on short or large-font screens.
                Column(
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                        .testTag("speak_hero_card"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    StatusBadge(
                        label = statusPill,
                        active = listening || speaking || connecting,
                        speaking = speaking,
                        announceStatus = true,
                        modifier = Modifier.testTag("speak_status_badge"),
                    )
                    Spacer(Modifier.height(topSpace))
                    ImmersiveSpeakRibbon(
                        session = session,
                        capturing = capturing,
                        speaking = speaking,
                        modifier = Modifier.fillMaxWidth().height(ribbonHeight)
                            .testTag("speak_waveform"),
                    )
                    if (!dismissWhenStopped && shift == null &&
                        (batch?.saved.orEmpty().isNotEmpty() || receipt?.committed == true)) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                            SpeakResultSheet(
                                saved = batch?.saved.orEmpty(),
                                receipt = receipt,
                                timeFormatMode = timeFormatMode,
                                embedded = true,
                                onDismiss = {
                                    dismissWhenStopped = true
                                    session.requestStop()
                                },
                            )
                        }
                    } else if (receipt != null && !dismissWhenStopped) {
                        SpeakReceiptCard(
                            receipt = receipt,
                            onDismiss = { session.clearNotice() },
                            onReport = { reportSaved = false; reportingResponse = true },
                            reportSaved = reportSaved,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)
                                .testTag("speak_receipt_card"),
                        )
                    }
                    if (unsaved.isNotEmpty()) {
                        PingMeeGradientPillButton(
                            text = stringResource(R.string.auth_login),
                            onClick = { session.requestStop(); onSignIn() },
                            modifier = Modifier.padding(horizontal = 20.dp).testTag("speak_sign_in_button"),
                        )
                    }
                }
                Column(
                    Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Button(
                        onClick = { session.requestStop() },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                            .testTag("speak_mic_button").semantics { contentDescription = action },
                    ) {
                        Text(if (shift != null) stringResource(R.string.voice_review) else action,
                            style = MaterialTheme.typography.labelLarge)
                    }
                    // Keep the original manual fallback accessible without
                    // competing with the primary voice control.
                    TextButton(
                        onClick = { session.requestStop(); onManualAdd() },
                        modifier = Modifier.testTag("speak_manual_button"),
                    ) {
                        Text(stringResource(if (unsaved.isNotEmpty()) R.string.pm_add_task else R.string.voice_type))
                    }
                }
            }
        }
        return
    }

    Column(
        modifier
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.Start,
    ) {

        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), horizontalArrangement = if (sessionRunning) Arrangement.Center else Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            if (!sessionRunning) {
                OutlinedButton(onClick = { showVoicePicker = true }, enabled = !requesting && session != null,
                    modifier = Modifier.weight(1f, fill = false).testTag("speak_voice_selector")) {
                    Text(stringResource(R.string.speak_voice_selector) + ": " + speakVoiceLabel(voiceStyle))
                }
            }
            StatusBadge(
                label = statusPill,
                active = listening || speaking || connecting,
                speaking = speaking,
                announceStatus = summary == statusPill,
                modifier = Modifier.testTag("speak_status_badge"),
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
                color = if (speaking) colors.tertiary.copy(alpha = 0.65f)
                else if (listening || connecting) colors.secondary.copy(alpha = 0.45f)
                else colors.outlineVariant.copy(alpha = 0.65f),
            ),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (session != null && !signInBlocked) {
                    SpeakVoiceVisuals(
                        session = session,
                        active = sessionRunning,
                        connecting = connecting,
                        capturing = capturing,
                        speaking = speaking,
                        enabled = !requesting && (!quotaBlocked || sessionRunning),
                        showActionLabel = !requesting && !(connectionRetry && !sessionRunning),
                        actionLabel = if (shift != null) stringResource(R.string.voice_review) else action,
                        buttonDescription = action,
                        onClick = {
                            when {
                                sessionRunning -> session.requestStop()
                                quotaBlocked -> Unit
                                permissionsDenied -> openMicSettings()
                                else -> requestCapture()
                            }
                        },
                    )
                }

                if (summary != statusPill) Surface(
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
                if (state == GeminiLiveSession.State.ServiceDisabled && voiceStyle != "Auto" && !sessionRunning) {
                    Text(stringResource(R.string.speak_voice_try_auto), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
                if (connectionRetry && !sessionRunning && voiceConsentGranted && !permissionsDenied && session == null) {
                    Button(onClick = ::requestCapture, modifier = Modifier.testTag("speak_retry_button")) {
                        Text(stringResource(R.string.voice_retry))
                    }
                }
                if (voiceConsentGranted && permissionsDenied && !settingsUnavailable) {
                    TextButton(onClick = ::openMicSettings, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                        Text(stringResource(R.string.open_settings))
                    }
                }
            }
        }

        if (!sessionRunning && (drafts.isNotEmpty() || guestDrafts.isNotEmpty())) {
            OutlinedButton(onClick = { showDrafts = true }) {
                Text(stringResource(R.string.speak_review_drafts))
            }
        }

        if (sessionRunning && !dismissWhenStopped && shift == null &&
            (batch?.saved.orEmpty().isNotEmpty() || receipt?.committed == true)) {
            SpeakResultSheet(
                saved = batch?.saved.orEmpty(),
                receipt = receipt,
                timeFormatMode = timeFormatMode,
                embedded = true,
                onDismiss = {
                    dismissWhenStopped = true
                    session?.requestStop()
                },
            )
        } else if (!showResult && receipt != null && !dismissWhenStopped) {
            SpeakReceiptCard(
                receipt = receipt,
                onDismiss = { session?.clearNotice() },
                onReport = { reportSaved = false; reportingResponse = true },
                reportSaved = reportSaved,
                modifier = Modifier.fillMaxWidth().testTag("speak_receipt_card"),
            )
        }

        if (receipt == null && shift == null && session != null && state == GeminiLiveSession.State.Idle && !sessionRunning && !permissionsDenied && notice == null) {
            SpeakExamplePrompts()
        }

        val guestLimit = state == GeminiLiveSession.State.GuestDailyLimit || unsaved.isNotEmpty()
        if (signInBlocked || guestLimit) {
            PingMeeGradientPillButton(
                text = stringResource(R.string.auth_login),
                onClick = { session?.requestStop(); onSignIn() },
                modifier = Modifier.testTag("speak_sign_in_button"),
            )
        }

        PingMeeSoftPillButton(
            text = stringResource(if (guestLimit) R.string.pm_add_task else R.string.voice_type),
            onClick = {
                session?.requestStop()
                onManualAdd()
            },
            outlined = true,
            modifier = Modifier.testTag("speak_manual_button"),
        )
    }
}

internal fun completedSpeakDraftRow(id: String, title: String, alarm: AlarmScheduleReceipt, whenLocal: LocalDateTime): GeminiLiveSession.ResultRow {
    val zone = ZoneId.systemDefault()
    val offset = requireNotNull(zone.rules.getValidOffsets(whenLocal).singleOrNull())
    return GeminiLiveSession.ResultRow(id, title, alarm, whenLocal.toInstant(offset).toEpochMilli())
}

/**
 * Compatibility name for existing tests. This is an in-page, bottom-entering result panel,
 * not a ModalBottomSheet. Keep actual committed rows separate from fallback receipts.
 */
@Composable
internal fun SpeakResultSheet(
    saved: List<GeminiLiveSession.ResultRow>,
    receipt: GeminiLiveSession.SpeakReceipt?,
    timeFormatMode: String,
    onDismiss: () -> Unit,
    reportSaved: Boolean = false,
    onReport: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    editableIds: Set<String> = emptySet(),
    onEditReminder: ((String) -> Unit)? = null,
    onReviewDrafts: (() -> Unit)? = null,
    embedded: Boolean = false,
    extraContent: @Composable () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val clock = remember(locale, resolveReminder24Hour(context, timeFormatMode)) {
        reminderClockFormatter(locale, resolveReminder24Hour(context, timeFormatMode))
    }
    val dateFormat = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).withDecimalStyle(DecimalStyle.of(locale))
    }
    val rows = saved.distinctBy { it.id }
    val fallback = receipt?.takeIf { rows.isEmpty() || it.isFamily }
    val (verifiedBg, verifiedInk) = speakVerifiedColors()
    val reveal = remember { MutableTransitionState(false).apply { targetState = true } }
    Box(if (embedded) modifier.fillMaxWidth() else modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(
            visibleState = reveal,
            enter = slideInVertically(initialOffsetY = { it }, animationSpec = tween(300, easing = FastOutSlowInEasing)) + fadeIn(tween(220)),
            modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
        ) {
            Column(
                Modifier.fillMaxWidth().then(if (embedded) Modifier else Modifier.verticalScroll(rememberScrollState()))
                    .padding(horizontal = if (embedded) 0.dp else 20.dp, vertical = 18.dp).testTag("speak_result_sheet"),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (rows.isNotEmpty()) {
                    val committedLabel = when (rows.map { it.action }.distinct().singleOrNull()) {
                        "create" -> stringResource(R.string.voice_receipt_saved, rows.size)
                        "cancel" -> stringResource(R.string.voice_receipt_cancelled)
                        "complete" -> stringResource(R.string.voice_receipt_completed)
                        "update" -> stringResource(R.string.voice_receipt_updated)
                        "shift" -> stringResource(R.string.voice_receipt_moved, rows.size)
                        else -> stringResource(R.string.done)
                    }
                    Surface(shape = RoundedCornerShape(24.dp), color = verifiedBg) {
                        Row(
                            Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Glyph("Check", Modifier.size(18.dp), verifiedInk)
                            Text(
                                committedLabel, style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold, color = verifiedInk,
                                modifier = Modifier.testTag("speak_verified_status").semantics { heading() },
                            )
                        }
                    }
                    rows.forEach { row ->
                        val actionLabel = when (row.action) {
                            "cancel" -> stringResource(R.string.voice_receipt_cancelled)
                            "complete" -> stringResource(R.string.voice_receipt_completed)
                            "update" -> stringResource(R.string.voice_receipt_updated)
                            "shift" -> stringResource(R.string.voice_receipt_moved, 1)
                            else -> null
                        }
                        val alert = if (row.action in setOf("cancel", "complete")) null else when (row.alert) {
                            AlarmScheduleReceipt.EXACT, AlarmScheduleReceipt.ALARM_CLOCK -> stringResource(R.string.alarm_exact_saved)
                            AlarmScheduleReceipt.INEXACT -> stringResource(R.string.alarm_inexact)
                            AlarmScheduleReceipt.BLOCKED, AlarmScheduleReceipt.FAILED -> stringResource(R.string.speak_result_no_alert)
                            null -> stringResource(R.string.speak_result_alert_unverified)
                        }
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = colors.surface,
                            shape = RoundedCornerShape(24.dp),
                            border = BorderStroke(1.dp, colors.outlineVariant),
                        ) {
                            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.dueAt?.let { millis ->
                                    val due = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
                                    Column(
                                        Modifier.testTag("speak_result_due").semantics(mergeDescendants = true) {},
                                    ) {
                                        Text(due.format(clock), style = MaterialTheme.typography.displaySmall,
                                            fontWeight = FontWeight.Bold, color = colors.onSurface)
                                        Text(due.format(dateFormat), style = MaterialTheme.typography.bodyMedium,
                                            color = colors.onSurfaceVariant)
                                    }
                                    HorizontalDivider(Modifier.padding(vertical = 4.dp), color = colors.outlineVariant)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Art(PingMeeIcons.reminderKey("Personal", title = row.title))
                                    Text(row.title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.SemiBold, color = colors.onSurface)
                                }
                                if (rows.size > 1) actionLabel?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                                alert?.let {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Glyph("Clock", Modifier.size(18.dp), colors.onSurfaceVariant)
                                        Text(it, style = MaterialTheme.typography.bodySmall,
                                            color = if (row.alert in setOf(AlarmScheduleReceipt.BLOCKED, AlarmScheduleReceipt.FAILED))
                                                colors.error else colors.onSurfaceVariant,
                                            modifier = Modifier.weight(1f).testTag("speak_result_alarm"))
                                    }
                                }
                                if (onEditReminder != null && row.id in editableIds &&
                                    row.action in setOf("create", "update", "shift")) {
                                    OutlinedButton(
                                        onClick = { onEditReminder(row.id) },
                                        modifier = Modifier.fillMaxWidth().testTag("speak_result_edit"),
                                        shape = RoundedCornerShape(14.dp),
                                    ) { Text(stringResource(R.string.pm_edit_reminder)) }
                                }
                            }
                        }
                    }
                }
                if (fallback != null) {
                    SpeakReceiptCard(receipt = fallback, onDismiss = null,
                        modifier = Modifier.fillMaxWidth().testTag("speak_receipt_card"))
                } else if (receipt != null) {
                    // Structured rows already include titles and alarm outcomes; preserve only
                    // separate receipt notices, including an independently confirmed linked note.
                    val linkedLabel = stringResource(R.string.voice_receipt_linked)
                    if (receipt.committed && receipt.items.any { item ->
                            rows.any { row -> item.startsWith(row.title + " · ") && item.endsWith(" · " + linkedLabel) }
                        }) Text(linkedLabel, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    receipt.note?.takeIf { it.isNotBlank() }?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                }
                if (rows.isEmpty() && fallback == null) {
                    Text(stringResource(R.string.speak_badge_review), style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.semantics { heading() })
                }
                extraContent()
                onReviewDrafts?.let { review ->
                    OutlinedButton(onClick = review, modifier = Modifier.fillMaxWidth().testTag("speak_review_drafts_button")) {
                        Text(stringResource(R.string.speak_review_drafts))
                    }
                }
                Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth().testTag("speak_result_dismiss"),
                    shape = RoundedCornerShape(14.dp)) {
                    Text(stringResource(R.string.done))
                }
                if (reportSaved) Text(stringResource(R.string.speak_report_saved),
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                onReport?.let { report ->
                    TextButton(onClick = report, modifier = Modifier.align(Alignment.CenterHorizontally)
                        .heightIn(min = 48.dp).testTag("speak_report_button")) {
                        Text(stringResource(R.string.speak_report_action), color = colors.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
internal fun SpeakDraftReviewPanel(
    drafts: List<SpeakDraft>,
    guestDrafts: List<SpeakDraft>,
    includeGuest: Boolean,
    onReviewGuest: () -> Unit,
    onEditDraft: (SpeakDraft) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.widthIn(max = 560.dp).fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(20.dp).testTag("speak_draft_review"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.speak_local_drafts), style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
        (drafts + if (includeGuest) guestDrafts else emptyList()).forEach { draft ->
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Row(
                    Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(draft.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    TextButton(onClick = { onEditDraft(draft) }) { Text(stringResource(R.string.pm_edit)) }
                }
            }
        }
        if (guestDrafts.isNotEmpty() && !includeGuest) {
            OutlinedButton(onClick = onReviewGuest, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.speak_review_guest_drafts))
            }
        }
        Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth().testTag("speak_draft_review_done")) {
            Text(stringResource(R.string.done))
        }
    }
}

/** On other destinations, never expose reminder titles or force a result navigation. */
@Composable
internal fun GlobalSpeakResultHost(
    session: GeminiLiveSession,
    owner: String,
    repository: ReminderRepository,
    onViewResult: () -> Unit,
) {
    val resultOwner = session.resultOwner.collectAsStateWithLifecycle().value
    val activeOwner = repository.activeOwner.collectAsStateWithLifecycle(initialValue = null).value
    val running = session.isRunning.collectAsStateWithLifecycle().value
    val shift = session.shift.collectAsStateWithLifecycle().value
    val batch = session.batchResult.collectAsStateWithLifecycle().value?.takeIf { it.owner == owner }
    val receipt = session.receipt.collectAsStateWithLifecycle().value
    val unsaved = session.guestUnsaved.collectAsStateWithLifecycle().value
    if (resultOwner != owner || activeOwner != owner || running || shift != null ||
        (batch == null && receipt == null && unsaved.isEmpty())) return
    SpeakViewResultBanner(onViewResult, onDismiss = { session.clearNotice() })
}

@Composable
internal fun SpeakViewResultBanner(onViewResult: () -> Unit, onDismiss: () -> Unit) {
    val dismissLabel = stringResource(R.string.speak_result_dismiss)
    val reveal = remember { MutableTransitionState(false).apply { targetState = true } }
    Box(Modifier.fillMaxSize().padding(start = 20.dp, end = 20.dp, bottom = 84.dp),
        contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(visibleState = reveal, enter = slideInVertically { it } + fadeIn()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface, shadowElevation = 4.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth(),
            ) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Glyph("Events", Modifier.size(22.dp), MaterialTheme.colorScheme.primary)
                    TextButton(onClick = onViewResult, modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("speak_view_result_banner")) {
                        Text(stringResource(R.string.speak_result_view), style = MaterialTheme.typography.titleMedium)
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp).testTag("speak_result_banner_dismiss")
                        .semantics { contentDescription = dismissLabel }) {
                        Text("×", style = MaterialTheme.typography.titleLarge)
                    }
                }
            }
        }
    }
}
@Composable
fun SpeakConfirmDialog(request: GeminiLiveSession.ShiftConfirmation) {
    val colors = MaterialTheme.colorScheme
    Dialog(
        onDismissRequest = { request.respond(false) },
        properties = DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth().widthIn(max = 420.dp).testTag("speak_confirm_dialog"),
            shape = RoundedCornerShape(24.dp),
            color = colors.surface,
            contentColor = colors.onSurface,
            shadowElevation = 8.dp,
            border = BorderStroke(1.dp, colors.outlineVariant),
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Surface(
                    modifier = Modifier.size(48.dp),
                    shape = CircleShape,
                    color = colors.primaryContainer,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Glyph("Speak", modifier = Modifier.size(24.dp), color = colors.primary)
                    }
                }
                Text(
                    text = stringResource(R.string.voice_review),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { heading() },
                )
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = colors.surfaceContainerLow,
                    border = BorderStroke(1.dp, colors.outlineVariant),
                ) {
                    Text(
                        text = request.preview,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 240.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(14.dp),
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.onSurface,
                    )
                }
                PingMeeGradientPillButton(
                    text = stringResource(R.string.fam_ui_accept),
                    onClick = { request.respond(true) },
                    modifier = Modifier.testTag("speak_confirm_accept"),
                )
                PingMeeSoftPillButton(
                    text = stringResource(R.string.fam_ui_reject),
                    onClick = { request.respond(false) },
                    outlined = true,
                    modifier = Modifier.testTag("speak_confirm_reject"),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SpeakDraftEditor(
    draft: SpeakDraft,
    owner: String,
    timeFormatMode: String,
    saving: Boolean,
    errorRes: Int,
    onClearError: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (String, String, LocalDateTime) -> Unit,
    initialDateTime: LocalDateTime? = null,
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
    var title by rememberSaveable(draft.id) { mutableStateOf(draft.title) }
    var notes by rememberSaveable(draft.id) { mutableStateOf(draft.notes) }
    var dateEpochDay by rememberSaveable(draft.id) { mutableStateOf(initialDateTime?.toLocalDate()?.toEpochDay()) }
    var timeMinuteOfDay by rememberSaveable(draft.id) { mutableStateOf(initialDateTime?.let { it.hour * 60 + it.minute }) }
    var localError by rememberSaveable(draft.id) { mutableIntStateOf(0) }
    var showDatePicker by rememberSaveable(draft.id) { mutableStateOf(false) }
    var showTimePicker by rememberSaveable(draft.id) { mutableStateOf(false) }
    val date = dateEpochDay?.let(LocalDate::ofEpochDay)
    val time = timeMinuteOfDay?.let { LocalTime.of(it / 60, it % 60) }
    val displayedError = if (localError != 0) localError else errorRes

    if (showDatePicker) {
        val initialMillis = remember(dateEpochDay) {
            (date ?: LocalDate.now()).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        }
        val dateState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    dateState.selectedDateMillis?.let { millis ->
                        dateEpochDay = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay()
                    }
                    showDatePicker = false
                }) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text(stringResource(R.string.pm_cancel)) }
            },
        ) {
            DatePicker(state = dateState)
        }
    }

    if (showTimePicker) {
        val initialTime = remember(timeMinuteOfDay) { time ?: LocalTime.now() }
        val timeState = rememberTimePickerState(
            initialHour = initialTime.hour,
            initialMinute = initialTime.minute,
            is24Hour = use24Hour,
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text(stringResource(R.string.fam_time)) },
            text = { TimePicker(state = timeState) },
            confirmButton = {
                TextButton(onClick = {
                    timeMinuteOfDay = timeState.hour * 60 + timeState.minute
                    showTimePicker = false
                }) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) { Text(stringResource(R.string.pm_cancel)) }
            },
        )
    }

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(stringResource(R.string.pm_edit_reminder)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { if (it.codePointCount(0, it.length) <= 120) title = it },
                    enabled = !saving,
                    singleLine = true,
                    label = { Text(stringResource(R.string.pm_title)) },
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { if (it.codePointCount(0, it.length) <= 1000) notes = it },
                    enabled = !saving,
                    label = { Text(stringResource(R.string.pm_notes_optional)) },
                )
                OutlinedButton(enabled = !saving, onClick = { showDatePicker = true }) {
                    Text(date?.format(dateFormat) ?: stringResource(R.string.fam_date))
                }
                OutlinedButton(enabled = !saving, onClick = { showTimePicker = true }) {
                    Text(time?.format(clock) ?: stringResource(R.string.fam_time))
                }
                if (draft.ownerId != owner) Text(stringResource(R.string.speak_guest_draft_import_hint))
                if (displayedError != 0) Text(stringResource(displayedError), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            Button(enabled = !saving && title.isNotBlank() && date != null && time != null, onClick = {
                val whenLocal = LocalDateTime.of(requireNotNull(date), requireNotNull(time))
                val offset = ZoneId.systemDefault().rules.getValidOffsets(whenLocal).singleOrNull()
                if (offset == null || whenLocal.toInstant(offset).toEpochMilli() <= System.currentTimeMillis()) {
                    localError = R.string.error_choose_future_time
                    return@Button
                }
                localError = 0
                onClearError()
                onSave(title.trim(), notes.trim(), whenLocal)
            }, modifier = Modifier.testTag("speak_draft_save")) { Text(stringResource(R.string.pm_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !saving) { Text(stringResource(R.string.pm_cancel)) } },
    )
}

@Composable
internal fun speakVoiceLabel(style: String): String =
    if (style == "Auto") stringResource(R.string.speak_voice_auto) else style

@Composable
internal fun SpeakVoicePicker(selected: String, onSelect: (String) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.speak_voice_selector)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.speak_voice_availability), style = MaterialTheme.typography.bodySmall)
                UserPrefs.SPEAK_VOICES.forEach { style ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { onSelect(style) }.testTag("speak_voice_option_$style"),
                        verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = selected == style, onClick = null)
                        Text(speakVoiceLabel(style), modifier = Modifier.padding(start = 12.dp))
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.pm_cancel)) } },
    )
}

@Composable
private fun speakVerifiedColors(): Pair<Color, Color> {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    return if (dark) Color(0xFF1F382E) to Color(0xFF90DFB9) else Color(0xFFE3F5ED) to Color(0xFF1D6F4E)
}

@Composable
private fun SpeakVoiceVisuals(
    session: GeminiLiveSession,
    active: Boolean,
    connecting: Boolean,
    capturing: Boolean,
    speaking: Boolean,
    enabled: Boolean,
    showActionLabel: Boolean,
    actionLabel: String,
    buttonDescription: String,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val rawLevel by session.level.collectAsStateWithLifecycle()
    val outputLevel by session.outputLevel.collectAsStateWithLifecycle()
    val motionEnabled = android.animation.ValueAnimator.areAnimatorsEnabled()
    val target = speakRibbonAmplitude(
        if (!active) 0f else if (speaking) outputLevel else if (capturing) rawLevel else 0f
    )
    // A fast attack and slightly longer release avoid twitchy bar-like movement.
    val smoothLevel = animateFloatAsState(
        targetValue = target,
        animationSpec = tween(
            durationMillis = if (!motionEnabled) 0 else if (target == 0f) 90 else 45,
            easing = LinearEasing,
        ),
        label = "speak_ribbon_level",
    )
    val accent = when {
        speaking -> colors.tertiary
        connecting -> colors.secondary
        else -> colors.primary
    }
    val container = when {
        speaking -> colors.tertiaryContainer
        connecting -> colors.secondaryContainer
        else -> colors.primaryContainer
    }
    val ink = when {
        speaking -> colors.onTertiaryContainer
        connecting -> colors.onSecondaryContainer
        else -> colors.onPrimaryContainer
    }

    // Identical stage dimensions in idle/start/listen/reply. The waveform is decorative;
    // the persistent accessible state badge and button express the actual session state.
    Surface(
        color = container.copy(alpha = 0.42f),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Surface(shape = CircleShape, color = container, modifier = Modifier.size(46.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Glyph("Speak", modifier = Modifier.size(22.dp), color = ink)
                }
            }
            GeminiVoiceRibbon(
                amplitude = smoothLevel,
                liveSignal = active && (capturing || speaking),
                motionEnabled = motionEnabled && target > 0f,
                accent = accent,
                modifier = Modifier.fillMaxWidth().height(88.dp).testTag("speak_waveform"),
            )
        }
    }
    Button(
        enabled = enabled,
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .testTag(if (showActionLabel || active) "speak_mic_button" else "speak_retry_button")
            .semantics { contentDescription = buttonDescription },
    ) {
        Text(if (showActionLabel) actionLabel else buttonDescription, style = MaterialTheme.typography.labelLarge)
    }
}

/** Visual-only gain: keep genuine silence flat and make soft measured speech visible. */
internal fun speakRibbonAmplitude(level: Float): Float {
    if (!level.isFinite() || level <= 0.006f) return 0f
    return kotlin.math.sqrt(((level - 0.006f) / 0.994f).coerceIn(0f, 1f))
}
@Composable
private fun StatusBadge(
    label: String,
    active: Boolean,
    announceStatus: Boolean = false,
    speaking: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = if (speaking) colors.tertiaryContainer else if (active) colors.primaryContainer else colors.surfaceVariant,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Canvas(Modifier.size(8.dp)) {
                drawCircle(
                    color = if (speaking) colors.tertiary else if (active) colors.primary else colors.outline,
                )
            }
            Text(
                text = label,
                modifier = if (announceStatus) Modifier.testTag("speak_status_text")
                    .semantics { liveRegion = LiveRegionMode.Polite } else Modifier,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (speaking) colors.onTertiaryContainer else if (active) colors.onPrimaryContainer else colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ImmersiveSpeakRibbon(
    session: GeminiLiveSession,
    capturing: Boolean,
    speaking: Boolean,
    modifier: Modifier = Modifier,
) {
    val rawLevel by session.level.collectAsStateWithLifecycle()
    val outputLevel by session.outputLevel.collectAsStateWithLifecycle()
    val motionEnabled = android.animation.ValueAnimator.areAnimatorsEnabled()
    val target = speakRibbonAmplitude(if (speaking) outputLevel else if (capturing) rawLevel else 0f)
    val smoothLevel = animateFloatAsState(
        targetValue = target,
        animationSpec = tween(durationMillis = if (!motionEnabled) 0 else if (target == 0f) 90 else 45,
            easing = LinearEasing),
        label = "speak_immersive_level",
    )
    val colors = MaterialTheme.colorScheme
    GeminiVoiceRibbon(
        amplitude = smoothLevel,
        liveSignal = (speaking || capturing) && target > 0f,
        motionEnabled = motionEnabled && target > 0f,
        accent = if (speaking) colors.tertiary else colors.primary,
        layered = true,
        highlight = if (colors.background.luminance() > 0.5f) Color(0xFFBCA1C9)
            else colors.secondary,
        modifier = modifier,
    )
}

@Composable
private fun GeminiVoiceRibbon(
    amplitude: State<Float>,
    liveSignal: Boolean,
    motionEnabled: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    layered: Boolean = false,
    highlight: Color = accent,
) {
    // The travel phase affects the shape only while an actual audio envelope exists.
    // At silence or without a live signal all three curves collapse to one quiet baseline.
    val phase = if (liveSignal && motionEnabled) {
        rememberInfiniteTransition(label = "speak_ribbon_motion").animateFloat(
            initialValue = 0f,
            targetValue = (2 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 860, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "speak_ribbon_travel",
        )
    } else null
    Canvas(modifier) {
        val amp = if (liveSignal) amplitude.value.coerceIn(0f, 1f) else 0f
        val mid = size.height / 2f
        val inset = 4.dp.toPx()
        val width = (size.width - 2 * inset).coerceAtLeast(0f)
        if (amp <= 0.001f) {
            drawLine(accent.copy(alpha = 0.26f), Offset(inset, mid),
                Offset(inset + width, mid), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
        } else if (layered) {
            // Narrow parallel curves form an amplitude-bounded ribbon. No bitmap,
            // simulated idle movement, or glow is used. Keep work bounded per frame.
            val travel = phase?.value ?: 0f
            val extent = size.height * 0.43f * amp
            val layers = 17
            val steps = 80
            for (layer in 0 until layers) {
                val fraction = layer.toFloat() / (layers - 1)
                val fan = (fraction - 0.5f) * 2f
                val path = androidx.compose.ui.graphics.Path()
                for (i in 0..steps) {
                    val t = i.toFloat() / steps
                    val envelope = sin(t * PI).toFloat().coerceAtLeast(0f)
                    val wave = sin(t * (3.0 * PI) - travel.toDouble() + fan * 0.65).toFloat()
                    val spread = sin(t * (2.0 * PI) + travel.toDouble() * 0.5).toFloat()
                    val y = mid + extent * envelope * (0.67f * wave + 0.27f * fan * spread)
                    val x = inset + width * t
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(
                    path = path,
                    color = androidx.compose.ui.graphics.lerp(accent, highlight, fraction * 0.86f)
                        .copy(alpha = 0.92f),
                    style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round),
                )
            }
        } else {
            val travel = phase?.value ?: 0f
            val extent = size.height * 0.43f * amp
            val steps = 64
            for (layer in 2 downTo 0) {
                val path = androidx.compose.ui.graphics.Path()
                for (i in 0..steps) {
                    val t = i.toFloat() / steps
                    // Taper at either edge, with several coherent curves rather than
                    // uniform bars. Height is always bounded by the measured signal.
                    val envelope = sin(t * PI).toFloat().coerceAtLeast(0f)
                    val wave = sin(t * (4.0 * PI) - travel.toDouble() + layer * 0.85).toFloat()
                    val secondary = sin(t * (8.0 * PI) + travel.toDouble() + layer).toFloat()
                    val y = mid + extent * envelope * (0.76f * wave + 0.24f * secondary) *
                        (1f - 0.23f * layer)
                    val x = inset + width * t
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(
                    path = path,
                    color = accent.copy(alpha = when (layer) { 0 -> 0.94f; 1 -> 0.45f; else -> 0.22f }),
                    style = Stroke(width = (if (layer == 0) 3.dp else 2.dp).toPx(), cap = StrokeCap.Round),
                )
            }
        }
    }
}
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SpeakReceiptCard(
    receipt: GeminiLiveSession.SpeakReceipt,
    onDismiss: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onReport: (() -> Unit)? = null,
    reportSaved: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val (mintBg, mintInk) = speakVerifiedColors()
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
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FlowRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        modifier = Modifier.size(38.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = if (receipt.isFamily || !receipt.committed) colors.primaryContainer else mintBg,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Glyph(
                                if (receipt.isFamily) "Family" else if (receipt.committed) "Check" else "Events",
                                modifier = Modifier.size(18.dp),
                                color = if (receipt.isFamily || !receipt.committed) colors.primary else mintInk,
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (receipt.isFamily || !receipt.committed) colors.primaryContainer else mintBg,
                    ) {
                        Text(
                            receipt.badge,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (receipt.isFamily || !receipt.committed) colors.onPrimaryContainer else mintInk,
                        )
                    }
                }
                if (onDismiss != null) {
                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        CatalogIcon(
                            PingMeeIcons.Close,
                            contentDescription = stringResource(R.string.speak_result_dismiss),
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
    onEmailSupport: (String, String) -> Boolean,
) {
    val reasons = listOf(
        stringResource(R.string.speak_report_reason_time),
        stringResource(R.string.speak_report_reason_family),
        stringResource(R.string.speak_report_reason_inaccurate),
        stringResource(R.string.speak_report_reason_inappropriate),
    )
    var selectedIdx by rememberSaveable { mutableIntStateOf(0) }
    var note by rememberSaveable { mutableStateOf("") }
    var emailUnavailable by rememberSaveable { mutableStateOf(false) }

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
                if (emailUnavailable) {
                    Text(
                        text = "support@pingmeeapp.in",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                emailUnavailable = !onEmailSupport(reasons[selectedIdx], note)
            }) {
                Text(stringResource(R.string.speak_report_email))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.voice_cancel))
            }
        },
    )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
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
