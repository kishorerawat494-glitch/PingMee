package com.pingmee.app.ui.auth

import com.pingmee.app.ui.theme.PingMeeIcons
import com.pingmee.app.ui.theme.CatalogIcon

import com.pingmee.app.ui.navigation.reminderClockFormatter
import com.pingmee.app.ui.navigation.resolveReminder24Hour
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pingmee.app.R
import com.pingmee.app.data.PersonalSync
import com.pingmee.app.data.QuickNote
import com.pingmee.app.data.Reminder
import com.pingmee.app.data.ReminderRepository
import com.pingmee.app.data.UserPrefs
import com.pingmee.app.ui.reminderLabel
import com.pingmee.app.ui.theme.Glyph
import com.pingmee.app.ui.theme.PingMeeBrandBar
import com.pingmee.app.ui.theme.PingMeeChevron
import com.pingmee.app.ui.theme.PingMeeGradientPillButton
import com.pingmee.app.ui.theme.PingMeeSoftPillButton
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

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
    notificationAccess: SetupAccess,
    micAccess: SetupAccess,
    onRequestMic: () -> Unit,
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
    onBack: (() -> Unit)? = null,
    onTimeFormatChanged: (String) -> Unit = {},
    onSpeakVoiceChanged: (String) -> Unit = {},
    voiceSessionActive: Boolean = false,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    var confirmingSignOut by rememberSaveable(settings.activeAuthId) { mutableStateOf(false) }
    var showModeDialog by rememberSaveable { mutableStateOf(false) }
    var showAlarmsDialog by rememberSaveable { mutableStateOf(false) }
    var showLanguageDialog by rememberSaveable { mutableStateOf(false) }
    var showTimeFormatDialog by rememberSaveable { mutableStateOf(false) }
    var showVoiceDialog by rememberSaveable { mutableStateOf(false) }
    if (showVoiceDialog && settings.voiceConsentGranted && !voiceSessionActive) {
        com.pingmee.app.ui.speak.SpeakVoicePicker(settings.speakVoice, { choice ->
            showVoiceDialog = false
            onSpeakVoiceChanged(choice)
        }, { showVoiceDialog = false })
    }

    val resolved24Hour = resolveReminder24Hour(context, settings.timeFormatMode)
    val timeFormatDisplay = stringResource(timeFormatDisplayRes(settings.timeFormatMode))
    val modeDisplay = stringResource(
        if (settings.darkMode) R.string.pm_appearance_dark else R.string.pm_appearance_light,
    )

    if (showModeDialog) {
        AlertDialog(
            onDismissRequest = { showModeDialog = false },
            title = { Text(stringResource(R.string.settings_mode)) },
            text = {
                Column {
                    listOf(
                        false to stringResource(R.string.pm_appearance_light),
                        true to stringResource(R.string.pm_appearance_dark),
                    ).forEach { (dark, label) ->
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(
                                selected = settings.darkMode == dark,
                                role = Role.RadioButton,
                                onClick = {
                                    showModeDialog = false
                                    onAppearanceChanged(dark)
                                },
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = settings.darkMode == dark, onClick = null)
                            Text(label, Modifier.padding(start = 8.dp))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showModeDialog = false }) { Text(stringResource(R.string.pm_cancel)) }
            },
        )
    }

    if (showAlarmsDialog) {
        AlertDialog(
            onDismissRequest = { showAlarmsDialog = false },
            title = { Text(stringResource(R.string.settings_alarms)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AlarmHealthCard(onExactAlarms, onFullScreen, onBatterySettings)
                    Button(
                        onClick = {
                            showAlarmsDialog = false
                            onTestReminder()
                        },
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.settings_privacy_check_readiness))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAlarmsDialog = false }) { Text(stringResource(R.string.ok)) }
            },
        )
    }

    if (showLanguageDialog) {
        AlertDialog(
            onDismissRequest = { showLanguageDialog = false },
            title = { Text(stringResource(R.string.settings_language)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    OnboardingLanguageTags.forEach { tag ->
                        val selected = tag.equals(settings.languageTag, ignoreCase = true)
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(
                                selected = selected,
                                role = Role.RadioButton,
                                onClick = {
                                    showLanguageDialog = false
                                    onLanguageChanged(tag)
                                },
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = selected, onClick = null)
                            Text(languageName(tag), Modifier.padding(start = 8.dp))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLanguageDialog = false }) { Text(stringResource(R.string.pm_cancel)) }
            },
        )
    }

    if (showTimeFormatDialog) {
        AlertDialog(
            onDismissRequest = { showTimeFormatDialog = false },
            title = { Text(stringResource(R.string.settings_time_format)) },
            text = {
                Column {
                    listOf(
                        "system" to stringResource(R.string.settings_time_system),
                        "12h" to stringResource(R.string.settings_time_12h),
                        "24h" to stringResource(R.string.settings_time_24h),
                    ).forEach { (modeKey, label) ->
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(
                                selected = settings.timeFormatMode == modeKey,
                                role = Role.RadioButton,
                                onClick = {
                                    showTimeFormatDialog = false
                                    onTimeFormatChanged(modeKey)
                                },
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = settings.timeFormatMode == modeKey, onClick = null)
                            Text(label, Modifier.padding(start = 8.dp))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showTimeFormatDialog = false }) { Text(stringResource(R.string.pm_cancel)) }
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
            Modifier.widthIn(max = 560.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            PingMeeBrandBar(onBack = onBack)
            Text(
                stringResource(R.string.open_settings),
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
            )

            // Card 1: Mode (Light / Dark)
            SettingsGroupCard {
                SettingsMenuRow(
                    title = stringResource(R.string.settings_mode),
                    value = modeDisplay,
                    onClick = { showModeDialog = true },
                    icon = { Glyph("Appearance", Modifier.size(22.dp)) },
                )
            }

            SettingsSectionCard(stringResource(R.string.setup_a_permission_title)) {
                Column {
                    SettingToggle(
                        label = stringResource(R.string.setup_a_enable_voice),
                        checked = settings.voiceConsentGranted,
                        iconName = "Microphone",
                        onChecked = onVoiceConsentChanged,
                    )
                    Text(stringResource(R.string.setup_a_voice), style = MaterialTheme.typography.bodySmall)
                }
                if (settings.voiceConsentGranted) {
                    SettingsMenuRow(
                        title = stringResource(R.string.speak_voice_selector),
                        value = com.pingmee.app.ui.speak.speakVoiceLabel(settings.speakVoice),
                        icon = { Glyph("Speak", Modifier.size(22.dp)) },
                        onClick = { showVoiceDialog = true },
                        enabled = !voiceSessionActive,
                    )
                    SettingsMenuRow(
                        title = stringResource(R.string.setup_mic_title),
                        value = permissionLabel(micAccess),
                        icon = { Glyph("Speak", Modifier.size(22.dp)) },
                        onClick = onRequestMic,
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingsMenuRow(
                    title = stringResource(R.string.tour_notifications),
                    value = permissionLabel(notificationAccess),
                    onClick = onNotifications,
                    icon = {
                        CatalogIcon(
                            PingMeeIcons.Notifications,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                SettingsMenuRow(
                    title = stringResource(R.string.settings_alarms),
                    onClick = { showAlarmsDialog = true },
                    icon = { Glyph("Alarm", Modifier.size(22.dp)) },
                )
            }

            SettingsSectionCard(stringResource(R.string.settings_reminders_group)) {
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
                    iconName = "Lock",
                ) {
                    onAlertsChanged(settings.spokenAlertsEnabled, it)
                }
            }

            // Card 4: Language + Time format
            SettingsGroupCard {
                SettingsMenuRow(
                    title = stringResource(R.string.settings_language),
                    value = languageName(settings.languageTag),
                    onClick = { showLanguageDialog = true },
                    icon = { Glyph("Language", Modifier.size(22.dp)) },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                SettingsMenuRow(
                    title = stringResource(R.string.settings_time_format),
                    value = timeFormatDisplay,
                    onClick = { showTimeFormatDialog = true },
                    icon = { Glyph("Clock", Modifier.size(22.dp)) },
                )
            }

            // Account actions, backup and support.
            if (accountAvailable) {
                SettingsSectionCard(stringResource(R.string.account_ui_profile)) {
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
            }
            if (accountAvailable && settings.activeAuthId != null) {
                key(settings.activeAuthId) {
                    PersonalBackup(settings.activeAuthId, repository, resolved24Hour, onSync, onResolve)
                }
            }
            SettingsSectionCard(stringResource(R.string.settings_privacy_data_support)) {
                val legalPairs = listOf(
                    (R.string.ui_privacy to "privacy") to (R.string.setup_terms_title to "terms"),
                    (R.string.settings_privacy_refund_open to "refund") to (R.string.settings_privacy_grievance_open to "contact"),
                )
                val configuration = LocalConfiguration.current
                val stackLegal = configuration.screenWidthDp / configuration.fontScale < 360f
                legalPairs.forEachIndexed { rowIndex, (left, right) ->
                    if (rowIndex > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                    if (stackLegal) {
                        Column(Modifier.fillMaxWidth()) {
                            listOf(left, right).forEachIndexed { idx, (title, path) ->
                                if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                                Row(
                                    Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                        .clickable(role = Role.Button) {
                                            runCatching { uriHandler.openUri("https://www.pingmeeapp.in/$path/") }
                                        },
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        stringResource(title),
                                        modifier = Modifier.weight(1f),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    PingMeeChevron()
                                }
                            }
                        }
                    } else {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            listOf(left, right).forEach { (title, path) ->
                                Row(
                                    Modifier.weight(1f).heightIn(min = 48.dp)
                                        .clickable(role = Role.Button) {
                                            runCatching { uriHandler.openUri("https://www.pingmeeapp.in/$path/") }
                                        },
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        stringResource(title),
                                        modifier = Modifier.weight(1f),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    PingMeeChevron()
                                }
                            }
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .clickable(role = Role.Button) {
                            runCatching { uriHandler.openUri("https://www.pingmeeapp.in/delete-account/") }
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        stringResource(R.string.settings_privacy_delete_account),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.error,
                    )
                    PingMeeChevron()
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
private fun SettingsGroupCard(content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.65f)),
        shadowElevation = 2.dp,
    ) {
        Column(Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
private fun SettingsMenuRow(
    title: String,
    value: String? = null,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Surface(
            modifier = Modifier.size(38.dp),
            shape = RoundedCornerShape(12.dp),
            color = colors.primaryContainer,
        ) {
            Box(contentAlignment = Alignment.Center) { icon() }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
            if (!value.isNullOrBlank()) {
                Text(value, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
        }
        PingMeeChevron()
    }
}


@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val locale = LocalConfiguration.current.locales[0]
    val latinScript = locale.language in setOf("en", "de", "es", "fr", "id", "in", "it", "pt")
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            title.uppercase(locale),
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            letterSpacing = if (latinScript) 0.8.sp else 0.sp,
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

internal fun timeFormatDisplayRes(mode: String): Int = when (mode) {
    "24h" -> R.string.settings_time_24h
    "12h" -> R.string.settings_time_12h
    else -> R.string.settings_time_system
}

@Composable
private fun PersonalBackup(
    owner: String,
    repository: ReminderRepository,
    use24Hour: Boolean,
    onSync: () -> Unit,
    onResolve: (PersonalSync, Reminder?, Boolean) -> Unit,
) {
    val changes by remember(owner) { repository.pendingSync(owner) }.collectAsStateWithLifecycle(null)
    val rows = changes ?: return
    val conflicts = rows.filter { it.conflictRevision != null }
    if (rows.isEmpty()) return
    var syncRequestedCount by remember(owner) { mutableStateOf<Int?>(null) }
    LaunchedEffect(rows.size, syncRequestedCount) {
        val previous = syncRequestedCount ?: return@LaunchedEffect
        if (rows.size < previous) syncRequestedCount = null
    }
    val syncing = syncRequestedCount != null

    SettingsSectionCard(stringResource(R.string.account_ui_backup)) {
        if (syncing) LinearProgressIndicator(Modifier.fillMaxWidth())
        Text(
            stringResource(R.string.account_ui_changes, rows.size),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(
            onClick = {
                syncRequestedCount = rows.size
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
                ReminderVersion(stringResource(R.string.account_ui_local), local, use24Hour)
                ReminderVersion(stringResource(R.string.account_ui_cloud), conflict.remote, use24Hour)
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
private fun ReminderVersion(label: String, item: Reminder?, use24Hour: Boolean) {
    Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    if (item == null) {
        Text(stringResource(R.string.util_deleted))
        return
    }
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    val date = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
            .withDecimalStyle(java.time.format.DecimalStyle.of(locale))
    }
    val clock = remember(locale, use24Hour) { reminderClockFormatter(locale, use24Hour) }
    val deviceZone = remember { ZoneId.systemDefault() }
    val zone = remember(item.zone, deviceZone) {
        runCatching { ZoneId.of(item.zone) }.getOrElse { deviceZone }
    }
    val whenDue = Instant.ofEpochMilli(item.dueAt).atZone(zone)
    val dueText = "${whenDue.format(date)} · ${whenDue.format(clock)}"
    Text(item.title, style = MaterialTheme.typography.titleMedium)
    Text(
        if (zone != deviceZone) "$dueText · ${zone.getDisplayName(java.time.format.TextStyle.SHORT, locale)}"
        else dueText,
    )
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
        val spokenLanguage = remember(item.languageTag, locale) { formatLanguageName(item.languageTag, locale) }
        val prefix = spokenLanguage?.let { "$it · " }.orEmpty()
        Text(prefix + item.announcementText)
    }
}

private fun formatLanguageName(languageTag: String, locale: Locale): String? {
    val clean = languageTag.trim().takeIf { it.isNotEmpty() } ?: return null
    val display = Locale.forLanguageTag(clean).getDisplayLanguage(locale)
    return display.takeIf { it.isNotBlank() && !it.equals("und", ignoreCase = true) }
        ?.replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
}

@Composable
fun GuestImportScreen(
    reminders: List<Reminder>,
    notes: List<QuickNote>,
    onContinue: (Set<String>, Set<String>, Set<String>) -> Unit,
    onSkip: () -> Unit,
    busy: Boolean,
    modifier: Modifier = Modifier,
    utilityCounts: Map<String, Int> = emptyMap(),
) {
    val noteType = stringResource(R.string.account_ui_note)
    val todoType = stringResource(R.string.account_ui_todo)
    val utilitiesLocale = LocalConfiguration.current.locales[0]
    val utilityNumbers = remember(utilitiesLocale) { NumberFormat.getIntegerInstance(utilitiesLocale) }
    val utilityLabels = mapOf(
        "expenses" to stringResource(R.string.ui_expenses),
        "habits" to stringResource(R.string.ui_habits),
        "focus_logs" to stringResource(R.string.ui_recent_sessions),
    )
    val utilityItems = utilityLabels.mapNotNull { (kind, label) ->
        utilityCounts[kind]?.takeIf { it > 0 }?.let { "utility:$kind" to "$label (${utilityNumbers.format(it)})" }
    }
    val items = remember(reminders, notes, noteType, todoType, utilityItems) {
        reminders.map { it.id to it.title } + notes.map {
            "note:${it.id}" to (if (it.checklist) todoType else noteType) + " · " +
                it.title.ifBlank { it.content.lineSequence().firstOrNull().orEmpty().take(80) }
        } + utilityItems
    }
    val allIds = remember(items) { items.map { it.first } }
    var deselected by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    val deselectedSet = remember(deselected) { deselected.toSet() }
    val selected = remember(allIds, deselectedSet) { allIds.filterTo(linkedSetOf()) { it !in deselectedSet } }
    val allSelected = allIds.isNotEmpty() && selected.size == allIds.size

    val colors = MaterialTheme.colorScheme
    val noteIds = remember(notes) { notes.filter { !it.checklist }.map { "note:${it.id}" }.toSet() }
    val todoIds = remember(notes) { notes.filter { it.checklist }.map { "note:${it.id}" }.toSet() }
    Box(modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 520.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            PingMeeBrandBar()
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(
                stringResource(R.string.account_ui_import),
                Modifier.fillMaxWidth().semantics { heading() },
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
            )
            Text(
                stringResource(R.string.account_ui_import_hint),
                Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.onSurfaceVariant,
            )
            GuestImportIllustration(Modifier.padding(vertical = 4.dp))
            if (items.isEmpty()) {
                Text(stringResource(R.string.pm_no_reminders_here_yet), color = colors.onSurfaceVariant, modifier = Modifier.fillMaxWidth())
            } else if (items.size > 1) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val locale = LocalConfiguration.current.locales[0]
                    val numbers = remember(locale) { NumberFormat.getIntegerInstance(locale) }
                    Text(
                        "${numbers.format(selected.size)}/${numbers.format(items.size)}",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onSurfaceVariant,
                    )
                    TextButton(
                        onClick = {
                            deselected = if (allSelected) ArrayList(allIds) else arrayListOf()
                        },
                        enabled = !busy,
                    ) {
                        Text(stringResource(if (allSelected) R.string.guest_import_clear_all else R.string.guest_import_select_all))
                    }
                }
            }
            items.forEach { (id, label) ->
                val checked = id !in deselectedSet
                val toggle: (Boolean) -> Unit = { add ->
                    deselected = if (add) ArrayList(deselected - id) else ArrayList((deselected + id).distinct())
                }
                val itemGlyph = when (id) {
                    in todoIds -> "Tasks"
                    in noteIds -> "Notes"
                    "utility:expenses" -> "Expenses"
                    "utility:habits" -> "Habit"
                    "utility:focus_logs" -> "Focus"
                    else -> "Planner"
                }
                Surface(
                    Modifier.fillMaxWidth().heightIn(min = 58.dp).toggleable(checked, !busy, Role.Checkbox, toggle),
                    shape = RoundedCornerShape(18.dp),
                    color = colors.secondaryContainer.copy(alpha = if (checked) 0.72f else 0.35f),
                    border = BorderStroke(1.dp, if (checked) colors.secondary.copy(alpha = 0.4f) else colors.outlineVariant),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Surface(
                            modifier = Modifier.size(26.dp),
                            shape = RoundedCornerShape(8.dp),
                            color = if (checked) colors.secondary else Color.Transparent,
                            border = if (checked) null else BorderStroke(1.5.dp, colors.outlineVariant),
                        ) {
                            if (checked) {
                                Box(contentAlignment = Alignment.Center) {
                                    CatalogIcon(
                                        PingMeeIcons.Check,
                                        contentDescription = null,
                                        tint = colors.onSecondary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                        Text(
                            label,
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurface,
                        )
                        if (itemGlyph != "Planner") {
                            Surface(
                                Modifier.size(32.dp),
                                shape = RoundedCornerShape(9.dp),
                                color = colors.primaryContainer,
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Glyph(itemGlyph, modifier = Modifier.size(16.dp), color = colors.primary)
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.size(4.dp))
            PingMeeGradientPillButton(
                text = stringResource(R.string.account_ui_import_selected),
                enabled = !busy && selected.isNotEmpty(),
                onClick = {
                    onContinue(
                        reminders.filter { it.id in selected }.map { it.id }.toSet(),
                        notes.filter { "note:${it.id}" in selected }.map { it.id }.toSet(),
                        utilityCounts.keys.filter { "utility:$it" in selected }.toSet(),
                    )
                },
            )
            PingMeeSoftPillButton(
                text = stringResource(R.string.setup_not_now),
                enabled = !busy,
                onClick = onSkip,
            )
        }
    }
}

@Composable
private fun GuestImportIllustration(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Canvas(modifier.size(width = 160.dp, height = 112.dp)) {
        val w = size.width
        val h = size.height
        // Clipboard body
        val boardLeft = w * 0.16f
        val boardTop = h * 0.14f
        val boardW = w * 0.46f
        val boardH = h * 0.74f
        drawRoundRect(
            color = colors.secondary.copy(alpha = 0.25f),
            topLeft = Offset(boardLeft, boardTop + h * 0.04f),
            size = Size(boardW, boardH),
            cornerRadius = CornerRadius(w * 0.08f),
        )
        drawRoundRect(
            color = colors.secondary,
            topLeft = Offset(boardLeft, boardTop),
            size = Size(boardW, boardH),
            cornerRadius = CornerRadius(w * 0.08f),
        )
        // Paper sheet inside clipboard
        val sheetPad = w * 0.04f
        drawRoundRect(
            color = colors.surface,
            topLeft = Offset(boardLeft + sheetPad, boardTop + sheetPad * 1.4f),
            size = Size(boardW - sheetPad * 2f, boardH - sheetPad * 2.4f),
            cornerRadius = CornerRadius(w * 0.04f),
        )
        // Top clip
        drawRoundRect(
            color = colors.primary,
            topLeft = Offset(boardLeft + boardW * 0.28f, boardTop - h * 0.06f),
            size = Size(boardW * 0.44f, h * 0.14f),
            cornerRadius = CornerRadius(w * 0.04f),
        )
        // Two check boxes + bars on sheet
        listOf(0.36f, 0.58f).forEach { yPct ->
            drawRoundRect(
                color = colors.secondary,
                topLeft = Offset(boardLeft + boardW * 0.18f, boardTop + boardH * yPct),
                size = Size(w * 0.075f, w * 0.075f),
                cornerRadius = CornerRadius(w * 0.02f),
            )
            drawRoundRect(
                color = colors.primaryContainer,
                topLeft = Offset(boardLeft + boardW * 0.38f, boardTop + boardH * (yPct + 0.03f)),
                size = Size(boardW * 0.44f, h * 0.055f),
                cornerRadius = CornerRadius(h * 0.028f),
            )
        }
        // Accent burst lines top-left
        val ray = colors.secondary.copy(alpha = 0.7f)
        drawLine(ray, Offset(w * 0.10f, h * 0.22f), Offset(w * 0.04f, h * 0.14f), 2.5.dp.toPx(), StrokeCap.Round)
        drawLine(ray, Offset(w * 0.09f, h * 0.33f), Offset(w * 0.02f, h * 0.31f), 2.5.dp.toPx(), StrokeCap.Round)
        // Curved arrow to person silhouette
        val arrow = Path().apply {
            moveTo(w * 0.56f, h * 0.28f)
            quadraticTo(w * 0.72f, h * 0.20f, w * 0.75f, h * 0.42f)
        }
        drawPath(arrow, colors.primary, style = Stroke(3.2.dp.toPx(), cap = StrokeCap.Round))
        drawLine(colors.primary, Offset(w * 0.70f, h * 0.38f), Offset(w * 0.75f, h * 0.43f), 3.dp.toPx(), StrokeCap.Round)
        drawLine(colors.primary, Offset(w * 0.80f, h * 0.37f), Offset(w * 0.75f, h * 0.43f), 3.dp.toPx(), StrokeCap.Round)
        // Person silhouette bottom-right
        drawCircle(colors.secondary.copy(alpha = 0.75f), w * 0.08f, Offset(w * 0.75f, h * 0.60f))
        drawRoundRect(
            color = colors.primaryContainer,
            topLeft = Offset(w * 0.61f, h * 0.70f),
            size = Size(w * 0.28f, h * 0.19f),
            cornerRadius = CornerRadius(w * 0.09f),
        )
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
