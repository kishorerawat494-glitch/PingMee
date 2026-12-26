package com.pingmee.app.ui.auth

import com.pingmee.app.ui.theme.PageBackdrop
import com.pingmee.app.ui.theme.pingMeePageBackdrop
import com.pingmee.app.ui.theme.PingMeeIcons

import android.Manifest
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

@Composable
internal fun permissionLabel(access: SetupAccess) = stringResource(when (access) {
    SetupAccess.AVAILABLE -> R.string.setup_a_ready
    SetupAccess.REQUEST -> R.string.tour_allow
    SetupAccess.SETTINGS -> R.string.setup_a_settings
})

internal fun setupRequests(
    notifications: SetupAccess,
    notificationsReviewed: Boolean,
    voice: Boolean,
    microphone: SetupAccess,
): List<String> = buildList {
    if (!notificationsReviewed && notifications == SetupAccess.REQUEST) add(Manifest.permission.POST_NOTIFICATIONS)
    if (voice && microphone == SetupAccess.REQUEST) add(Manifest.permission.RECORD_AUDIO)
}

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
    onContinue: (List<String>) -> Unit,
    modifier: Modifier = Modifier,
) {
    var step by rememberSaveable { mutableIntStateOf(1) }
    var agreed by rememberSaveable { mutableStateOf(false) }
    var voice by rememberSaveable { mutableStateOf(false) }
    var notificationsReviewed by rememberSaveable { mutableStateOf(false) }
    var exactReviewed by rememberSaveable { mutableStateOf(false) }
    var fullScreenReviewed by rememberSaveable { mutableStateOf(false) }
    var committing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val deviceConfiguration = androidx.compose.ui.platform.LocalConfiguration.current
    val localized = remember(context, deviceConfiguration, languageTag) {
        android.view.ContextThemeWrapper(context, context.theme).apply {
            applyOverrideConfiguration(android.content.res.Configuration(deviceConfiguration).apply {
                setLocale(Locale.forLanguageTag(languageTag))
            })
        }
    }
    val configuration = localized.resources.configuration

    fun finish(skip: Boolean) {
        if (committing || !agreed) return
        committing = true
        val enableVoice = !skip && voice
        val requested = if (skip) emptyList() else setupRequests(
            notificationAccess, notificationsReviewed, enableVoice, micAccess,
        )
        scope.launch {
            try {
                if (onConsent(enableVoice)) onContinue(requested)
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
        val reviewExact = {
            exactReviewed = true
            onExactAlarms()
        }
        val reviewFullScreen = {
            fullScreenReviewed = true
            onFullScreen()
        }
        val links = LocalUriHandler.current
        val colors = MaterialTheme.colorScheme
        val scroll = androidx.compose.runtime.key(step) { rememberScrollState() }
        Box(modifier.fillMaxSize().pingMeePageBackdrop(if (step == 1) PageBackdrop.WELCOME else PageBackdrop.SETUP),
            contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 520.dp).fillMaxSize().padding(horizontal = 20.dp)) {
                PingMeeBrandBar(
                    modifier = Modifier.padding(vertical = 8.dp),
                    onBack = if (step == 2 && !committing) ({ step = 1 }) else null,
                    trailing = {
                        OnboardingLanguageMenu(languageTag, onLanguageChange, enabled = !committing)
                    },
                )
                HorizontalDivider(color = colors.outlineVariant)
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
                        Text(stringResource(R.string.setup_second_step), Modifier.padding(top = 10.dp),
                            style = MaterialTheme.typography.labelMedium, color = colors.primary)
                        Text(stringResource(R.string.setup_quick_title), Modifier.semantics { heading() },
                            style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                        Text(stringResource(R.string.tour_setup_hint), Modifier.padding(bottom = 6.dp),
                            style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                        Surface(
                            Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            color = colors.surface,
                            border = BorderStroke(1.dp, colors.outlineVariant),
                        ) {
                            Column {
                                SetupChecklistRow("Inbox", stringResource(R.string.tour_notifications),
                                    stringResource(R.string.tour_notifications_hint), notificationAccess, enabled = !committing) {
                                    notificationsReviewed = true
                                    onEnableNotifications()
                                }
                                HorizontalDivider()
                                SetupChecklistRow("Clock", stringResource(R.string.tour_exact),
                                    stringResource(R.string.tour_exact_hint), health.exact.asSetupAccess(), enabled = !committing, onClick = reviewExact)
                                HorizontalDivider()
                                SetupChecklistRow("Important", stringResource(R.string.tour_fullscreen),
                                    stringResource(R.string.tour_fullscreen_hint), health.fullScreen.asSetupAccess(), enabled = !committing, onClick = reviewFullScreen)
                                HorizontalDivider()
                                Row(
                                    Modifier.fillMaxWidth().heightIn(min = 56.dp)
                                        .toggleable(voice, enabled = !committing, role = Role.Switch,
                                            onValueChange = { voice = it }).padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    SetupIcon("Speak")
                                    Text(stringResource(R.string.setup_a_enable_voice), Modifier.weight(1f),
                                        style = MaterialTheme.typography.titleSmall)
                                    Switch(checked = voice, onCheckedChange = null, enabled = !committing)
                                }
                                if (voice) {
                                    Text(stringResource(R.string.setup_a_voice), Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                                    SetupChecklistRow("Speak", stringResource(R.string.setup_mic_title),
                                        stringResource(R.string.setup_mic_hint).takeIf { micAccess != SetupAccess.AVAILABLE },
                                        micAccess, enabled = !committing, onClick = onRequestMic)
                                }
                            }
                        }
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                            .background(colors.primaryContainer.copy(alpha = 0.4f)).padding(horizontal = 12.dp)) {
                            Row(
                                Modifier.fillMaxWidth()
                                    .toggleable(agreed, enabled = !committing, role = Role.Checkbox,
                                        onValueChange = { agreed = it }).heightIn(min = 48.dp).padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(stringResource(R.string.setup_a_adult), Modifier.weight(1f).padding(end = 8.dp),
                                    style = MaterialTheme.typography.titleSmall)
                                Checkbox(checked = agreed, onCheckedChange = null, enabled = !committing)
                            }
                            androidx.compose.foundation.layout.FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                TextButton(
                                    onClick = { runCatching { links.openUri("https://www.pingmeeapp.in/terms/") } },
                                    enabled = !committing,
                                ) {
                                    Text(stringResource(R.string.setup_terms_open))
                                }
                                TextButton(
                                    onClick = { runCatching { links.openUri("https://www.pingmeeapp.in/privacy/") } },
                                    enabled = !committing,
                                ) {
                                    Text(stringResource(R.string.setup_notice_open))
                                }
                            }
                        }
                    }
                }
                if (step == 1) {
                    PingMeeGradientPillButton(stringResource(R.string.setup_a_get_started), { step = 2 },
                        modifier = Modifier.fillMaxWidth())
                } else {
                    val next = when {
                        !health.exact && !exactReviewed -> R.string.tour_exact
                        !health.fullScreen && !fullScreenReviewed -> R.string.tour_fullscreen
                        else -> null
                    }
                    val label = if (next == null) stringResource(R.string.setup_a_continue)
                    else stringResource(R.string.tour_action, stringResource(R.string.setup_a_settings), stringResource(next))
                    PingMeeGradientPillButton(label, {
                        when (next) {
                            R.string.tour_exact -> reviewExact()
                            R.string.tour_fullscreen -> reviewFullScreen()
                            else -> finish(skip = false)
                        }
                    },
                        modifier = Modifier.fillMaxWidth(), enabled = agreed && !committing)
                    TextButton(onClick = { finish(skip = true) }, modifier = Modifier.fillMaxWidth(),
                        enabled = agreed && !committing) { Text(stringResource(R.string.setup_a_skip)) }
                }
                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                ) {
                    (1..2).forEach { index ->
                        Box(Modifier.size(if (index == step) 18.dp else 8.dp, 8.dp).clip(CircleShape)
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
            modifier = Modifier.semantics { contentDescription = "$label · $selected" },
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    selected,
                    modifier = Modifier.weight(1f, fill = false),
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
                Text("▾", maxLines = 1)
            }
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
private fun SetupIcon(icon: String) {
    Box(Modifier.size(36.dp).clip(RoundedCornerShape(11.dp))
        .background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
        Glyph(icon, Modifier.size(20.dp))
    }
}

@Composable
private fun SetupChecklistRow(
    icon: String,
    label: String,
    detail: String?,
    access: SetupAccess,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val action = permissionLabel(access)
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        SetupIcon(icon)
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleSmall)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        if (access == SetupAccess.AVAILABLE) {
            Text(
                action,
                modifier = Modifier.clip(CircleShape).background(colors.secondaryContainer)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                style = MaterialTheme.typography.labelLarge,
                color = colors.onSecondaryContainer,
            )
        } else {
            val description = stringResource(R.string.tour_action, action, label)
            TextButton(
                onClick = onClick,
                enabled = enabled,
                modifier = Modifier.heightIn(min = 48.dp)
                    .semantics { contentDescription = description },
            ) { Text(action, Modifier.clip(CircleShape).background(colors.primaryContainer)
                .padding(horizontal = 10.dp, vertical = 6.dp), color = colors.onPrimaryContainer) }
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
