package com.pingmee.app.ui.screens

import com.pingmee.app.R
import androidx.compose.ui.res.stringResource

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pingmee.app.ui.NativeRoot
import com.pingmee.app.ui.data.ReminderRepository
import com.pingmee.app.ui.data.VoiceEdit
import com.pingmee.app.ui.theme.PingMeeDisplayFont
import androidx.lifecycle.compose.collectAsStateWithLifecycle
private data class SpeakColors(
    val top: Color, val bottom: Color, val card: Color, val ink: Color,
    val quiet: Color, val violet: Color, val button: Color, val halo: Color
)

private val speakDay = SpeakColors(
    Color(0xFFF3E8FB), Color(0xFFF8F0FB), Color(0xFFFFF9FF), Color(0xFF271234),
    Color(0xFF685578), Color(0xFF643092), Color(0xFF643092), Color(0xFFDCB7EF)
)
private val speakNight = SpeakColors(
    Color(0xFF25172E), Color(0xFF1D1425), Color(0xFF302039), Color(0xFFFFF5FF),
    Color(0xFFCCB8D7), Color(0xFFECBFFF), Color(0xFF8245B0), Color(0xFF8354A0)
)
private val transcriptShape = RoundedCornerShape(20.dp)

@Composable
private fun SpeakOrb(colors: SpeakColors, amplitude: Float) {
    val pulse = animateFloatAsState(1f + (amplitude * .48f).coerceIn(0f, .10f),
        tween(125), label = "voice orb pulse")
    Box(
        Modifier.size(176.dp).graphicsLayer {
            scaleX = pulse.value
            scaleY = pulse.value
        }.background(colors.halo.copy(alpha = .18f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier.size(142.dp).background(colors.halo.copy(alpha = .31f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Box(
                Modifier.size(108.dp).clip(CircleShape).drawBehind {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0xFFEECCFC), Color(0xFFA360CD), Color(0xFF622995)),
                            center = Offset(size.width * .29f, size.height * .22f),
                            radius = size.width * .82f
                        )
                    )
                },
                contentAlignment = Alignment.Center
            ) {
                Icon(painterResource(R.drawable.ic_pingmee_mic), null, Modifier.size(45.dp), tint = Color.White)
            }
        }
    }
}

@Composable
private fun SpeakWave(amplitude: Float, colors: SpeakColors) {
    val wave by animateFloatAsState((amplitude * 5f).coerceIn(0f, 1f), tween(90), label = "microphone input")
    val waveLabel = stringResource(R.string.pm_microphone_waveform)
    Canvas(Modifier.width(144.dp).height(42.dp).semantics { contentDescription = waveLabel }) {
        val bars = floatArrayOf(.16f, .35f, .59f, .29f, .79f, .51f, .93f, .72f, .32f, .56f, .37f, .18f)
        val step = size.width / (bars.size + 1)
        bars.forEachIndexed { index, base ->
            val x = step * (index + 1)
            val length = size.height * base * (.23f + wave * .62f) / 2
            drawLine(
                if (index % 3 == 0) colors.violet.copy(alpha = .54f) else colors.violet,
                Offset(x, size.height / 2 - length), Offset(x, size.height / 2 + length),
                strokeWidth = 3.5.dp.toPx(), cap = StrokeCap.Round
            )
        }
    }
}

