package com.pingmee.app.alarm


import android.app.KeyguardManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.pingmee.app.util.AppLog
import androidx.compose.foundation.Canvas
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
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.pingmee.app.MainActivity
import com.pingmee.app.PingMeeApp
import com.pingmee.app.R
import com.pingmee.app.ui.navigation.reminderClockFormatter
import com.pingmee.app.ui.navigation.resolveReminder24Hour
import com.pingmee.app.ui.theme.PageBackdrop
import com.pingmee.app.ui.theme.pingMeePageBackdrop
import com.pingmee.app.ui.theme.Glyph
import com.pingmee.app.ui.theme.PingMeeIcons
import com.pingmee.app.ui.theme.PingMeeTheme
import java.time.Instant
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

internal fun showAlarmEyebrow(alertTitle: String, genericDueLabel: String): Boolean =
    alertTitle != genericDueLabel

internal fun resolveAlarmAlertTitle(
    extraTitle: String?,
    fallbackTitle: String?,
    privateOnLockScreen: Boolean,
    genericDueLabel: String,
): String {
    if (privateOnLockScreen) return genericDueLabel
    return extraTitle?.ifBlank { null } ?: fallbackTitle?.ifBlank { null } ?: genericDueLabel
}

internal fun showAlarmNotesAction(privateOnLockScreen: Boolean, isFamily: Boolean, hasLinkedNotes: Boolean): Boolean =
    !privateOnLockScreen && !isFamily && hasLinkedNotes

class AlarmAlertActivity : ComponentActivity() {
    private data class AlertTarget(
        val id: String,
        val revision: Long,
        val family: FamilyOccurrence?,
        val extraTitle: String?,
    ) {
        val tag get() = family?.tag ?: id
        val key get() = "$tag:$revision:${family?.fireAt ?: 0L}"
    }

    private val activeTarget = mutableStateOf<AlertTarget?>(null)
    private val fallbackTitle = mutableStateOf<String?>(null)
    private val linkedNotesAvailable = mutableStateOf(false)
    @Volatile private var actionInFlight = false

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

        val initial = parseTarget(intent)
        if (initial == null) {
            finish()
            return
        }
        activeTarget.value = initial
        verifyAlert(initial)

