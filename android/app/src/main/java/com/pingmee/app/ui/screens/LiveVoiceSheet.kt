package com.pingmee.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pingmee.app.R
import com.pingmee.app.feature.voice.LiveVoiceState
import com.pingmee.app.ui.NativeRoot
import com.pingmee.app.ui.data.ReminderRepository
import com.pingmee.app.ui.data.VoiceEdit

private val speakCard = RoundedCornerShape(23.dp)
private val speakInk = Color(0xFFFBEEFF)
private val micInk = Color(0xFF42205C)
private val micSurface = Color(0xFFEFDAFB)

// Match the mic signal floor used in LiveVoice. The touch target stays still.
private const val SPEECH_AMPLITUDE_FLOOR = 0.014f
internal fun speakMicScale(amplitude: Float, listening: Boolean): Float =
    if (listening && amplitude.isFinite() && amplitude > SPEECH_AMPLITUDE_FLOOR)
        1f + ((amplitude - SPEECH_AMPLITUDE_FLOOR) * 2.8f).coerceIn(0f, .24f)
    else 1f

// A level visualizer, not a transcript or proof the reminder was understood.
internal fun speakWaveformLevel(amplitude: Float, listening: Boolean): Float =
    if (listening && amplitude.isFinite() && amplitude >= SPEECH_AMPLITUDE_FLOOR)
        (.12f + (amplitude - SPEECH_AMPLITUDE_FLOOR) * 10f).coerceIn(0f, 1f)
    else 0f

@Composable
private fun SpeakWaveform(amplitude: Float, listening: Boolean) {
    val target = speakWaveformLevel(amplitude, listening)
    val level by animateFloatAsState(target, tween(90), label = "speak waveform level")
    Canvas(Modifier.width(144.dp).height(30.dp)) {
        val middle = size.height / 2f
        val stroke = 2.5.dp.toPx()
        if (target == 0f) {
            drawLine(
                micSurface.copy(alpha = .45f), Offset(stroke, middle), Offset(size.width - stroke, middle),
                strokeWidth = stroke, cap = StrokeCap.Round
            )
        } else {
            val step = size.width / 10f
            for (i in 1..9) {
                val x = i * step
                val envelope = 1f - kotlin.math.abs(i - 5) * .14f
                val halfHeight = (.07f + level * .36f * envelope) * size.height
                drawLine(
                    micSurface, Offset(x, middle - halfHeight), Offset(x, middle + halfHeight),
                    strokeWidth = stroke, cap = StrokeCap.Round
                )
            }
        }
    }
}

@Composable
private fun SpeakMicrophone(amplitude: Float, listening: Boolean, enabled: Boolean, label: String, act: () -> Unit) {
    val scale by animateFloatAsState(speakMicScale(amplitude, listening), tween(95), label = "speak mic level")
    Column(
        Modifier.clip(RoundedCornerShape(25.dp))
            .clickable(enabled = enabled, onClickLabel = label, role = Role.Button, onClick = act)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            Modifier.size(118.dp).clip(CircleShape).background(micSurface)
                .border(1.dp, Color(0xFFD9ADEE), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painterResource(R.drawable.ic_pingmee_mic), null,
                Modifier.size(48.dp).graphicsLayer { scaleX = scale; scaleY = scale },
                tint = micInk
            )
        }
        SpeakWaveform(amplitude, listening)
        Surface(color = micSurface, shape = RoundedCornerShape(14.dp)) {
            Text(label, Modifier.padding(horizontal = 15.dp, vertical = 8.dp), color = micInk,
                fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        }
    }
}

internal fun speakStatusResource(voice: NativeRoot.Voice): Int = when {
    voice.review != null -> R.string.pm_review_reminder
    voice.checking -> R.string.pm_checking_reminder
    voice.capture == LiveVoiceState.Capture.PAUSED -> R.string.pm_speak_mic_paused
    voice.capture == LiveVoiceState.Capture.DETECTED -> R.string.pm_speak_listening
    voice.serverChecking -> R.string.pm_checking_reminder
    voice.capture == LiveVoiceState.Capture.READY ->
        if (voice.hasMicSignal) R.string.pm_speak_listening else R.string.pm_speak_now
    !voice.canListen -> R.string.pm_connecting
    else -> R.string.pm_speak_a_reminder
}

