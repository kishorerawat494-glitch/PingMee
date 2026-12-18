package com.pingmee.app.alarm

import com.pingmee.app.ui.theme.PingMeeIcons

import android.app.KeyguardManager
import android.os.Build
import android.os.Bundle
import android.text.format.DateFormat
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import com.pingmee.app.MainActivity
import com.pingmee.app.PingMeeApp
import com.pingmee.app.R
import com.pingmee.app.ui.theme.Glyph
import com.pingmee.app.ui.theme.PingMeeGradientPillButton
import com.pingmee.app.ui.theme.PingMeeSoftPillButton
import com.pingmee.app.ui.theme.PingMeeTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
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
                    val colors = MaterialTheme.colorScheme
                    SideEffect {
                        WindowCompat.getInsetsController(window, window.decorView).apply {
                            isAppearanceLightStatusBars = !preferences.darkMode
                            isAppearanceLightNavigationBars = !preferences.darkMode
                        }
                    }
                    Surface(Modifier.fillMaxSize(), color = colors.background, contentColor = colors.onBackground) {
                        Column(
                            Modifier
                                .fillMaxSize()
                                .safeDrawingPadding()
                                .verticalScroll(rememberScrollState())
                                .padding(24.dp),
                            verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Image(painterResource(PingMeeIcons.pingmee_auth_mark), contentDescription = null, modifier = Modifier.size(32.dp))
                                Text(
                                    strings.getString(R.string.app_name),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = colors.onBackground,
                                )
                            }

                            if (alertTitle != strings.getString(R.string.reminder_due)) Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = colors.primaryContainer,
                                contentColor = colors.onPrimaryContainer,
                            ) {
                                Text(
                                    text = strings.getString(R.string.reminder_due),
                                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                )
                            }

                            Text(
                                text = liveClock,
                                style = if (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp /
                                    androidx.compose.ui.platform.LocalDensity.current.fontScale < 360f
                                ) MaterialTheme.typography.displaySmall else MaterialTheme.typography.displayLarge,
                                textAlign = TextAlign.Center,
                                fontWeight = FontWeight.Bold,
                                color = colors.primary,
                            )

                            Text(
                                text = alertTitle,
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                                color = colors.onBackground,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.semantics { heading() },
                            )

                            AlarmClockHeroIllustration(
                                nowMillis = nowMillis,
                                modifier = if (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 700 ||
                                    androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.2f
                                ) Modifier.size(144.dp, 108.dp) else Modifier.size(230.dp, 180.dp),
                            )

                            if (working) {
                                LinearProgressIndicator(
                                    Modifier.widthIn(max = 360.dp).fillMaxWidth(),
                                    color = colors.primary,
                                    trackColor = colors.primaryContainer,
                                )
                            }

                            val actionWidth = Modifier.widthIn(max = 360.dp)
                            PingMeeGradientPillButton(
                                text = strings.getString(R.string.done),
                                onClick = { act(false) },
                                enabled = !working,
                                modifier = actionWidth,
                                leadingContent = {
                                    Glyph("Check", modifier = Modifier.size(20.dp), color = Color.White)
                                },
                            )
                            PingMeeSoftPillButton(
                                text = strings.getString(R.string.snooze_ten),
                                onClick = { act(true) },
                                enabled = !working,
                                modifier = actionWidth,
                                leadingContent = {
                                    Glyph("Clock", modifier = Modifier.size(20.dp), color = colors.primary)
                                },
                            )

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                if (!voiceMuted) {
                                    TextButton(
                                        onClick = { silenceVoice() },
                                        enabled = !working,
                                        colors = ButtonDefaults.textButtonColors(contentColor = colors.primary),
                                    ) {
                                        Text(strings.getString(R.string.alarm_mute_voice))
                                    }
                                }
                                if (!voiceMuted && hasNotes) {
                                    Box(
                                        Modifier
                                            .width(1.dp)
                                            .height(18.dp)
                                            .background(colors.outlineVariant),
                                    )
                                }
                                if (hasNotes) {
                                    TextButton(
                                        onClick = { openNotes(id) },
                                        enabled = !working,
                                        colors = ButtonDefaults.textButtonColors(contentColor = colors.primary),
                                    ) {
                                        Glyph("Notes", modifier = Modifier.size(16.dp), color = colors.primary)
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

@Composable
private fun AlarmClockHeroIllustration(
    nowMillis: Long,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val localTime = Instant.ofEpochMilli(nowMillis).atZone(ZoneId.systemDefault()).toLocalTime()
    val hourAngleRad = ((localTime.hour % 12 + localTime.minute / 60f) * 30f - 90f) * (PI / 180.0)
    val minuteAngleRad = (localTime.minute * 6f - 90f) * (PI / 180.0)

    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val clockCenter = Offset(w * 0.44f, h * 0.56f)
        val clockRadius = minOf(w, h) * 0.34f

        // Soft shadow oval
        drawOval(
            color = colors.primaryContainer.copy(alpha = 0.7f),
            topLeft = Offset(w * 0.14f, h * 0.84f),
            size = Size(w * 0.72f, h * 0.11f),
        )
        // Top alarm bells
        drawCircle(colors.secondary, radius = clockRadius * 0.30f, center = Offset(clockCenter.x - clockRadius * 0.78f, clockCenter.y - clockRadius * 0.82f))
        drawCircle(colors.secondary, radius = clockRadius * 0.30f, center = Offset(clockCenter.x + clockRadius * 0.78f, clockCenter.y - clockRadius * 0.82f))
        // Ringing rays
        listOf(
            Offset(clockCenter.x - clockRadius * 1.25f, clockCenter.y - clockRadius * 0.40f) to Offset(clockCenter.x - clockRadius * 1.48f, clockCenter.y - clockRadius * 0.48f),
            Offset(clockCenter.x - clockRadius * 1.28f, clockCenter.y - clockRadius * 0.15f) to Offset(clockCenter.x - clockRadius * 1.52f, clockCenter.y - clockRadius * 0.15f),
            Offset(clockCenter.x + clockRadius * 1.25f, clockCenter.y - clockRadius * 0.40f) to Offset(clockCenter.x + clockRadius * 1.48f, clockCenter.y - clockRadius * 0.48f),
            Offset(clockCenter.x + clockRadius * 1.28f, clockCenter.y - clockRadius * 0.15f) to Offset(clockCenter.x + clockRadius * 1.52f, clockCenter.y - clockRadius * 0.15f),
        ).forEach { (start, end) ->
            drawLine(colors.secondary.copy(alpha = 0.7f), start, end, 3.dp.toPx(), StrokeCap.Round)
        }
        // Clock outer rim & face
        drawCircle(
            brush = Brush.verticalGradient(listOf(Color(0xFF8347EB), Color(0xFF56189A))),
            radius = clockRadius,
            center = clockCenter,
        )
        drawCircle(color = colors.surface, radius = clockRadius * 0.78f, center = clockCenter)
        // Real current clock hands
        drawLine(
            color = colors.primary,
            start = clockCenter,
            end = Offset(
                clockCenter.x + (cos(hourAngleRad) * clockRadius * 0.42f).toFloat(),
                clockCenter.y + (sin(hourAngleRad) * clockRadius * 0.42f).toFloat(),
            ),
            strokeWidth = 5.dp.toPx(),
            cap = StrokeCap.Round,
        )
        drawLine(
            color = colors.secondary,
            start = clockCenter,
            end = Offset(
                clockCenter.x + (cos(minuteAngleRad) * clockRadius * 0.62f).toFloat(),
                clockCenter.y + (sin(minuteAngleRad) * clockRadius * 0.62f).toFloat(),
            ),
            strokeWidth = 3.5.dp.toPx(),
            cap = StrokeCap.Round,
        )
        drawCircle(colors.primary, radius = 4.dp.toPx(), center = clockCenter)

        // Medicine bottle accent on right
        drawRoundRect(
            color = colors.primaryContainer,
            topLeft = Offset(w * 0.69f, h * 0.56f),
            size = Size(w * 0.18f, h * 0.30f),
            cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx()),
        )
        drawRoundRect(
            color = colors.secondary,
            topLeft = Offset(w * 0.71f, h * 0.49f),
            size = Size(w * 0.14f, h * 0.08f),
            cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
        )
        drawRoundRect(
            color = colors.surface,
            topLeft = Offset(w * 0.72f, h * 0.64f),
            size = Size(w * 0.12f, h * 0.14f),
            cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
        )
    }
}
