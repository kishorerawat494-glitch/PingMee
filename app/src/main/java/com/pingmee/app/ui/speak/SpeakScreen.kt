package com.pingmee.app.ui.speak

import android.Manifest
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pingmee.app.R
import com.pingmee.app.speak.GeminiLiveSession
import com.pingmee.app.speak.LiveTokenClient
import com.pingmee.app.ui.theme.Glyph
import com.pingmee.app.ui.theme.PingMeeBrandBar
import com.pingmee.app.ui.theme.PingMeeGradientPillButton
import com.pingmee.app.ui.theme.PingMeeSoftPillButton
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
fun SpeakScreen(
    session: GeminiLiveSession?,
    owner: String,
    consumeTap: () -> Boolean,
    currentIdentity: suspend () -> LiveTokenClient.Identity?,
    onManualAdd: () -> Unit,
    onSignIn: () -> Unit,
    languageTag: String,
    voiceConsentGranted: Boolean = true,
    onGrantVoiceConsent: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    var job by remember(session, owner) { mutableStateOf<Job?>(null) }
    val identity by rememberUpdatedState(currentIdentity)
    var permissionsDenied by rememberSaveable(owner) { mutableStateOf(false) }
    var settingsUnavailable by rememberSaveable(owner) { mutableStateOf(false) }
    var requesting by rememberSaveable(owner) { mutableStateOf(false) }
    var reportingResponse by rememberSaveable { mutableStateOf(false) }
    var reportSaved by rememberSaveable { mutableStateOf(false) }
    val state = session?.state?.collectAsStateWithLifecycle()?.value ?: GeminiLiveSession.State.Idle
    val notice = session?.notice?.collectAsStateWithLifecycle()?.value
    val receipt = session?.receipt?.collectAsStateWithLifecycle()?.value
    val shift = session?.shift?.collectAsStateWithLifecycle()?.value
    val rawLevel = session?.level?.collectAsStateWithLifecycle()?.value ?: 0f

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
        if (job != null || session == null || !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return
        job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                session.listen(owner, languageTag, identity)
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
        if (session == null || requesting || !voiceConsentGranted) return
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            start()
        } else {
            requesting = true
            permission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    DisposableEffect(lifecycle, session, owner, languageTag) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                    permissionsDenied = false
                    settingsUnavailable = false
                }
                // Consume the navigation tap only once the screen can actually open the mic.
                if (voiceConsentGranted && consumeTap()) requestCapture()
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
        Box(modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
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
                            onGrantVoiceConsent()
                            requesting = true
                            permission.launch(Manifest.permission.RECORD_AUDIO)
                        },
                        enabled = consentChecked,
                    )
                    PingMeeSoftPillButton(
                        text = stringResource(R.string.speak_consent_manual),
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

    val statusPill = when {
        session == null -> "Unavailable"
        permissionsDenied -> "Mic permission needed"
        requesting -> "Checking mic"
        signInBlocked -> "Sign in required"
        state == GeminiLiveSession.State.QuotaReached -> "Daily limit reached"
        state == GeminiLiveSession.State.ServiceDisabled -> "Temporarily paused"
        listening -> "Listening"
        connecting -> "Connecting"
        state == GeminiLiveSession.State.ManualOnly -> "Offline"
        else -> "Ready"
    }

    val summary = when {
        session == null -> stringResource(R.string.voice_unavailable)
        permissionsDenied -> stringResource(R.string.voice_denied)
        requesting -> stringResource(R.string.voice_permission)
        state == GeminiLiveSession.State.BufferFull -> stringResource(R.string.voice_slow)
        state == GeminiLiveSession.State.MicUnavailable -> stringResource(R.string.voice_mic_error)
        state == GeminiLiveSession.State.GuestSignInUnavailable ->
            "Guest voice is unavailable right now. Sign in or type your reminder below."
        state == GeminiLiveSession.State.TrialExpired ->
            "Your 3-day guest voice trial has ended. Sign in to keep creating reminders by voice."
        state == GeminiLiveSession.State.SignInRequired ->
            "Sign in to keep creating reminders by voice."
        state == GeminiLiveSession.State.QuotaReached ->
            "You've reached today's voice limit. You can still type your reminder below."
        state == GeminiLiveSession.State.ServiceDisabled ->
            "Voice is temporarily paused for maintenance. Please type your reminder below."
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
        PingMeeBrandBar()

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
                Text(
                    text = "Say what you want to remember.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
            }
            StatusBadge(
                label = statusPill,
                active = listening || connecting,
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
                color = if (listening || connecting) colors.secondary.copy(alpha = 0.45f)
                else colors.outlineVariant.copy(alpha = 0.65f),
            ),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 28.dp),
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
                                    permissionsDenied && !settingsUnavailable -> {
                                        try {
                                            context.startActivity(
                                                Intent(
                                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                                    Uri.parse("package:${context.packageName}"),
                                                ),
                                            )
                                        } catch (_: ActivityNotFoundException) {
                                            settingsUnavailable = true
                                        } catch (_: SecurityException) {
                                            settingsUnavailable = true
                                        }
                                    }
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
                            text = if (shift != null || receipt != null || notice != null) "Review reminder" else action,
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
                            .height(88.dp)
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
            }
        }

        if (receipt != null) {
            SpeakReceiptCard(
                receipt = receipt,
                onDismiss = if (session != null) ({ session.clearNotice() }) else null,
                onReport = {
                    reportSaved = false
                    reportingResponse = true
                },
                reportSaved = reportSaved,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("speak_receipt_card"),
            )
        } else {
            notice?.let { receiptText ->
                SpeakReceiptCard(
                    receipt = GeminiLiveSession.SpeakReceipt(
                        badge = "Saved",
                        headline = receiptText.lineSequence().firstOrNull().orEmpty(),
                        items = receiptText.lineSequence().drop(1).filter { it.isNotBlank() }.toList(),
                    ),
                    onDismiss = if (session != null) ({ session.clearNotice() }) else null,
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

        if (session != null && state == GeminiLiveSession.State.Idle && job == null && !permissionsDenied && notice == null) {
            SpeakExamplePrompts()
        }

        if (signInBlocked) {
            PingMeeGradientPillButton(
                text = stringResource(R.string.auth_login),
                onClick = onSignIn,
                modifier = Modifier.testTag("speak_sign_in_button"),
            )
        }

        PingMeeSoftPillButton(
            text = stringResource(R.string.voice_type),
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
            color = Color.Transparent,
            contentColor = colors.onPrimary,
            shadowElevation = if (active) 8.dp else 5.dp,
            border = BorderStroke(
                width = 4.dp,
                color = if (active) colors.primaryContainer else colors.primary.copy(alpha = 0.22f),
            ),
            modifier = Modifier
                .size(108.dp)
                .background(
                    brush = Brush.linearGradient(listOf(Color(0xFF8347EB), Color(0xFF56189A))),
                    shape = CircleShape,
                )
                .testTag("speak_mic_button")
                .semantics { contentDescription = actionLabel },
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (active) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = null,
                        modifier = Modifier.size(40.dp),
                        tint = Color.White,
                    )
                } else {
                    Glyph("Speak", modifier = Modifier.size(44.dp), color = Color.White)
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
    Surface(
        modifier = modifier,
        color = colors.surface,
        contentColor = colors.onSurface,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.28f)),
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
                    modifier = Modifier.size(36.dp),
                    shape = CircleShape,
                    color = colors.primaryContainer,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Glyph(
                            if (receipt.isFamily) "Family" else "Check",
                            modifier = Modifier.size(18.dp),
                            color = colors.primary,
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = colors.primaryContainer,
                ) {
                    Text(
                        receipt.badge,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = colors.onPrimaryContainer,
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
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Default.Close,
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
                        modifier = Modifier.heightIn(min = 40.dp).testTag("speak_report_button"),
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
    val examples = remember {
        listOf(
            "\"Remind me at 8 PM to take medicine\"",
            "\"What's on my schedule tomorrow?\"",
            "\"Move today's evening tasks to tomorrow\"",
        )
    }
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
                text = "Try saying",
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
