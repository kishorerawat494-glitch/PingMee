package com.pingmee.app.ui.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Card
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.pingmee.app.R
import com.pingmee.app.ui.reminderLabel
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pingmee.app.data.PersonalSync
import com.pingmee.app.data.ReminderRepository
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.pingmee.app.data.Reminder
import com.pingmee.app.data.UserPrefs

@Composable
fun SettingsScreen(
    settings: UserPrefs.Settings,
    accountAvailable: Boolean,
    repository: ReminderRepository,
    onSync: () -> Unit,
    onResolve: (PersonalSync, Reminder?, Boolean) -> Unit,
    onSignIn: () -> Unit,
    onProfile: () -> Unit,
    onSignOut: () -> Unit,
    onFamily: () -> Unit,
    onNotifications: () -> Unit,
    onExactAlarms: () -> Unit,
    onFullScreen: () -> Unit,
    onBatterySettings: () -> Unit,
    onLanguageChanged: (String) -> Unit,
    onAlertsChanged: (Boolean, Boolean) -> Unit,
    onSpeakChanged: (Boolean) -> Unit,
    onAppearanceChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var confirmingSignOut by rememberSaveable(settings.activeAuthId) { mutableStateOf(false) }
    if (confirmingSignOut) {
        AlertDialog(
            onDismissRequest = { confirmingSignOut = false },
            title = { Text(stringResource(R.string.account_ui_logout_question)) },
            text = { Text(stringResource(R.string.account_ui_logout_hint)) },
            confirmButton = {
                TextButton(onClick = { confirmingSignOut = false; onSignOut() }) { Text(stringResource(R.string.account_ui_logout)) }
            },
            dismissButton = { TextButton(onClick = { confirmingSignOut = false }) { Text(stringResource(R.string.pm_cancel)) } },
        )
    }
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 560.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Text(stringResource(R.string.open_settings), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge, fontFamily = FontFamily.Serif)
            if (accountAvailable) {
                if (settings.activeAuthId == null) {
                    AccountSummary(stringResource(R.string.account_ui_guest), stringResource(R.string.account_ui_guest_hint))
                    Button(onClick = onSignIn, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.auth_login)) }
                } else {
                    AccountSummary(settings.displayName ?: stringResource(R.string.app_name), stringResource(R.string.account_ui_logged_in))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(onClick = onProfile, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.account_ui_profile)) }
                        OutlinedButton(onClick = onFamily, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.pm_family)) }
                    }
                }
            }
            if (accountAvailable && settings.activeAuthId != null) {
                androidx.compose.runtime.key(settings.activeAuthId) {
                    PersonalBackup(settings.activeAuthId, repository, onSync, onResolve)
                }
            }
            Text(stringResource(R.string.pm_appearance), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !settings.darkMode, onClick = { onAppearanceChanged(false) },
                    label = { Text(stringResource(R.string.pm_appearance_light)) }, modifier = Modifier.weight(1f))
                FilterChip(selected = settings.darkMode, onClick = { onAppearanceChanged(true) },
                    label = { Text(stringResource(R.string.pm_appearance_dark)) }, modifier = Modifier.weight(1f))
            }
            Text(stringResource(R.string.reminder_alerts), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            SettingToggle(stringResource(R.string.account_ui_read), settings.spokenAlertsEnabled) {
                onAlertsChanged(it, settings.privateOnLockScreen)
            }
            SettingToggle(stringResource(R.string.account_ui_private), settings.privateOnLockScreen) {
                onAlertsChanged(settings.spokenAlertsEnabled, it)
            }
            TextButton(onClick = onNotifications) { Text(stringResource(R.string.tour_notifications)) }
            AlarmHealthCard(onExactAlarms, onFullScreen, onBatterySettings)
            Text(stringResource(R.string.account_ui_voice), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            SettingToggle(stringResource(R.string.account_ui_enable), settings.speakEnabled, onSpeakChanged)
            ReminderLanguagePicker(settings.languageTag, onLanguageChanged)
            if (accountAvailable && settings.activeAuthId != null) {
                TextButton(onClick = { confirmingSignOut = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.account_ui_logout), color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun PersonalBackup(
    owner: String,
    repository: ReminderRepository,
    onSync: () -> Unit,
    onResolve: (PersonalSync, Reminder?, Boolean) -> Unit,
) {
    val changes by remember(owner) { repository.pendingSync(owner) }.collectAsStateWithLifecycle(null)
    val rows = changes ?: return
    val conflicts = rows.filter { it.conflictRevision != null }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.account_ui_backup), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        Text(when {
            rows.isEmpty() -> stringResource(R.string.account_ui_synced)
            else -> stringResource(R.string.account_ui_changes, rows.size)
        })
        TextButton(onClick = onSync) { Text(stringResource(R.string.account_ui_sync)) }
        val conflict = conflicts.firstOrNull() ?: return@Column
        val items by remember(owner) { repository.reminders(owner) }.collectAsStateWithLifecycle(null)
        val local = (items ?: return@Column).find { it.id == conflict.reminderId }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.account_ui_choose), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.account_ui_conflict))
                ReminderVersion(stringResource(R.string.account_ui_local), local)
                ReminderVersion(stringResource(R.string.account_ui_cloud), conflict.remote)
                Button(onClick = { onResolve(conflict, local, false) }) {
                    Text(when {
                        local == null -> stringResource(R.string.account_ui_delete_cloud)
                        conflict.remote == null -> stringResource(R.string.account_ui_copy)
                        else -> stringResource(R.string.account_ui_keep)
                    })
                }
                TextButton(onClick = { onResolve(conflict, local, true) }) {
                    Text(if (conflict.remote == null) stringResource(R.string.account_ui_delete_local) else stringResource(R.string.account_ui_use_cloud))
                }
            }
        }
    }
}

