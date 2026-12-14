package com.pingmee.app.alarm

import android.app.KeyguardManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import com.pingmee.app.ui.theme.Lavender
import com.pingmee.app.ui.theme.PingMeeTheme
import com.pingmee.app.ui.theme.Plum
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class AlarmAlertActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
            // Own actions enqueue a Family receipt before closing the activity.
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
                fun act(snooze: Boolean) {
                    if (working) return
                    working = true
                    if (family == null) TtsEngine.cancel(id, revision) else TtsEngine.cancelFamily(family)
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
                PingMeeTheme(dark = preferences.darkMode) {
                    SideEffect {
                        WindowCompat.getInsetsController(window, window.decorView).apply {
                            isAppearanceLightStatusBars = false
                            isAppearanceLightNavigationBars = false
                        }
                    }
                    Surface(Modifier.fillMaxSize(), color = Plum, contentColor = Color.White) {
                        Column(
                            Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
                            verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Image(painterResource(R.drawable.pingmee_auth_mark), contentDescription = null, modifier = Modifier.size(34.dp))
                                Text(
                                    strings.getString(R.string.app_name),
                                    fontFamily = FontFamily.Serif,
                                    style = MaterialTheme.typography.titleLarge,
                                    color = Color.White,
                                )
                            }
                            Surface(
                                Modifier.widthIn(max = 480.dp).fillMaxWidth(),
                                shape = RoundedCornerShape(22.dp),
                                color = Color.White.copy(alpha = 0.08f),
                                contentColor = Color.White,
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                            ) {
                                Column(
                                    Modifier.padding(22.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Text(
                                        strings.getString(R.string.reminder_due),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = Lavender,
                                    )
                                    Text(
                                        alertTitle,
                                        style = MaterialTheme.typography.headlineLarge,
                                        fontWeight = FontWeight.Bold,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.semantics { heading() },
                                    )
                                }
                            }
                            if (working) LinearProgressIndicator(
                                Modifier.widthIn(max = 360.dp).fillMaxWidth(),
                                color = Lavender,
                                trackColor = Color.White.copy(alpha = 0.2f),
                            )
                            val actionWidth = Modifier.widthIn(max = 360.dp).fillMaxWidth().heightIn(min = 52.dp)
                            Button(
                                onClick = { act(false) },
                                enabled = !working,
                                modifier = actionWidth,
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Lavender, contentColor = Plum),
                            ) {
                                Text(strings.getString(R.string.done), fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = { act(true) },
                                enabled = !working,
                                modifier = actionWidth,
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.5f)),
                            ) {
                                Text(strings.getString(R.string.snooze_ten))
                            }
                            if (hasNotes) TextButton(
                                onClick = { openNotes(id) },
                                enabled = !working,
                                colors = ButtonDefaults.textButtonColors(contentColor = Lavender),
                            ) {
                                Text(strings.getString(R.string.view_notes))
                            }
                            if (error) Text(
                                strings.getString(R.string.alarm_action_failed),
                                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                color = Color(0xFFFFB4C5),
                            )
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
