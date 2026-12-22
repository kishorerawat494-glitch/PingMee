package com.pingmee.app.ui.auth

import com.pingmee.app.ui.theme.PingMeeIcons

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import com.pingmee.app.ui.theme.Glyph
import com.pingmee.app.ui.theme.PingMeeBrandBar
import com.pingmee.app.ui.theme.PingMeeGradientPillButton
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pingmee.app.R
import kotlinx.coroutines.launch
import java.util.Locale

enum class SetupAccess { AVAILABLE, REQUEST, SETTINGS }

val OnboardingLanguageTags: List<String> = listOf(
    "en", "hi-IN", "ta-IN", "es", "fr", "ar", "ja", "ko", "ru", "de", "it", "pt", "id",
)

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun OnboardingScreen(
    languageTag: String,
    notificationAccess: SetupAccess,
    micAccess: SetupAccess,
    onLanguageChange: (String) -> Unit,
    onConsent: suspend (Boolean) -> Boolean,
    onEnableNotifications: () -> Unit,
    onExactAlarms: () -> Unit,
    onFullScreen: () -> Unit,
    onRequestMic: () -> Unit,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var step by rememberSaveable { mutableIntStateOf(1) }
    var agreed by rememberSaveable { mutableStateOf(false) }
    var voice by rememberSaveable { mutableStateOf(false) }
    var committing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val deviceConfiguration = androidx.compose.ui.platform.LocalConfiguration.current
    val localized = remember(context, deviceConfiguration, languageTag) {
        context.createConfigurationContext(android.content.res.Configuration(deviceConfiguration).apply {
            setLocale(Locale.forLanguageTag(languageTag))
        })
    }
    val configuration = localized.resources.configuration

    fun finish(enableVoice: Boolean) {
        if (committing || !agreed) return
        committing = true
        scope.launch {
            try {
                if (onConsent(enableVoice)) onContinue()
            } finally {
                committing = false
            }
        }
    }

    BackHandler(step == 2 && !committing) { step = 1 }
    androidx.compose.runtime.CompositionLocalProvider(
        LocalContext provides localized,
        androidx.compose.ui.platform.LocalConfiguration provides configuration,
        androidx.compose.ui.platform.LocalLayoutDirection provides if (
            configuration.layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL
        ) androidx.compose.ui.unit.LayoutDirection.Rtl else androidx.compose.ui.unit.LayoutDirection.Ltr,
    ) {
        val health = rememberAlarmHealth()
        val links = LocalUriHandler.current
        val colors = MaterialTheme.colorScheme
        val scroll = androidx.compose.runtime.key(step) { rememberScrollState() }
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 520.dp).fillMaxSize().padding(horizontal = 20.dp)) {
                PingMeeBrandBar(
                    modifier = Modifier.padding(vertical = 8.dp),
                    onBack = if (step == 2 && !committing) ({ step = 1 }) else null,
                    trailing = {
                        OnboardingLanguageMenu(languageTag, onLanguageChange, enabled = !committing)
                    },
                )
                Column(
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(if (step == 1) 12.dp else 7.dp),
                ) {
                    if (step == 1) {
                        SetupHeroIllustration(Modifier.fillMaxWidth().height(176.dp))
                        Text(
                            stringResource(R.string.setup_welcome_title),
                            Modifier.fillMaxWidth().semantics { heading() },
                            style = MaterialTheme.typography.headlineMedium,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            stringResource(R.string.tour_setup_hint),
                            Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                            color = colors.onSurfaceVariant,
                        )
                        listOf(
                            Triple("Speak", R.string.tour_say, R.string.tour_say_hint),
                            Triple("Clock", R.string.tour_exact, R.string.tour_exact_hint),
                            Triple("Family", R.string.tour_share, R.string.tour_share_hint),
                        ).forEach { (icon, title, detail) ->
                            Row(
                                Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Glyph(icon, Modifier.size(28.dp))
                                Column {
                                    Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
                                    Text(stringResource(detail), style = MaterialTheme.typography.bodySmall,
                                        color = colors.onSurfaceVariant)
                                }
                            }
                        }
                    } else {
                        Text(stringResource(R.string.setup_second_step), style = MaterialTheme.typography.labelMedium,
                            color = colors.primary)
                        Text(stringResource(R.string.setup_quick_title), Modifier.semantics { heading() },
                            style = MaterialTheme.typography.headlineMedium)
                        val settings = stringResource(R.string.setup_a_settings)
                        val allow = stringResource(R.string.tour_allow)
                        SetupChecklistRow("Inbox", stringResource(R.string.tour_notifications),
                            stringResource(R.string.tour_notifications_hint),
                            notificationAccess == SetupAccess.AVAILABLE,
                            if (notificationAccess == SetupAccess.REQUEST) allow else settings,
                            onEnableNotifications)
                        HorizontalDivider()
                        SetupChecklistRow("Clock", stringResource(R.string.tour_exact),
                            stringResource(R.string.tour_exact_hint), health.exact, settings, onExactAlarms)
                        HorizontalDivider()
                        SetupChecklistRow("Important", stringResource(R.string.tour_fullscreen),
                            stringResource(R.string.tour_fullscreen_hint), health.fullScreen, settings, onFullScreen)
                        HorizontalDivider()
                        Surface(
                            Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            color = colors.surface,
                            border = BorderStroke(1.dp, colors.outlineVariant),
                        ) {
                            Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                                Row(
                                    Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                        .toggleable(voice, enabled = !committing, role = Role.Switch,
                                            onValueChange = { voice = it }),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Glyph("Speak", Modifier.size(24.dp))
                                    Text(stringResource(R.string.setup_a_enable_voice), Modifier.weight(1f),
                                        style = MaterialTheme.typography.titleSmall)
                                    Switch(checked = voice, onCheckedChange = null, enabled = !committing)
                                }
                                Text(stringResource(R.string.setup_a_voice), style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant)
                                if (voice) {
                                    if (micAccess == SetupAccess.AVAILABLE) {
                                        Text("✓ " + stringResource(R.string.setup_a_ready),
                                            Modifier.padding(vertical = 8.dp).align(Alignment.End),
                                            color = colors.primary)
                                    } else {
                                        val action = if (micAccess == SetupAccess.REQUEST) allow else settings
                                        val micLabel = stringResource(R.string.setup_mic_title)
                                        val description = stringResource(R.string.tour_action, action, micLabel)
                                        TextButton(onClick = onRequestMic, enabled = !committing,
                                            modifier = Modifier.align(Alignment.End)
                                                .semantics { contentDescription = description }) {
                                            Text(action)
                                        }
                                    }
                                }
                            }
                        }
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                .toggleable(agreed, enabled = !committing, role = Role.Checkbox,
                                    onValueChange = { agreed = it }),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = agreed, onCheckedChange = null, enabled = !committing)
                            Text(stringResource(R.string.setup_a_adult), Modifier.padding(start = 8.dp),
                                style = MaterialTheme.typography.bodySmall)
                        }
                        androidx.compose.foundation.layout.FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            TextButton(onClick = { runCatching { links.openUri("https://www.pingmeeapp.in/terms/") } }) {
                                Text(stringResource(R.string.setup_terms_open))
                            }
                            TextButton(onClick = { runCatching { links.openUri("https://www.pingmeeapp.in/privacy/") } }) {
                                Text(stringResource(R.string.setup_notice_open))
                            }
                        }
                    }
                }
                if (step == 1) {
                    PingMeeGradientPillButton(stringResource(R.string.setup_a_get_started), { step = 2 },
                        modifier = Modifier.fillMaxWidth())
                } else {
                    PingMeeGradientPillButton(stringResource(R.string.setup_a_continue), { finish(voice) },
                        modifier = Modifier.fillMaxWidth(), enabled = agreed && !committing)
                    TextButton(onClick = { finish(false) }, modifier = Modifier.fillMaxWidth(),
                        enabled = agreed && !committing) { Text(stringResource(R.string.setup_a_skip)) }
                }
                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                ) {
                    (1..2).forEach { index ->
                        Box(Modifier.size(8.dp).clip(CircleShape)
                            .background(if (index == step) colors.primary else colors.outlineVariant))
                    }
                }
            }
        }
    }
}