@Composable
private fun ReminderVersion(label: String, item: Reminder?) {
    Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    if (item == null) {
        Text(stringResource(R.string.util_deleted))
        return
    }
    val whenDue = java.time.Instant.ofEpochMilli(item.dueAt).atZone(java.time.ZoneId.of(item.zone))
    val date = java.time.format.DateTimeFormatter.ofLocalizedDateTime(java.time.format.FormatStyle.MEDIUM)
    Text(item.title, style = MaterialTheme.typography.titleMedium)
    Text("${whenDue.format(date)} · ${item.zone}")
    Text(listOf(reminderLabel(item.category), reminderLabel(item.priority), reminderLabel(item.repeatRule), when {
        item.done -> stringResource(R.string.done)
        item.missed -> stringResource(R.string.pm_missed)
        item.notified -> stringResource(R.string.account_ui_notified)
        else -> stringResource(R.string.account_ui_pending)
    }).joinToString(" · "))
    if (item.notes.isNotBlank()) Text(item.notes)
    if (item.announcementText.isNotBlank()) Text("${item.languageTag} · ${item.announcementText}")
}

@Composable
fun GuestImportScreen(
    reminders: List<Reminder>,
    notes: List<com.pingmee.app.data.QuickNote>,
    onContinue: (Set<String>, Set<String>) -> Unit,
    onSkip: () -> Unit,
    busy: Boolean,
    modifier: Modifier = Modifier,
) {
    var selected by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    Box(modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 520.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(stringResource(R.string.account_ui_import), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(R.string.account_ui_import_hint))
            val noteType = stringResource(R.string.account_ui_note)
            val todoType = stringResource(R.string.account_ui_todo)
            val items = reminders.map { it.id to it.title } + notes.map {
                "note:${it.id}" to (if (it.checklist) todoType else noteType) + " · " + it.title.ifBlank { it.content.lineSequence().first().take(80) }
            }
            if (items.isEmpty()) {
                Text(stringResource(R.string.pm_no_reminders_here_yet), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items.forEach { (id, label) ->
                val checked = id in selected
                val toggle: (Boolean) -> Unit = { add ->
                    selected = if (add) ArrayList(selected + id) else ArrayList(selected - id)
                }
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, !busy, Role.Checkbox, toggle),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Checkbox(checked, onCheckedChange = null)
                    Text(label)
                }
            }
            Button(
                onClick = {
                    onContinue(
                        reminders.filter { it.id in selected }.map { it.id }.toSet(),
                        notes.filter { "note:${it.id}" in selected }.map { it.id }.toSet(),
                    )
                },
                enabled = !busy && selected.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.account_ui_import_selected)) }
            TextButton(onClick = onSkip, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.account_ui_skip)) }
        }
    }
}

@Composable
private fun SettingToggle(label: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(value = checked, role = Role.Switch, onValueChange = onChecked),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f).padding(end = 12.dp))
        Switch(checked, onCheckedChange = null)
    }
}