/** Rendered by NativeRoot in place of its navigation content, not as a sheet. */
@Composable
fun LiveVoiceSheet(voice: NativeRoot.Voice, signedIn: Boolean, model: NativeRoot.Model) {
    val h = LocalContext.current
    val actions by model.busyActions.collectAsStateWithLifecycle()
    val prefs by model.prefs.collectAsStateWithLifecycle()
    val busy = actions.any { it.group == "voice" }
    var showConsent by remember { mutableStateOf(false) }
    val canListen = prefs.liveConsent && !voice.guestLimit
    // Only product-level states: level activity does not claim a command was understood.
    val status = when {
        voice.guestLimit -> voice.stage.ifBlank { stringResource(R.string.pm_guest_speak_blocked) }
        !canListen -> stringResource(R.string.pm_speak_a_reminder)
        voice.failed -> voice.stage.ifBlank { stringResource(R.string.pm_online_voice_unavailable) }
        voice.canListen && voice.stage.isNotBlank() -> voice.stage
        else -> stringResource(speakStatusResource(voice))
    }

    BackHandler(onBack = model::closeVoice)
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
            val stageHeight = (maxHeight * .70f).coerceIn(280.dp, 560.dp)
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(
                        onClick = model::closeVoice,
                        colors = IconButtonDefaults.iconButtonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.pm_back))
                    }
                    PingMeePageHeading(stringResource(R.string.pm_speak), Modifier.weight(1f))
                }
                Box(
                    Modifier.fillMaxWidth().heightIn(min = stageHeight).clip(speakCard)
                        .background(Brush.radialGradient(listOf(Color(0xFF6C359D), Color(0xFF281538)))),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(Modifier.matchParentSize()) {
                        val radius = size.minDimension / 2
                        drawCircle(Color(0x14DBA3F7), radius = radius * .82f)
                        drawCircle(Color(0x12DBA3F7), radius = radius * .68f)
                        drawCircle(Color(0x12DBA3F7), radius = radius * .53f)
                        drawCircle(Color(0x11DBA3F7), radius = radius * .40f)
                    }
                    Column(
                        Modifier.padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        if (!voice.guestLimit) {
                            val onMic: () -> Unit = {
                                when {
                                    !canListen -> showConsent = true
                                    voice.canListen -> model.listen()
                                    else -> model.stopVoice()
                                }
                            }
                            SpeakMicrophone(
                                amplitude = voice.amplitude,
                                listening = canListen && voice.capture == LiveVoiceState.Capture.DETECTED && voice.review == null && !voice.failed,
                                enabled = !busy && voice.review == null,
                                label = stringResource(
                                    if (!canListen) R.string.pm_start_listening
                                    else if (!voice.canListen) R.string.pm_stop_mic
                                    else if (voice.failed) R.string.pm_retry else R.string.pm_start_listening
                                ),
                                act = onMic
                            )
                        } else {
                            Box(Modifier.size(108.dp).background(micSurface, CircleShape), contentAlignment = Alignment.Center) {
                                Icon(Icons.Filled.Person, null, Modifier.size(44.dp), tint = micInk)
                            }
                        }
                        Surface(color = Color(0xFF281538), shape = RoundedCornerShape(14.dp)) {
                            Text(
                                status,
                                Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                color = speakInk, fontFamily = FontFamily.Serif, fontSize = 22.sp,
                                lineHeight = 28.sp, textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold
                            )
                        }
                        if (canListen && !voice.failed && voice.review == null &&
                            (speakStatusResource(voice) == R.string.pm_checking_reminder ||
                                (!voice.canListen && voice.capture == LiveVoiceState.Capture.OFF))) {
                            LinearProgressIndicator(
                                Modifier.widthIn(max = 184.dp).fillMaxWidth(),
                                color = micSurface, trackColor = micSurface.copy(alpha = .2f)
                            )
                        }
                        if (voice.guestLimit) Button(onClick = { model.closeVoice(); model.openRoute("settings") }) {
                            Text(stringResource(R.string.pm_sign_in))
                        }
                    }
                }
                // Only a typed clarification, never either side of the speech transcript.
                if (voice.clarification.isNotBlank() && !voice.failed && voice.review == null)
                    Text(
                        voice.clarification, Modifier.fillMaxWidth().padding(8.dp)
                            .semantics { liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.typography.bodyLarge
                    )
                for (t in voice.saved) ElevatedCard(Modifier.fillMaxWidth(), shape = speakCard) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(t.title(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(ReminderRepository.dateText(h,t.day())+" · "+ReminderRepository.timeText(h,t.clock()))
                        if(t.alarmStatus() in listOf("failed","blocked","unverified"))Text(stringResource(R.string.pm_saved_check_alert_permissions))
                        if(t.alarmStatus()=="inexact")Text(stringResource(R.string.pm_android_may_deliver_the_alert_later))
                    }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (voice.saved.isNotEmpty()) TextButton(onClick = model::undoVoice, enabled = !busy) {
                    Text(stringResource(R.string.pm_undo_save))
                }
            }
        }
    }
    // Preserve the native first-use cloud-audio disclosure, without copy on the idle screen.
    if (showConsent && !voice.guestLimit && !prefs.liveConsent) AlertDialog(
        onDismissRequest = { showConsent = false },
        title = { Text(stringResource(R.string.pm_use_cloud_voice)) },
        text = { Text(stringResource(R.string.pm_live_mode_streams_microphone_audio_to_google_only_whil)) },
        confirmButton = {
            TextButton(onClick = { showConsent = false; model.enableVoiceAndListen() }) {
                Text(stringResource(R.string.pm_enable))
            }
        },
        dismissButton = { TextButton(onClick = { showConsent = false }) { Text(stringResource(R.string.pm_close)) } }
    )
    SpeakReview(voice, model, busy)
}