@Composable
private fun OnboardingLanguageMenu(languageTag: String, onLanguageChange: (String) -> Unit, enabled: Boolean) {
    var open by remember { mutableStateOf(false) }
    val label = stringResource(R.string.tour_language)
    val selected = languageName(languageTag)
    Box {
        OutlinedButton(
            onClick = { open = true },
            enabled = enabled,
            modifier = Modifier.widthIn(max = 132.dp).semantics { contentDescription = "$label · $selected" },
        ) {
            Text("$selected ▾", maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            OnboardingLanguageTags.forEach { tag ->
                DropdownMenuItem(text = {
                    Text(if (tag == languageTag) "✓ " + languageName(tag) else languageName(tag))
                }, onClick = {
                    open = false
                    onLanguageChange(tag)
                })
            }
        }
    }
}

@Composable
private fun SetupChecklistRow(icon: String, label: String, detail: String, ready: Boolean,
    action: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Glyph(icon, Modifier.size(24.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleSmall)
            Text(detail, style = MaterialTheme.typography.bodySmall)
        }
        if (ready) Text("✓ " + stringResource(R.string.setup_a_ready))
        else {
            val description = stringResource(R.string.tour_action, action, label)
            TextButton(
                onClick = onClick,
                modifier = Modifier.widthIn(max = 148.dp).heightIn(min = 48.dp)
                    .semantics { contentDescription = description },
            ) { Text(action) }
        }
    }
}

