package com.pingmee.app.ui.auth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pingmee.app.R
import com.pingmee.app.data.PersonalSync
import com.pingmee.app.data.QuickNote
import com.pingmee.app.data.Reminder
import com.pingmee.app.data.ReminderRepository
import com.pingmee.app.ui.theme.Glyph
import com.pingmee.app.data.UserPrefs
import com.pingmee.app.ui.reminderLabel
import com.pingmee.app.ui.theme.PingMeeBrandBar
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlinx.coroutines.delay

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
    onVoiceConsentChanged: (Boolean) -> Unit = onSpeakChanged,
    onTestReminder: () -> Unit = onNotifications,
    onAppearanceChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val uriHandler = LocalUriHandler.current
    var confirmingSignOut by rememberSaveable(settings.activeAuthId) { mutableStateOf(false) }
    var showDataRights by rememberSaveable { mutableStateOf(false) }
    if (showDataRights) {
        AlertDialog(
            onDismissRequest = { showDataRights = false },
            title = { Text(stringResource(R.string.settings_privacy_data_support)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(R.string.settings_privacy_data_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = { uriHandler.openUri("https://www.pingmeeapp.in/privacy/") }) {
                        Text(stringResource(R.string.setup_notice_open))
                    }
                    TextButton(onClick = { uriHandler.openUri("https://www.pingmeeapp.in/terms/") }) {
                        Text(stringResource(R.string.setup_terms_open))
                    }
                    TextButton(onClick = { uriHandler.openUri("https://www.pingmeeapp.in/delete-account/") }) {
                        Text(stringResource(R.string.settings_privacy_delete_account))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showDataRights = false }) { Text(stringResource(R.string.pm_cancel)) }
            },
        )
    }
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
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            PingMeeBrandBar()
            Text(
                stringResource(R.string.open_settings),
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineLarge,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold,
            )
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
                key(settings.activeAuthId) {
                    PersonalBackup(settings.activeAuthId, repository, onSync, onResolve)
                }
            }
            SettingsSectionCard(stringResource(R.string.pm_appearance)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !settings.darkMode,
                        onClick = { onAppearanceChanged(false) },
                        label = { Text(stringResource(R.string.pm_appearance_light)) },
                        modifier = Modifier.weight(1f),
                    )
                    FilterChip(
                        selected = settings.darkMode,
                        onClick = { onAppearanceChanged(true) },
                        label = { Text(stringResource(R.string.pm_appearance_dark)) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            SettingsSectionCard(stringResource(R.string.reminder_alerts)) {
                SettingToggle(
                    label = stringResource(R.string.account_ui_read),
                    checked = settings.spokenAlertsEnabled,
                    iconName = "Speak",
                ) {
                    onAlertsChanged(it, settings.privateOnLockScreen)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                SettingToggle(
                    label = stringResource(R.string.account_ui_private),
                    checked = settings.privateOnLockScreen,
                    iconName = "Important",
                ) {
                    onAlertsChanged(settings.spokenAlertsEnabled, it)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                SettingActionRow(
                    label = stringResource(R.string.tour_notifications),
                    iconName = "Bell",
                    onClick = onNotifications,
                )
                AlarmHealthCard(onExactAlarms, onFullScreen, onBatterySettings)
            }
            SettingsSectionCard(stringResource(R.string.account_ui_voice)) {
                SettingToggle(
                    label = stringResource(R.string.setup_cloud_ai_title),
                    checked = settings.voiceConsentGranted,
                    iconName = "Microphone",
                    onChecked = onVoiceConsentChanged,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                SettingToggle(
                    label = stringResource(R.string.account_ui_enable),
                    checked = settings.speakEnabled && settings.voiceConsentGranted,
                    iconName = "Speak",
                    onChecked = onSpeakChanged,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                ReminderLanguagePicker(settings.languageTag, onLanguageChanged)
            }
            SettingsSectionCard(stringResource(R.string.settings_privacy_section)) {
                PrivacySummaryCard(
                    title = stringResource(R.string.settings_privacy_reminder_access),
                    description = stringResource(R.string.settings_privacy_reminder_hint),
                    actionLabel = stringResource(R.string.voice_review),
                    onClick = onNotifications,
                )
                PrivacySummaryCard(
                    title = stringResource(R.string.settings_privacy_voice_lock),
                    description = stringResource(R.string.settings_privacy_voice_hint),
                    actionLabel = stringResource(R.string.tour_configure),
                    onClick = { onVoiceConsentChanged(!settings.voiceConsentGranted) },
                )
                PrivacySummaryCard(
                    title = stringResource(R.string.settings_privacy_data_support),
                    description = stringResource(R.string.settings_privacy_data_hint),
                    actionLabel = stringResource(R.string.setup_notice_open),
                    onClick = { showDataRights = true },
                )
                Button(
                    onClick = onTestReminder,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.settings_privacy_check_readiness))
                }
            }
            if (accountAvailable && settings.activeAuthId != null) {
                TextButton(onClick = { confirmingSignOut = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.account_ui_logout), color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun PrivacySummaryCard(
    title: String,
    description: String,
    actionLabel: String,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(description, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            Text(
                actionLabel,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = colors.primary,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            title.uppercase(Locale.getDefault()),
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp,
            color = colors.primary,
        )
        Surface(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.outlineVariant),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                content()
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
    var syncing by remember { mutableStateOf(false) }

    LaunchedEffect(syncing) {
        if (syncing) {
            delay(2_000L)
            syncing = false
        }
    }

    SettingsSectionCard(stringResource(R.string.account_ui_backup)) {
        if (syncing) LinearProgressIndicator(Modifier.fillMaxWidth())
        Text(
            when {
                rows.isEmpty() -> stringResource(R.string.account_ui_synced)
                else -> stringResource(R.string.account_ui_changes, rows.size)
            },
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(
            onClick = {
                syncing = true
                onSync()
            },
            enabled = !syncing,
        ) {
            Text(if (syncing) stringResource(R.string.auth_waiting) else stringResource(R.string.account_ui_sync))
        }
        val conflict = conflicts.firstOrNull() ?: return@SettingsSectionCard
        val items by remember(owner) { repository.reminders(owner) }.collectAsStateWithLifecycle(null)
        val local = (items ?: return@SettingsSectionCard).find { it.id == conflict.reminderId }
        Card(
            Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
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
    val formatter = remember { DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM) }
    val zone = remember(item.zone) {
        runCatching { ZoneId.of(item.zone) }.getOrElse { ZoneId.systemDefault() }
    }
    val whenDue = Instant.ofEpochMilli(item.dueAt).atZone(zone)
    Text(item.title, style = MaterialTheme.typography.titleMedium)
    Text(whenDue.format(formatter))
    Text(
        listOf(
            reminderLabel(item.category),
            reminderLabel(item.priority),
            reminderLabel(item.repeatRule),
            when {
                item.done -> stringResource(R.string.done)
                item.missed -> stringResource(R.string.pm_missed)
                item.notified -> stringResource(R.string.account_ui_notified)
                else -> stringResource(R.string.account_ui_pending)
            },
        ).joinToString(" · "),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (item.notes.isNotBlank()) Text(item.notes)
    if (item.announcementText.isNotBlank()) {
        val spokenLanguage = remember(item.languageTag) { formatLanguageName(item.languageTag) }
        val prefix = spokenLanguage?.let { "$it · " }.orEmpty()
        Text(prefix + item.announcementText)
    }
}

private fun formatLanguageName(languageTag: String): String? {
    val clean = languageTag.trim().takeIf { it.isNotEmpty() } ?: return null
    val display = Locale.forLanguageTag(clean).getDisplayLanguage(Locale.getDefault())
    return display.takeIf { it.isNotBlank() && !it.equals("und", ignoreCase = true) }
        ?.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
}

@Composable
fun GuestImportScreen(
    reminders: List<Reminder>,
    notes: List<QuickNote>,
    onContinue: (Set<String>, Set<String>) -> Unit,
    onSkip: () -> Unit,
    busy: Boolean,
    modifier: Modifier = Modifier,
) {
    val noteType = stringResource(R.string.account_ui_note)
    val todoType = stringResource(R.string.account_ui_todo)
    val items = remember(reminders, notes, noteType, todoType) {
        reminders.map { it.id to it.title } + notes.map {
            "note:${it.id}" to (if (it.checklist) todoType else noteType) + " · " +
                it.title.ifBlank { it.content.lineSequence().firstOrNull().orEmpty().take(80) }
        }
    }
    val allIds = remember(items) { items.map { it.first } }
    var selected by rememberSaveable(allIds) { mutableStateOf(ArrayList(allIds)) }
    val allSelected = allIds.isNotEmpty() && selected.size == allIds.size

    val colors = MaterialTheme.colorScheme
    val noteIds = remember(notes) { notes.filter { !it.checklist }.map { "note:${it.id}" }.toSet() }
    val todoIds = remember(notes) { notes.filter { it.checklist }.map { "note:${it.id}" }.toSet() }
    Box(modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 520.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            PingMeeBrandBar()
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(
                stringResource(R.string.account_ui_import),
                Modifier.fillMaxWidth().semantics { heading() },
                style = MaterialTheme.typography.headlineLarge,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold,
            )
            Text(
                stringResource(R.string.account_ui_import_hint),
                Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.onSurfaceVariant,
            )
            if (items.isEmpty()) {
                Text(stringResource(R.string.pm_no_reminders_here_yet), color = colors.onSurfaceVariant)
            } else if (items.size > 1) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "${selected.size}/${items.size}",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onSurfaceVariant,
                    )
                    TextButton(
                        onClick = {
                            selected = if (allSelected) arrayListOf() else ArrayList(allIds)
                        },
                        enabled = !busy,
                    ) {
                        Text(if (allSelected) "Clear all" else "Select all")
                    }
                }
            }
            items.forEach { (id, label) ->
                val checked = id in selected
                val toggle: (Boolean) -> Unit = { add ->
                    selected = if (add) ArrayList(selected + id) else ArrayList(selected - id)
                }
                val itemGlyph = when (id) {
                    in todoIds -> "Tasks"
                    in noteIds -> "Notes"
                    else -> "Planner"
                }
                Surface(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(checked, !busy, Role.Checkbox, toggle),
                    shape = RoundedCornerShape(16.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, if (checked) colors.primary else colors.outlineVariant),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = null,
                            colors = CheckboxDefaults.colors(
                                checkedColor = colors.primary,
                                checkmarkColor = colors.onPrimary,
                            ),
                        )
                        Text(
                            label,
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface,
                        )
                        Surface(
                            Modifier.size(38.dp),
                            shape = RoundedCornerShape(10.dp),
                            color = colors.primaryContainer,
                            contentColor = colors.primary,
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Glyph(itemGlyph, modifier = Modifier.size(18.dp), color = colors.primary)
                            }
                        }
                    }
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
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primary,
                    contentColor = colors.onPrimary,
                ),
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) { Text(stringResource(R.string.account_ui_import_selected), fontWeight = FontWeight.SemiBold) }
            OutlinedButton(
                onClick = onSkip,
                enabled = !busy,
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.dp, colors.outlineVariant),
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
            ) { Text(stringResource(R.string.account_ui_skip)) }
        }
    }
}

@Composable
private fun SettingToggle(
    label: String,
    checked: Boolean,
    iconName: String? = null,
    onChecked: (Boolean) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(value = checked, role = Role.Switch, onValueChange = onChecked),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (iconName != null) {
            Glyph(iconName, modifier = Modifier.size(20.dp), color = colors.onSurfaceVariant)
        }
        Text(label, Modifier.weight(1f).padding(end = 8.dp), style = MaterialTheme.typography.bodyLarge)
        Switch(checked, onCheckedChange = null)
    }
}

@Composable
private fun SettingActionRow(
    label: String,
    iconName: String,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        color = colors.surface,
        shape = RoundedCornerShape(12.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Glyph(iconName, modifier = Modifier.size(20.dp), color = colors.onSurfaceVariant)
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Glyph(
                "Back",
                modifier = Modifier.size(16.dp).graphicsLayer { scaleX = -1f },
                color = colors.onSurfaceVariant,
            )
        }
    }
}