@Composable
private fun SpeakReview(voice: NativeRoot.Voice, model: NativeRoot.Model, busy: Boolean) {
    val h = LocalContext.current
    val pending = voice.review
    if(pending is NativeRoot.Review.Create){
        val edits=remember(pending){mutableStateListOf<VoiceEdit>().apply{addAll(pending.tasks.map{VoiceEdit(it.title(),it.date(),it.time())})}}
        AlertDialog(onDismissRequest=model::dismissReview,title={Text(stringResource(R.string.pm_check_the_captured_reminders))},text={
            Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
                pending.tasks.forEachIndexed{i,t->
                    val row=edits[i]
                    OutlinedTextField(row.title,{if(it.length<=120)edits[i]=row.copy(title=it)},label={Text(stringResource(R.string.pm_reminder_1_d,i+1))})
                    key(i) {
                        ReminderDateTimePicker(
                            date=row.date, time=row.time,
                            onDate={edits[i]=row.copy(date=it)}, onTime={edits[i]=row.copy(time=it)}, enabled=!busy
                        )
                    }
                    Text(localizedOption(t.repeat())+" · "+localizedOption(t.category()))
                    if(t.notes().isNotEmpty())Text(t.notes())
                }
                if(voice.reviewError.isNotBlank())Text(voice.reviewError,color=MaterialTheme.colorScheme.error)
            }
        },confirmButton={TextButton(onClick={model.approveEditedReview(edits.toList())},
            enabled=!busy&&edits.all{it.title.isNotBlank()}){Text(stringResource(R.string.pm_save_reviewed_reminders))}},
        dismissButton={TextButton(onClick=model::dismissReview){Text(stringResource(R.string.pm_keep_unchanged))}})
    }
    if(pending is NativeRoot.Review.Change){
        val p=pending.preview
        val action=when(p.command().action()){"cancel"->stringResource(R.string.pm_delete);"complete"->stringResource(R.string.pm_complete);else->stringResource(R.string.pm_update)}
        AlertDialog(onDismissRequest=model::dismissReview,title={Text(stringResource(R.string.pm_1_s_reminder,action))},text={
            Column{
                Text(p.priorTitle())
                if(p.command().action()=="update"){Text(stringResource(R.string.pm_new_1_s,p.newTitle()));Text(ReminderRepository.dueText(h,p.due(),p.zone()))}
                if(p.command().action()=="cancel"&&p.repeating())Text(stringResource(R.string.pm_this_deletes_the_entire_repeating_reminder))
            }
        },confirmButton={TextButton(onClick={model.approveReview()},enabled=!busy){Text(action)}},dismissButton={TextButton(onClick=model::dismissReview){Text(stringResource(R.string.pm_keep_unchanged))}})
    }
}