        val app = application as PingMeeApp
        setContent {
            val target = activeTarget.value ?: return@setContent
            val preferences by app.prefs.settings.collectAsStateWithLifecycle(null)
            val currentPrefs = preferences ?: return@setContent
            val roomTitle by fallbackTitle
            val hasLinked by linkedNotesAvailable
            var working by rememberSaveable(target.key) { mutableStateOf(false) }
            var error by rememberSaveable(target.key) { mutableStateOf(false) }
            var voiceMuted by rememberSaveable(target.key) { mutableStateOf(!currentPrefs.spokenAlertsEnabled) }
            var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

            LaunchedEffect(target.key) {
                actionInFlight = working
                NotificationHelper.dismissed.first { it == target.tag }
                if (!actionInFlight) finish()
            }

            LaunchedEffect(Unit) {
                while (true) {
                    nowMillis = System.currentTimeMillis()
                    delay(60_000L - nowMillis % 60_000L)
                }
            }

            fun silenceVoice() {
                voiceMuted = true
                if (target.family == null) TtsEngine.cancel(target.id, target.revision)
                else TtsEngine.cancelFamily(target.family)
            }

            fun act(snooze: Boolean) {
                if (working) return
                working = true
                actionInFlight = true
                silenceVoice()
                lifecycleScope.launch {
                    try {
                        if (target.family == null) {
                            app.reminders.finish(target.id, target.revision, snooze)
                        } else {
                            val applied = app.familyAlarms.finish(
                                target.family.owner, target.id, target.revision, target.family.fireAt, snooze,
                            )
                            if (applied && !snooze) app.queueFamilySync(target.family.owner)
                        }
                        finish()
                    } catch (failure: CancellationException) {
                        throw failure
                    } catch (failure: Exception) {
                        AppLog.w("AlarmAlertActivity", "act", failure)
                        error = true
                        working = false
                        actionInFlight = false
                        verifyAlert(target)
                    }
                }
            }

            val strings = remember(currentPrefs.languageTag) { alarmLanguage(currentPrefs.languageTag) }
            val genericDueLabel = strings.getString(R.string.reminder_due)
            val alertTitle = resolveAlarmAlertTitle(
                extraTitle = target.extraTitle,
                fallbackTitle = roomTitle,
                privateOnLockScreen = currentPrefs.privateOnLockScreen,
                genericDueLabel = genericDueLabel,
            )
            val hasNotes = showAlarmNotesAction(
                privateOnLockScreen = currentPrefs.privateOnLockScreen,
                isFamily = target.family != null,
                hasLinkedNotes = hasLinked,
            )

            val locale = strings.resources.configuration.locales[0]
            val use24Hour = resolveReminder24Hour(this@AlarmAlertActivity, currentPrefs.timeFormatMode)
            val clockFormatter = remember(locale, use24Hour) {
                reminderClockFormatter(locale, use24Hour)
            }
            val liveClock = Instant.ofEpochMilli(nowMillis).atZone(ZoneId.systemDefault()).format(clockFormatter)

            val layoutDirection = if (
                strings.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
            ) LayoutDirection.Rtl else LayoutDirection.Ltr
            CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
                PingMeeTheme(dark = true) {
                    val alarmClockTint = Color(0xFFFFF1D6)
                    val alarmEyebrow = Color(0xFFDCC9FF)
                    val alarmPrimaryBtn = Brush.horizontalGradient(
                        listOf(Color(0xFF7D4AD6), Color(0xFF6233BA)),
                    )
                    SideEffect {
                        WindowCompat.getInsetsController(window, window.decorView).apply {
                            isAppearanceLightStatusBars = false
                            isAppearanceLightNavigationBars = false
                        }
                    }
                    Box(Modifier.fillMaxSize().pingMeePageBackdrop(PageBackdrop.ALARM)) {
                        Column(
                            Modifier
                                .fillMaxSize()
                                .safeDrawingPadding()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 24.dp, vertical = 28.dp),
                            verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Glyph("Inbox", Modifier.size(26.dp), Color(0xFFA97BFF))
                                Text(
                                    strings.getString(R.string.app_name),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                )
                            }

                            if (showAlarmEyebrow(alertTitle, genericDueLabel)) {
                                Text(
                                    text = genericDueLabel.uppercase(locale),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.8.sp,
                                    color = alarmEyebrow,
                                )
                            }

                            // Never infer or display a private category on the lock screen.
                            if (!currentPrefs.privateOnLockScreen && alertTitle != genericDueLabel) {
                                Glyph(PingMeeIcons.reminderKey(if (target.family == null) "Personal" else "Family", title = alertTitle),
                                    Modifier.size(48.dp))
                            }

                            Text(
                                text = alertTitle,
                                style = MaterialTheme.typography.headlineLarge,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.semantics { heading() },
                            )

                            Text(
                                text = liveClock,
                                style = (if (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp /
                                    androidx.compose.ui.platform.LocalDensity.current.fontScale < 360f
                                ) MaterialTheme.typography.displaySmall else MaterialTheme.typography.displayLarge)
                                    .copy(fontFeatureSettings = "tnum"),
                                textAlign = TextAlign.Center,
                                fontWeight = FontWeight.Bold,
                                color = alarmClockTint,
                            )

                            Box(
                                modifier = Modifier
                                    .size(
                                        if (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 700 ||
                                            androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.2f
                                        ) 168.dp else 236.dp,
                                    )
                                    .background(Color.White.copy(alpha = 0.08f), CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                AlarmClockHeroIllustration(
                                    nowMillis = nowMillis,
                                    modifier = if (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 700 ||
                                        androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.2f
                                    ) Modifier.size(132.dp, 100.dp) else Modifier.size(190.dp, 148.dp),
                                )
                            }

                            if (working) {
                                LinearProgressIndicator(
                                    Modifier.widthIn(max = 360.dp).fillMaxWidth(),
                                    color = alarmEyebrow,
                                    trackColor = Color.White.copy(alpha = 0.14f),
                                )
                            }

                            val actionWidth = Modifier.widthIn(max = 360.dp).fillMaxWidth()
                            Surface(
                                onClick = { act(false) },
                                enabled = !working,
                                shape = RoundedCornerShape(999.dp),
                                color = Color.Transparent,
                                modifier = actionWidth.heightIn(min = 56.dp),
                            ) {
                                Box(
                                    Modifier.background(alarmPrimaryBtn, RoundedCornerShape(999.dp)).padding(horizontal = 24.dp, vertical = 14.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Glyph("Check", modifier = Modifier.size(20.dp), color = Color.White)
                                        Text(
                                            strings.getString(R.string.done),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White,
                                        )
                                    }
                                }
                            }
                            Surface(
                                onClick = { act(true) },
                                enabled = !working,
                                shape = RoundedCornerShape(999.dp),
                                color = Color(0xFFF2EFF9),
                                contentColor = Color(0xFF5630A8),
                                modifier = actionWidth.heightIn(min = 56.dp),
                            ) {
                                Box(
                                    Modifier.padding(horizontal = 24.dp, vertical = 14.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Glyph("Clock", modifier = Modifier.size(20.dp), color = Color(0xFF5630A8))
                                        Text(
                                            strings.getString(R.string.snooze_ten),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFF5630A8),
                                        )
                                    }
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                if (!voiceMuted) {
                                    TextButton(
                                        onClick = { silenceVoice() },
                                        enabled = !working,
                                        colors = ButtonDefaults.textButtonColors(contentColor = alarmEyebrow),
                                    ) {
                                        Text(strings.getString(R.string.alarm_mute_voice))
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
                                        onClick = { openNotes(target.id) },
                                        enabled = !working,
                                        colors = ButtonDefaults.textButtonColors(contentColor = alarmEyebrow),
                                    ) {
                                        Glyph("Notes", modifier = Modifier.size(16.dp), color = alarmEyebrow)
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

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val next = parseTarget(intent)
        if (next == null) {
            finish()
            return
        }
        fallbackTitle.value = null
        linkedNotesAvailable.value = false
        activeTarget.value = next
        verifyAlert(next)
    }

    override fun onResume() {
        super.onResume()
        activeTarget.value?.let(::verifyAlert)
    }

    private fun parseTarget(intent: Intent): AlertTarget? {
        val data = intent.data ?: return null
        val family = FamilyOccurrence.parse(data)
        val id = family?.id ?: data.pathSegments.getOrNull(0)
        val revision = family?.revision ?: data.lastPathSegment?.toLongOrNull()
        if (id == null || revision == null) return null
        return AlertTarget(id, revision, family, intent.getStringExtra(NotificationHelper.ALERT_TITLE))
    }

    private fun verifyAlert(target: AlertTarget) {
        val app = application as PingMeeApp
        lifecycleScope.launch {
            val active = if (target.family == null) {
                app.reminders.hasActiveAlert(target.id, target.revision)
            } else {
                app.familyAlarms.hasActiveAlert(target.family.owner, target.id, target.revision, target.family.fireAt)
            }
            if (activeTarget.value?.key != target.key) return@launch
            if (!active) {
                if (!actionInFlight) finish()
                return@launch
            }
            val title = if (target.family == null) {
                app.reminders.activeAlertTitle(target.id, target.revision)
            } else {
                app.familyAlarms.activeAlertTitle(target.family.owner, target.id, target.revision, target.family.fireAt)
            }
            val notes = target.family == null && app.notes.hasLinked(target.id)
            if (activeTarget.value?.key == target.key) {
                fallbackTitle.value = title
                linkedNotesAvailable.value = notes
            }
        }
    }

    private fun openNotes(id: String) {
        val keyguard = getSystemService(KeyguardManager::class.java) ?: return
        val open = {
            startActivity(MainActivity.linkedNotesIntent(this, id))
            finish()
        }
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
