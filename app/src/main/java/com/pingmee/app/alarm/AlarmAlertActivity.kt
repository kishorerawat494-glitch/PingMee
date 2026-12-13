package com.pingmee.app.alarm

import android.app.KeyguardManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.pingmee.app.MainActivity
import com.pingmee.app.PingMeeApp
import com.pingmee.app.R
import com.pingmee.app.ui.theme.PingMeeTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class AlarmAlertActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        Column(
                            Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                alertTitle,
                                style = MaterialTheme.typography.headlineLarge,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.widthIn(max = 480.dp),
                            )
                            val actionWidth = Modifier.widthIn(max = 360.dp).fillMaxWidth()
                            Button(onClick = { act(false) }, enabled = !working, modifier = actionWidth) {
                                Text(strings.getString(R.string.done))
                            }
                            OutlinedButton(onClick = { act(true) }, enabled = !working, modifier = actionWidth) {
                                Text(strings.getString(R.string.snooze_ten))
                            }
                            if (hasNotes) OutlinedButton(onClick = { openNotes(id) }, enabled = !working) {
                                Text(strings.getString(R.string.view_notes))
                            }
                            if (error) Text(strings.getString(R.string.alarm_action_failed), color = MaterialTheme.colorScheme.error)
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
