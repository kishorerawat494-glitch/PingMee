package com.pingmee.app.ui.speak

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.pingmee.app.ui.navigation.SpeakIcon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pingmee.app.R
import com.pingmee.app.speak.GeminiLiveSession
import com.pingmee.app.speak.LiveTokenClient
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
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    var job by remember(session, owner) { mutableStateOf<Job?>(null) }
    val identity by rememberUpdatedState(currentIdentity)
    var permissionsDenied by rememberSaveable(owner) { mutableStateOf(false) }
    var settingsUnavailable by rememberSaveable(owner) { mutableStateOf(false) }
    var requesting by rememberSaveable(owner) { mutableStateOf(false) }
    val state = session?.state?.collectAsStateWithLifecycle()?.value ?: GeminiLiveSession.State.Idle
    val notice = session?.notice?.collectAsStateWithLifecycle()?.value
    val shift = session?.shift?.collectAsStateWithLifecycle()?.value
    val capturing = state == GeminiLiveSession.State.Buffering || state == GeminiLiveSession.State.Listening
    val retry = state == GeminiLiveSession.State.ManualOnly || state == GeminiLiveSession.State.BufferFull ||
        state == GeminiLiveSession.State.MicUnavailable

    fun start() {
        if (job != null || session == null || !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return
        job = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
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
        if (session == null || requesting) return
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
                if (consumeTap()) requestCapture()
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
            confirmButton = { TextButton(onClick = { request.respond(true) }) { Text(stringResource(R.string.voice_confirm)) } },
            dismissButton = { TextButton(onClick = { request.respond(false) }) { Text(stringResource(R.string.voice_cancel)) } },
        )
    }

    Column(
        modifier.widthIn(max = 560.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.Start,
    ) {
        Text(stringResource(R.string.nav_speak), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge,
            fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold)
        val summary = stringResource(when {
            session == null -> R.string.voice_unavailable
            permissionsDenied -> R.string.voice_denied
            requesting -> R.string.voice_permission
            state == GeminiLiveSession.State.BufferFull -> R.string.voice_slow
            state == GeminiLiveSession.State.MicUnavailable -> R.string.voice_mic_error
            state == GeminiLiveSession.State.SignInRequired -> R.string.voice_unavailable
            state == GeminiLiveSession.State.ManualOnly -> R.string.voice_offline
            state == GeminiLiveSession.State.Listening -> R.string.voice_listening
            state == GeminiLiveSession.State.Buffering -> R.string.voice_connecting
            job != null -> R.string.voice_starting
            else -> R.string.voice_prompt
        })
        val action = stringResource(when {
            job != null -> if (capturing) R.string.voice_stop else R.string.voice_cancel
            permissionsDenied && !settingsUnavailable -> R.string.open_settings
            retry || settingsUnavailable -> R.string.voice_retry
            else -> R.string.voice_start
        })
        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp),
            color = Color(0xFF392853), contentColor = Color.White) {
            Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp)) {
                if (session != null) {
                    Surface(enabled = !requesting, onClick = {
                        when {
                            job != null -> job?.cancel()
                            permissionsDenied && !settingsUnavailable -> {
                                try {
                                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
                                } catch (_: ActivityNotFoundException) {
                                    settingsUnavailable = true
                                } catch (_: SecurityException) {
                                    settingsUnavailable = true
                                }
                            }
                            else -> requestCapture()
                        }
                    }, shape = CircleShape, color = Color.White,
                        border = androidx.compose.foundation.BorderStroke(7.dp, Color(0xFFC8B2ED)),
                        modifier = Modifier.semantics { contentDescription = action }) {
                        Column(Modifier.padding(18.dp)) {
                            if (job != null) Icon(Icons.Default.Close, null, Modifier.size(72.dp).padding(10.dp),
                                tint = Color(0xFF392853))
                            else SpeakIcon(72)
                        }
                    }
                    if (!requesting) Text(action, style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                }
                if (capturing && session != null) VoiceLevel(session)
                else if (session != null && (state == GeminiLiveSession.State.Starting || state == GeminiLiveSession.State.Buffering || job != null)) {
                    LinearProgressIndicator(
                        Modifier.fillMaxWidth(),
                        color = Color(0xFFD5B9FF),
                        trackColor = Color(0xFF564079),
                    )
                }
                Text(summary, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    textAlign = TextAlign.Center, color = Color(0xFFEDE4FF))
            }
        }
        notice?.let {
            Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(18.dp)) {
                Text(it, Modifier.padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodyLarge)
            }
        }
        if (state == GeminiLiveSession.State.SignInRequired) {
            androidx.compose.material3.Button(onClick = onSignIn, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.auth_login))
            }
        }
        OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = {
            job?.cancel()
            onManualAdd()
        }) { Text(stringResource(R.string.voice_type)) }
    }
}

@Composable
private fun VoiceLevel(session: GeminiLiveSession) {
    val level = session.level.collectAsStateWithLifecycle()
    val color = Color(0xFFD5B9FF)
    val weight = remember { floatArrayOf(0.35f, 0.67f, 1f, 0.53f, 0.88f, 0.42f, 0.82f, 0.56f, 0.32f) }
    Canvas(Modifier.fillMaxWidth().height(52.dp)) {
        val amplitude = level.value.coerceIn(0f, 1f)
        weight.forEachIndexed { index, scale ->
            val x = size.width / (weight.size + 1) * (index + 1)
            val half = size.height * (0.06f + amplitude * scale * 0.4f)
            drawLine(color, Offset(x, center.y - half), Offset(x, center.y + half), 5.dp.toPx(), StrokeCap.Round)
        }
    }
}
