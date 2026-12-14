package com.pingmee.app.ui.auth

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pingmee.app.R
import java.util.Locale

enum class SetupAccess { AVAILABLE, REQUEST, SETTINGS }

val OnboardingLanguageTags: List<String> = listOf(
    "en", "hi-IN", "ta-IN", "es", "fr", "ar", "ja", "ko", "ru", "de", "it", "pt", "id",
)

private const val LAST_TOUR_STEP = 3

@Composable
fun OnboardingScreen(
    languageTag: String,
    notificationAccess: SetupAccess,
    onLanguageChange: (String) -> Unit,
    onEnableNotifications: () -> Unit,
    onExactAlarms: () -> Unit,
    onFullScreen: () -> Unit,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    var completed by remember { mutableStateOf(false) }
    val safeStep = step.coerceIn(0, LAST_TOUR_STEP)
    val health = rememberAlarmHealth()
    val allPermissionsReady = notificationAccess == SetupAccess.AVAILABLE && health.exact && health.fullScreen

    fun finishOnboarding() {
        if (completed) return
        completed = true
        onContinue()
    }

    BackHandler(enabled = safeStep > 0 && !completed) { step = (safeStep - 1).coerceAtLeast(0) }
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 480.dp).fillMaxSize()) {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(key(safeStep) { rememberScrollState() })
                    .padding(horizontal = 24.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) page@{
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Image(
                        painterResource(R.drawable.pingmee_auth_mark),
                        contentDescription = null,
                        modifier = Modifier.size(40.dp),
                    )
                    Text(
                        stringResource(R.string.app_name),
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.headlineSmall,
                        fontFamily = FontFamily.Serif,
                    )
                    if (safeStep > 0) {
                        TextButton(onClick = ::finishOnboarding, enabled = !completed) {
                            Text(stringResource(R.string.tour_skip))
                        }
                    }
                }
                if (safeStep > 0) {
                    TourSlide(safeStep - 1)
                    return@page
                }
                Text(
                    stringResource(R.string.tour_setup),
                    Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineLarge,
                    fontFamily = FontFamily.Serif,
                )
                Text(
                    stringResource(R.string.tour_setup_hint),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                        SetupRow(
                            stringResource(R.string.tour_notifications),
                            stringResource(R.string.tour_notifications_hint),
                            notificationAccess,
                            stringResource(R.string.tour_allow),
                            onEnableNotifications,
                        )
                        HorizontalDivider()
                        SetupRow(
                            stringResource(R.string.tour_exact),
                            stringResource(R.string.tour_exact_hint),
                            health.exact.asSetupAccess(),
                            stringResource(R.string.tour_configure),
                            onExactAlarms,
                        )
                        HorizontalDivider()
                        SetupRow(
                            stringResource(R.string.tour_fullscreen),
                            stringResource(R.string.tour_fullscreen_hint),
                            health.fullScreen.asSetupAccess(),
                            stringResource(R.string.tour_configure),
                            onFullScreen,
                        )
                    }
                }
                Text(
                    stringResource(R.string.tour_mic),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
                ReminderLanguagePicker(languageTag, onLanguageChange)
            }

            Surface(tonalElevation = 1.dp) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (safeStep > 0) {
                            OutlinedButton(
                                onClick = { step = (safeStep - 1).coerceAtLeast(0) },
                                enabled = !completed,
                            ) { Text(stringResource(R.string.tour_back)) }
                        }
                        Button(
                            onClick = {
                                if (safeStep >= LAST_TOUR_STEP) finishOnboarding() else step = (safeStep + 1).coerceAtMost(LAST_TOUR_STEP)
                            },
                            enabled = !completed,
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.weight(1f).heightIn(min = 50.dp),
                        ) {
                            Text(if (safeStep >= LAST_TOUR_STEP) stringResource(R.string.tour_start) else stringResource(R.string.tour_continue))
                        }
                    }
                    if (safeStep == 0 && !allPermissionsReady) {
                        TextButton(
                            onClick = { step = 1 },
                            enabled = !completed,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(stringResource(R.string.tour_later)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun TourSlide(index: Int) {
    val safeIndex = index.coerceIn(0, 2)
    val title = when (safeIndex) {
        0 -> stringResource(R.string.tour_say)
        1 -> stringResource(R.string.tour_plan)
        else -> stringResource(R.string.tour_share)
    }
    val description = when (safeIndex) {
        0 -> stringResource(R.string.tour_say_hint)
        1 -> stringResource(R.string.tour_plan_hint)
        else -> stringResource(R.string.tour_share_hint)
    }
    val example = when (safeIndex) {
        0 -> stringResource(R.string.tour_medicine)
        1 -> stringResource(R.string.tour_friday)
        else -> stringResource(R.string.tour_vitamins)
    }
    val detail = when (safeIndex) {
        0 -> stringResource(R.string.tour_evening)
        1 -> stringResource(R.string.tour_agenda)
        else -> stringResource(R.string.tour_father)
    }
    val colors = MaterialTheme.colorScheme
    val exampleGlyph = when (safeIndex) {
        0 -> "Microphone"
        1 -> "Planner"
        else -> "Family"
    }
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            title,
            Modifier.fillMaxWidth().semantics { heading() },
            style = MaterialTheme.typography.headlineLarge,
            fontFamily = FontFamily.Serif,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            color = colors.onSurface,
        )
        Text(
            description,
            Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            color = colors.onSurfaceVariant,
        )
        Surface(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = colors.primary,
            contentColor = colors.onPrimary,
        ) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = colors.onPrimary.copy(alpha = 0.16f),
                        contentColor = colors.onPrimary,
                    ) {
                        Text(
                            stringResource(R.string.tour_example),
                            Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Surface(
                        Modifier.size(40.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = colors.onPrimary.copy(alpha = 0.16f),
                        contentColor = colors.onPrimary,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            com.pingmee.app.ui.theme.Glyph(
                                exampleGlyph,
                                modifier = Modifier.size(22.dp),
                                color = colors.onPrimary,
                            )
                        }
                    }
                }
                Surface(
                    Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = colors.surface,
                    contentColor = colors.onSurface,
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            example,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurface,
                        )
                        Text(
                            detail,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            repeat(3) { dotIndex ->
                Box(
                    Modifier
                        .padding(horizontal = 3.dp)
                        .width(if (dotIndex == safeIndex) 24.dp else 8.dp)
                        .height(8.dp)
                        .background(
                            if (dotIndex == safeIndex) colors.primary else colors.outlineVariant,
                            CircleShape,
                        ),
                )
            }
            Text(
                stringResource(R.string.tour_step, safeIndex + 1),
                Modifier.padding(start = 8.dp),
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
            )
        }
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

private fun languageName(tag: String): String {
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
