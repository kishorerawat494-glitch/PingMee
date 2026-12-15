package com.pingmee.app.alarm

import android.app.KeyguardManager
import android.os.Build
import android.os.Bundle
import android.text.format.DateFormat
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import com.pingmee.app.MainActivity
import com.pingmee.app.PingMeeApp
import com.pingmee.app.R
import com.pingmee.app.ui.theme.Glyph
import com.pingmee.app.ui.theme.Lavender
import com.pingmee.app.ui.theme.PingMeeTheme
import com.pingmee.app.ui.theme.Plum
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class AlarmAlertActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON,
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge()

        val target = intent.data
        val family = FamilyOccurrence.parse(target)
        val id = family?.id ?: target?.pathSegments?.getOrNull(0)
        val revision = family?.revision ?: target?.lastPathSegment?.toLongOrNull()
        if (id == null || revision == null) {
            finish()
            return
        }

        val app = application as PingMeeApp
        val repository = app.reminders
        var working by mutableStateOf(false)
        lifecycleScope.launch {
            NotificationHelper.dismissed.first { it == (family?.tag ?: id) }
            if (!working) finish()
        }
        lifecycleScope.launch {
            val active = if (family == null) repository.hasActiveAlert(id, revision) else {
                app.familyAlarms.hasActiveAlert(family.owner, id, revision, family.fireAt)
            }
            if (!active) {
                finish()
                return@launch
            }
            val hasNotes = family == null && app.notes.hasLinked(id)
            val preferences = app.prefs.settings.first()
            val strings = alarmLanguage(preferences.languageTag)
            val alertTitle = intent.getStringExtra(NotificationHelper.ALERT_TITLE)
                ?.takeUnless { preferences.privateOnLockScreen } ?: strings.getString(R.string.reminder_due)

            setContent {
                var error by rememberSaveable { mutableStateOf(false) }
                var voiceMuted by rememberSaveable { mutableStateOf(!preferences.spokenAlertsEnabled) }
                var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

                LaunchedEffect(Unit) {
                    while (true) {
                        nowMillis = System.currentTimeMillis()
                        delay(60_000L - nowMillis % 60_000L)
                    }
                }

                fun silenceVoice() {
                    voiceMuted = true
                    if (family == null) TtsEngine.cancel(id, revision) else TtsEngine.cancelFamily(family)
                }

                fun act(snooze: Boolean) {
                    if (working) return
                    working = true
                    silenceVoice()
                    lifecycleScope.launch {
                        try {
                            if (family == null) {
                                repository.finish(id, revision, snooze)
                            } else {
                                val applied = app.familyAlarms.finish(family.owner, id, revision, family.fireAt, snooze)
                                if (applied && !snooze) app.queueFamilySync(family.owner)
                            }
                            finish()
                        } catch (failure: CancellationException) {
                            throw failure
                        } catch (_: Exception) {
                            error = true
                            working = false
                        }
                    }
                }

                val locale = strings.resources.configuration.locales[0]
                val clockFormatter = remember(locale) {
                    DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(this@AlarmAlertActivity)) "HH:mm" else "h:mm a", locale)
                }
                val liveClock = Instant.ofEpochMilli(nowMillis).atZone(ZoneId.systemDefault()).format(clockFormatter)

                PingMeeTheme(dark = preferences.darkMode) {
                    SideEffect {
                        WindowCompat.getInsetsController(window, window.decorView).apply {
                            isAppearanceLightStatusBars = false
                            isAppearanceLightNavigationBars = false
                        }
                    }
                    Surface(Modifier.fillMaxSize(), color = Color(0xFF361654), contentColor = Color.White) {
                        Column(
                            Modifier
                                .fillMaxSize()
                                .safeDrawingPadding()
                                .verticalScroll(rememberScrollState())
                                .padding(24.dp),
                            verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Image(painterResource(R.drawable.pingmee_auth_mark), contentDescription = null, modifier = Modifier.size(32.dp))
                                Text(
                                    strings.getString(R.string.app_name),
                                    fontFamily = FontFamily.Serif,
                                    style = MaterialTheme.typography.titleLarge,
                                    color = Color.White,
                                )
                            }

                            Text(
                                strings.getString(R.string.reminder_due),
                                style = MaterialTheme.typography.headlineMedium,
                                color = Color.White,
                                modifier = Modifier.semantics { heading() },
                            )

                            Surface(
                                modifier = Modifier.size(120.dp),
                                shape = CircleShape,
                                color = Color.White.copy(alpha = 0.12f),
                                contentColor = Lavender,
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Glyph(
                                        name = "Alarm",
                                        modifier = Modifier.size(60.dp),
                                        color = Lavender,
                                    )
                                }
                            }

                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    alertTitle,
                                    style = MaterialTheme.typography.titleLarge,
                                    color = Color.White.copy(alpha = 0.92f),
                                    textAlign = TextAlign.Center,
                                )
                                Text(
                                    liveClock,
                                    style = MaterialTheme.typography.displayMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                )
                            }

                            if (working) {
                                LinearProgressIndicator(
                                    Modifier.widthIn(max = 360.dp).fillMaxWidth(),
                                    color = Lavender,
                                    trackColor = Color.White.copy(alpha = 0.2f),
                                )
                            }

                            val actionWidth = Modifier.widthIn(max = 360.dp).fillMaxWidth().heightIn(min = 56.dp)
                            Button(
                                onClick = { act(false) },
                                enabled = !working,
                                modifier = actionWidth,
                                shape = RoundedCornerShape(999.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Lavender, contentColor = Color(0xFF361654)),
                            ) {
                                Glyph("Check", modifier = Modifier.size(20.dp), color = Color(0xFF361654))
                                Spacer(Modifier.width(10.dp))
                                Text(strings.getString(R.string.done), fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = { act(true) },
                                enabled = !working,
                                modifier = actionWidth,
                                shape = RoundedCornerShape(999.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                                border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.5f)),
                            ) {
                                Glyph("Clock", modifier = Modifier.size(20.dp), color = Color.White)
                                Spacer(Modifier.width(10.dp))
                                Text(strings.getString(R.string.snooze_ten))
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                if (!voiceMuted) {
                                    TextButton(
                                        onClick = { silenceVoice() },
                                        enabled = !working,
                                        colors = ButtonDefaults.textButtonColors(contentColor = Lavender),
                                    ) {
                                        Text("Mute voice")
                                    }
                                }
                                if (!voiceMuted && hasNotes) {
                                    Box(
                                        Modifier
                                            .width(1.dp)
                                            .height(18.dp)
                                            .background(Color.White.copy(alpha = 0.25f)),
                                    )
                                }
                                if (hasNotes) {
                                    TextButton(
                                        onClick = { openNotes(id) },
                                        enabled = !working,
                                        colors = ButtonDefaults.textButtonColors(contentColor = Lavender),
                                    ) {
                                        Glyph("Notes", modifier = Modifier.size(16.dp), color = Lavender)
                                        Spacer(Modifier.width(6.dp))
                                        Text(strings.getString(R.string.view_notes))
                                    }
                                }
                            }

                            if (error) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                ) {
                                    Text(
                                        strings.getString(R.string.alarm_action_failed),
                                        Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                            .semantics { liveRegion = LiveRegionMode.Polite },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun openNotes(id: String) {
        val keyguard = getSystemService(KeyguardManager::class.java) ?: return
        val open = { startActivity(MainActivity.linkedNotesIntent(this, id)) }
        if (!keyguard.isKeyguardLocked) {
            open()
        } else {
            keyguard.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() = open()
            })
        }
    }
}