@Composable
private fun SetupHeroIllustration(modifier: Modifier = Modifier) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Image(
            painter = painterResource(PingMeeIcons.onboarding_hero_setup),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxHeight(),
        )
    }
}

@Composable
fun ReminderLanguagePicker(
    languageTag: String,
    onLanguageChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val pickerLabel = stringResource(R.string.tour_language)
    val selectedName = remember(languageTag) { languageName(languageTag) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(pickerLabel, style = MaterialTheme.typography.titleMedium)
        Box {
            OutlinedButton(
                onClick = { expanded = true },
                enabled = enabled,
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = "$pickerLabel · $selectedName" },
            ) {
                Text(selectedName)
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                OnboardingLanguageTags.forEach { tag ->
                    val isSelected = tag.equals(languageTag, ignoreCase = true)
                    val label = languageName(tag)
                    DropdownMenuItem(
                        text = {
                            Text(
                                if (isSelected) "✓ $label" else label,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                        },
                        onClick = {
                            expanded = false
                            onLanguageChange(tag)
                        },
                    )
                }
            }
        }
        Text(
            stringResource(R.string.tour_language_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun rememberAlarmHealth(): AlarmHealth {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var health by remember(context) { mutableStateOf(readAlarmHealth(context)) }
    DisposableEffect(context, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) health = readAlarmHealth(context)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    return health
}

@Composable
fun AlarmHealthCard(
    onExactAlarms: () -> Unit,
    onFullScreen: () -> Unit,
    onBatterySettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val health = rememberAlarmHealth()
    Card(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(
                stringResource(R.string.tour_reliability),
                Modifier.semantics { heading() }.padding(bottom = 4.dp),
                style = MaterialTheme.typography.titleLarge,
            )
            SetupRow(
                stringResource(R.string.tour_exact),
                if (health.exact) stringResource(R.string.tour_exact_on)
                else stringResource(R.string.tour_exact_off),
                health.exact.asSetupAccess(),
                stringResource(R.string.tour_allow),
                onExactAlarms,
            )
            HorizontalDivider()
            SetupRow(
                stringResource(R.string.tour_fullscreen),
                if (health.fullScreen) stringResource(R.string.tour_full_on)
                else stringResource(R.string.tour_full_off),
                health.fullScreen.asSetupAccess(),
                stringResource(R.string.tour_allow),
                onFullScreen,
            )
            HorizontalDivider()
            SetupRow(
                stringResource(R.string.tour_background),
                if (health.batteryUnrestricted) stringResource(R.string.tour_battery_off)
                else stringResource(R.string.tour_battery_on),
                health.batteryUnrestricted.asSetupAccess(),
                stringResource(R.string.tour_allow),
                onBatterySettings,
            )
        }
    }
}

@Composable
private fun SetupRow(
    title: String,
    description: String,
    access: SetupAccess,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        when (access) {
            SetupAccess.AVAILABLE -> Text(
                "✓ " + stringResource(R.string.tour_allowed),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            SetupAccess.REQUEST, SetupAccess.SETTINGS -> {
                val label = actionLabel.ifBlank { stringResource(R.string.tour_settings) }
                val action = stringResource(R.string.tour_action, label, title)
                TextButton(
                    onClick = onAction,
                    modifier = Modifier.widthIn(max = 144.dp).semantics { contentDescription = action },
                ) { Text(label) }
            }
        }
    }
}

private fun Boolean.asSetupAccess() = if (this) SetupAccess.AVAILABLE else SetupAccess.SETTINGS

internal fun languageName(tag: String): String {
    val locale = Locale.forLanguageTag(tag)
    return locale.getDisplayLanguage(locale).replaceFirstChar {
        if (it.isLowerCase()) it.titlecase(locale) else it.toString()
    }.ifBlank { "English" }
}

private data class AlarmHealth(
    val exact: Boolean,
    val fullScreen: Boolean,
    val batteryUnrestricted: Boolean,
)

private fun readAlarmHealth(context: Context) = AlarmHealth(
    exact = Build.VERSION.SDK_INT < 31 || runCatching {
        context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() == true
    }.getOrDefault(false),
    fullScreen = Build.VERSION.SDK_INT < 34 || runCatching {
        context.getSystemService(NotificationManager::class.java)?.canUseFullScreenIntent() == true
    }.getOrDefault(false),
    batteryUnrestricted = runCatching {
        context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == true
    }.getOrDefault(false),
)