@Composable
private fun SpeakConnectionNotice(message: String, colors: SpeakColors) {
    Card(
        Modifier.fillMaxWidth(),
        shape = transcriptShape,
        colors = CardDefaults.cardColors(containerColor = colors.card, contentColor = colors.ink)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                Modifier.size(40.dp).background(colors.halo.copy(alpha = .24f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.Warning, null, Modifier.size(21.dp), tint = colors.violet)
            }
            Text(
                message,
                modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun LiveVoiceSheet(voice:NativeRoot.Voice,signedIn:Boolean,model:NativeRoot.Model){
    val h=LocalContext.current
    val actions by model.busyActions.collectAsStateWithLifecycle()
    val busy=actions.any { it.group=="voice" }
    val prefs by model.prefs.collectAsStateWithLifecycle()
    val live = signedIn && prefs.liveConsent
    val colors = if (prefs.dark) speakNight else speakDay
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = model::closeVoice,
        sheetState = sheet,
        containerColor = colors.top,
        contentColor = colors.ink,
        dragHandle = { BottomSheetDefaults.DragHandle(color = colors.quiet.copy(alpha = .45f)) }
    ) {
        Column(
            Modifier.fillMaxWidth()
                .background(Brush.verticalGradient(listOf(colors.top, colors.bottom)))
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).imePadding().padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        stringResource(R.string.pm_speak), color = colors.ink,
                        fontFamily = PingMeeDisplayFont, fontWeight = FontWeight.Bold,
                        fontSize = 32.sp, lineHeight = 38.sp
                    )
                    if (live && !voice.failed) Text(
                        stringResource(R.string.pm_speak_a_reminder), color = colors.quiet,
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
                IconButton(onClick = model::closeVoice) {
                    Icon(Icons.Filled.Close, stringResource(R.string.pm_close), tint = colors.quiet)
                }
            }
            if (!live) Card(
                Modifier.fillMaxWidth(), shape = transcriptShape,
                colors = CardDefaults.cardColors(containerColor = colors.card, contentColor = colors.ink)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (signedIn) {
                        Text(stringResource(R.string.pm_live_mode_streams_microphone_audio_to_google_only_whil))
                        Button(onClick = model::enableVoiceAndListen, modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = colors.button, contentColor = Color.White)) {
                            Text(stringResource(R.string.pm_enable))
                        }
                    } else {
                        Text(stringResource(R.string.pm_voice_sign_in_required))
                        TextButton(
                            onClick = { model.closeVoice(); model.openRoute("settings") },
                            colors = ButtonDefaults.textButtonColors(contentColor = colors.violet)
                        ) { Text(stringResource(R.string.pm_sign_in)) }
                    }
                }
            }
            if (live && voice.failed) {
                SpeakConnectionNotice(voice.stage.ifBlank {
                    stringResource(R.string.pm_online_voice_unavailable)
                }, colors)
            } else if (live) {
                Column(
                    Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    SpeakOrb(colors, if (voice.micActive) voice.amplitude else 0f)
                    Text(
                        voice.stage.ifBlank { stringResource(R.string.pm_ready) },
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        color = colors.ink, style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center
                    )
                    if (voice.micActive) SpeakWave(voice.amplitude, colors)
                }
            }
            if (voice.heard.isNotBlank()) ElevatedCard(
                Modifier.fillMaxWidth(), shape = transcriptShape,
                colors = CardDefaults.elevatedCardColors(containerColor = colors.card, contentColor = colors.ink),
                elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text(stringResource(R.string.pm_you_said), color = colors.violet,
                        style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    Text(voice.heard, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }
            }
            if (voice.reply.isNotBlank()) Text(voice.reply, style = MaterialTheme.typography.bodyMedium, color = colors.ink)
            for (t in voice.saved) ElevatedCard(
                Modifier.fillMaxWidth(), shape = transcriptShape,
                colors = CardDefaults.elevatedCardColors(containerColor = colors.card, contentColor = colors.ink)
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text(t.title(), style = MaterialTheme.typography.titleMedium)
                    Text(ReminderRepository.dateText(h,t.day())+" · "+ReminderRepository.timeText(h,t.clock())+" · "+t.zone().id)
                    if(t.alarmStatus() in listOf("failed","blocked","unverified"))Text(stringResource(R.string.pm_saved_check_alert_permissions))
                    if(t.alarmStatus()=="inexact")Text(stringResource(R.string.pm_android_may_deliver_the_alert_later))
                }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = colors.violet)
            if (voice.saved.isNotEmpty()) TextButton(
                onClick = model::undoVoice, enabled = !busy,
                colors = ButtonDefaults.textButtonColors(contentColor = colors.violet)
            ) { Text(stringResource(R.string.pm_undo_save)) }
            if (live) {
                val actionModifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                val actionShape = RoundedCornerShape(16.dp)
                val actionColors = ButtonDefaults.buttonColors(containerColor = colors.button, contentColor = Color.White)
                if (voice.canListen) Button(
                    onClick = model::listen, enabled = !busy, modifier = actionModifier,
                    shape = actionShape, colors = actionColors
                ) {
                    if (voice.failed) {
                        Icon(Icons.Filled.Refresh, null, Modifier.size(19.dp))
                    } else {
                        Icon(painterResource(R.drawable.ic_pingmee_mic), null, Modifier.size(19.dp))
                    }
                    Spacer(Modifier.width(9.dp))
                    Text(stringResource(if (voice.failed) R.string.pm_retry else R.string.pm_start_listening),
                        fontWeight = FontWeight.Bold)
                } else Button(
                    onClick = model::stopVoice, modifier = actionModifier,
                    shape = actionShape, colors = actionColors
                ) {
                    Canvas(Modifier.size(19.dp)) {
                        val inset = 4.dp.toPx()
                        drawRect(Color.White, topLeft = Offset(inset, inset),
                            size = Size(size.width - 2 * inset, size.height - 2 * inset), style = Stroke(1.6.dp.toPx()))
                    }
                    Spacer(Modifier.width(9.dp))
                    Text(stringResource(R.string.pm_stop_mic), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
    val pending=voice.review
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
                    Text(t.zone().id+" · "+localizedOption(t.repeat())+" · "+localizedOption(t.category()))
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
