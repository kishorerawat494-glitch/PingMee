package com.pingmee.app.ui.auth

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import com.pingmee.app.ui.theme.Glyph
import com.pingmee.app.ui.theme.PingMeeBrandBar
import com.pingmee.app.ui.theme.PingMeeGradientPillButton
import com.pingmee.app.ui.theme.PingMeeSoftPillButton
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

private enum class SetupStep {
    COMMON_SETUP,
    NOTIFICATIONS,
    EXACT_ALARMS,
    FULL_SCREEN,
    TOUR,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnboardingScreen(
    languageTag: String,
    notificationAccess: SetupAccess,
    micAccess: SetupAccess = SetupAccess.REQUEST,
    initialTermsAccepted: Boolean = false,
    initialAgeConfirmed: Boolean = false,
    initialVoiceConsent: Boolean = false,
    onLanguageChange: (String) -> Unit,
    onTermsAccepted: () -> Unit = {},
    onAgeConfirmed: (Boolean) -> Unit = {},
    onEnableNotifications: () -> Unit,
    onNotificationsReviewed: () -> Unit = {},
    onExactAlarms: () -> Unit,
    onExactAlarmsReviewed: () -> Unit = {},
    onFullScreen: () -> Unit,
    onVoiceConsent: (Boolean) -> Unit = {},
    onRequestMic: () -> Unit = {},
    onTestReminder: () -> Boolean = { false },
    onCancelTestReminder: () -> Unit = {},
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val health = rememberAlarmHealth()
    var stepOrdinal by rememberSaveable { mutableIntStateOf(SetupStep.COMMON_SETUP.ordinal) }
    var wantNotifications by rememberSaveable { mutableStateOf(true) }
    var wantExactAlarms by rememberSaveable { mutableStateOf(true) }
    var wantFullScreen by rememberSaveable { mutableStateOf(false) }
    var wantVoice by rememberSaveable { mutableStateOf(initialVoiceConsent) }
    var age18Confirmed by rememberSaveable { mutableStateOf(initialAgeConfirmed) }
    var showSkipSheet by rememberSaveable { mutableStateOf(false) }
    var completed by remember { mutableStateOf(false) }

    val currentStep = SetupStep.entries[stepOrdinal.coerceIn(0, SetupStep.entries.lastIndex)]
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 3 })
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    val colors = MaterialTheme.colorScheme

    fun nextStepAfter(from: SetupStep): SetupStep {
        val candidates = when (from) {
            SetupStep.COMMON_SETUP -> listOf(SetupStep.NOTIFICATIONS, SetupStep.EXACT_ALARMS, SetupStep.FULL_SCREEN, SetupStep.TOUR)
            SetupStep.NOTIFICATIONS -> listOf(SetupStep.EXACT_ALARMS, SetupStep.FULL_SCREEN, SetupStep.TOUR)
            SetupStep.EXACT_ALARMS -> listOf(SetupStep.FULL_SCREEN, SetupStep.TOUR)
            SetupStep.FULL_SCREEN, SetupStep.TOUR -> listOf(SetupStep.TOUR)
        }
        return candidates.first { candidate ->
            when (candidate) {
                SetupStep.NOTIFICATIONS -> wantNotifications && notificationAccess != SetupAccess.AVAILABLE
                SetupStep.EXACT_ALARMS -> wantExactAlarms && !health.exact
                SetupStep.FULL_SCREEN -> wantFullScreen && !health.fullScreen
                SetupStep.TOUR -> true
                SetupStep.COMMON_SETUP -> false
            }
        }
    }

    fun goTo(next: SetupStep) {
        stepOrdinal = next.ordinal
        if (next == SetupStep.TOUR) {
            scope.launch { pagerState.scrollToPage(0) }
        }
    }

    fun finishOnboarding() {
        if (completed) return
        completed = true
        onTermsAccepted()
        onContinue()
    }

    BackHandler(enabled = currentStep != SetupStep.COMMON_SETUP && !completed) {
        if (currentStep == SetupStep.TOUR) {
            if (pagerState.currentPage > 0) {
                scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
            } else {
                goTo(SetupStep.COMMON_SETUP)
            }
        } else {
            goTo(SetupStep.COMMON_SETUP)
        }
    }

    if (showSkipSheet) {
        val missingNotifications = notificationAccess != SetupAccess.AVAILABLE
        val missingExact = !health.exact
        ModalBottomSheet(
            onDismissRequest = { showSkipSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = colors.surface,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    "Continue without alerts?",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface,
                )
                Text(
                    "You can still create and view your tasks.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
                Surface(
                    Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.outlineVariant),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (missingNotifications) {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Glyph("Bell", modifier = Modifier.size(22.dp), color = colors.primary)
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(stringResource(R.string.tour_notifications), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    Text("Reminder notifications won't appear.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                                }
                            }
                        }
                        if (missingNotifications && missingExact) {
                            HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))
                        }
                        if (missingExact) {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Glyph("Clock", modifier = Modifier.size(22.dp), color = colors.primary)
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("On-time alarms", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    Text("No alarm will be scheduled for the time you set.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
                Button(
                    onClick = { showSkipSheet = false },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                ) {
                    Text("Review access")
                }
                TextButton(
                    onClick = {
                        showSkipSheet = false
                        onNotificationsReviewed()
                        onExactAlarmsReviewed()
                        goTo(SetupStep.TOUR)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Continue without alerts")
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 480.dp).fillMaxSize()) {
            if (currentStep == SetupStep.TOUR) {
                PingMeeBrandBar(
                    centered = true,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 14.dp),
                )
            } else {
                Row(
                    Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Image(
                            painterResource(R.drawable.pingmee_auth_mark),
                            contentDescription = null,
                            modifier = Modifier.size(36.dp).clip(RoundedCornerShape(8.dp)),
                        )
                        Text(
                            stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge,
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface,
                        )
                    }
                    val stepBadge = when (currentStep) {
                        SetupStep.COMMON_SETUP -> "Setup"
                        SetupStep.NOTIFICATIONS -> "1 / 3"
                        SetupStep.EXACT_ALARMS -> "2 / 3"
                        SetupStep.FULL_SCREEN -> "Optional"
                        SetupStep.TOUR -> ""
                    }
                    if (stepBadge.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (currentStep == SetupStep.NOTIFICATIONS || currentStep == SetupStep.EXACT_ALARMS) {
                                colors.secondaryContainer
                            } else {
                                colors.surfaceContainer
                            },
                        ) {
                            Text(
                                stepBadge,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (currentStep == SetupStep.NOTIFICATIONS || currentStep == SetupStep.EXACT_ALARMS) {
                                    colors.onSecondaryContainer
                                } else {
                                    colors.secondary
                                },
                            )
                        }
                    }
                }
            }

            if (currentStep == SetupStep.TOUR) {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    beyondViewportPageCount = 1,
                ) { page ->
                    Box(
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 24.dp, vertical = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        TourSlide(page)
                    }
                }
            } else {
                Column(
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when (currentStep) {
                        SetupStep.COMMON_SETUP -> {
                            SetupHeroIllustration(
                                modifier = Modifier.fillMaxWidth().height(124.dp),
                            )
                            Text(
                                "Make reminders work",
                                Modifier.fillMaxWidth().semantics { heading() },
                                style = MaterialTheme.typography.headlineLarge,
                                fontFamily = FontFamily.Serif,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                color = colors.onSurface,
                            )
                            Text(
                                "Choose what you'd like PingMee to set up on this phone.",
                                Modifier.fillMaxWidth(),
                                style = MaterialTheme.typography.bodyLarge,
                                textAlign = TextAlign.Center,
                                color = colors.onSurfaceVariant,
                            )
                            val allSelected = wantNotifications && wantExactAlarms && wantFullScreen && wantVoice
                            val anySelected = wantNotifications || wantExactAlarms || wantFullScreen || wantVoice
                            Surface(
                                onClick = {
                                    val target = !allSelected
                                    wantNotifications = target
                                    wantExactAlarms = target
                                    wantFullScreen = target
                                    wantVoice = target
                                    if (!target) onVoiceConsent(false)
                                },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                color = colors.primaryContainer.copy(alpha = 0.7f),
                            ) {
                                Row(
                                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            "Select all access options",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.onSurface,
                                        )
                                        Text(
                                            "This prepares requests only.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.onSurfaceVariant,
                                        )
                                    }
                                    Surface(
                                        Modifier.size(26.dp),
                                        shape = CircleShape,
                                        color = if (anySelected) colors.primary else colors.surface,
                                        border = if (anySelected) null else BorderStroke(1.5.dp, colors.outline),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                when {
                                                    allSelected -> "✓"
                                                    anySelected -> "−"
                                                    else -> ""
                                                },
                                                color = colors.onPrimary,
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                    }
                                }
                            }
                            PermissionToggleRow(
                                iconName = "Bell",
                                title = stringResource(R.string.tour_notifications),
                                subtitle = "See reminders when they're due.",
                                checked = wantNotifications,
                                onCheckedChange = { wantNotifications = it },
                            )
                            PermissionToggleRow(
                                iconName = "Clock",
                                title = "On-time alarms",
                                subtitle = "Set alarms for the time you pick.",
                                checked = wantExactAlarms,
                                onCheckedChange = { wantExactAlarms = it },
                            )
                            PermissionToggleRow(
                                iconName = "Important",
                                title = stringResource(R.string.tour_fullscreen),
                                subtitle = "Show alarm mode when locked.",
                                checked = wantFullScreen,
                                onCheckedChange = { wantFullScreen = it },
                            )
                            Surface(
                                Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                color = if (wantVoice) colors.primaryContainer.copy(alpha = 0.55f) else colors.surface,
                                border = BorderStroke(1.dp, if (wantVoice) colors.primary.copy(alpha = 0.25f) else colors.outlineVariant),
                            ) {
                                Column(
                                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        Surface(
                                            Modifier.size(40.dp),
                                            shape = RoundedCornerShape(12.dp),
                                            color = colors.primaryContainer,
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Glyph("Microphone", modifier = Modifier.size(20.dp), color = colors.primary)
                                            }
                                        }
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                "Create reminders by voice",
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = colors.onSurface,
                                            )
                                            if (!wantVoice) {
                                                Text(
                                                    "Optional. You can type instead.",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = colors.onSurfaceVariant,
                                                )
                                            }
                                        }
                                        Switch(
                                            checked = wantVoice,
                                            onCheckedChange = { enabled ->
                                                wantVoice = enabled
                                                if (!enabled) onVoiceConsent(false)
                                            },
                                        )
                                    }
                                    if (wantVoice) {
                                        Text(
                                            "When you use Speak online, we send your voice to an external service to create your reminder.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = colors.onSurfaceVariant,
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            Button(
                                                onClick = {
                                                    onVoiceConsent(true)
                                                    if (micAccess != SetupAccess.AVAILABLE) onRequestMic()
                                                },
                                                shape = RoundedCornerShape(999.dp),
                                            ) {
                                                Text(
                                                    if (micAccess == SetupAccess.AVAILABLE) "Speak enabled"
                                                    else "Enable Speak",
                                                )
                                            }
                                            TextButton(
                                                onClick = {
                                                    wantVoice = false
                                                    onVoiceConsent(false)
                                                },
                                            ) {
                                                Text("Type instead")
                                            }
                                        }
                                        Text(
                                            "Mic access is only needed for Speak.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .toggleable(
                                        value = age18Confirmed,
                                        role = Role.Checkbox,
                                        onValueChange = {
                                            age18Confirmed = it
                                            onAgeConfirmed(it)
                                        },
                                    )
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Checkbox(checked = age18Confirmed, onCheckedChange = null, modifier = Modifier.size(20.dp))
                                Text(
                                    "I confirm I am 18+ and accept the Privacy Policy",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = colors.onSurface,
                                )
                            }
                            Text(
                                "Android asks for access after Continue.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                            Text(
                                "Privacy Policy",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.primary,
                                modifier = Modifier.clickable {
                                    uriHandler.openUri("https://www.pingmeeapp.in/privacy/")
                                },
                            )
                        }
                        SetupStep.NOTIFICATIONS -> {
                            Text(
                                "See it when it's due",
                                Modifier.semantics { heading() },
                                style = MaterialTheme.typography.headlineLarge,
                                fontWeight = FontWeight.Bold,
                                color = colors.onSurface,
                            )
                            Text(
                                "Show a reminder on this phone, even when PingMee isn't open.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.onSurfaceVariant,
                            )
                            Surface(
                                Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(20.dp),
                                color = colors.primaryContainer.copy(alpha = 0.55f),
                            ) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text(
                                        "WHAT A REMINDER LOOKS LIKE",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 0.7.sp,
                                        color = colors.primary,
                                    )
                                    Surface(
                                        Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(16.dp),
                                        color = colors.surface,
                                    ) {
                                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Row(
                                                Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                ) {
                                                    Image(
                                                        painterResource(R.drawable.pingmee_auth_mark),
                                                        contentDescription = null,
                                                        modifier = Modifier.size(24.dp).clip(RoundedCornerShape(4.dp)),
                                                    )
                                                    Text(
                                                        stringResource(R.string.app_name),
                                                        style = MaterialTheme.typography.labelLarge,
                                                        color = colors.primary,
                                                        fontWeight = FontWeight.SemiBold,
                                                    )
                                                }
                                                Text(
                                                    "now",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = colors.onSurfaceVariant,
                                                )
                                            }
                                            Text("Call the dentist", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                            Text("Today at 9:00 AM", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Surface(
                                                    shape = RoundedCornerShape(999.dp),
                                                    color = colors.primaryContainer,
                                                ) {
                                                    Text(
                                                        "Done",
                                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                                        style = MaterialTheme.typography.labelMedium,
                                                        fontWeight = FontWeight.Bold,
                                                        color = colors.onPrimaryContainer,
                                                    )
                                                }
                                                Surface(
                                                    shape = RoundedCornerShape(999.dp),
                                                    color = colors.surfaceContainer,
                                                ) {
                                                    Text(
                                                        "Snooze",
                                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                                        style = MaterialTheme.typography.labelMedium,
                                                        fontWeight = FontWeight.Bold,
                                                        color = colors.onSurfaceVariant,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            IfYouSkipCallout(
                                text = "We'll save your tasks, but reminder notifications won't appear.",
                            )
                        }
                        SetupStep.EXACT_ALARMS -> {
                            Text(
                                "Set the exact time",
                                Modifier.semantics { heading() },
                                style = MaterialTheme.typography.headlineLarge,
                                fontWeight = FontWeight.Bold,
                                color = colors.onSurface,
                            )
                            Text(
                                "Give PingMee access to schedule alarms for the exact time you choose.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.onSurfaceVariant,
                            )
                            Surface(
                                Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(20.dp),
                                color = colors.primaryContainer.copy(alpha = 0.55f),
                            ) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text(
                                        "EXAMPLE REMINDER",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 0.7.sp,
                                        color = colors.primary,
                                    )
                                    Surface(
                                        Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(16.dp),
                                        color = colors.surface,
                                    ) {
                                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                            ) {
                                                Surface(
                                                    Modifier.size(48.dp),
                                                    shape = RoundedCornerShape(14.dp),
                                                    color = colors.primaryContainer,
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Glyph("Clock", modifier = Modifier.size(22.dp), color = colors.primary)
                                                    }
                                                }
                                                Column {
                                                    Text("9:00 AM", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                                                    Text("Leave for the airport", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                                                }
                                            }
                                            HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                Icon(
                                                    Icons.Filled.Settings,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp),
                                                    tint = colors.primary,
                                                )
                                                Text(
                                                    if (health.exact) "Exact alarm access is enabled." else "Access is enabled in Android Settings.",
                                                    style = MaterialTheme.typography.labelLarge,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = colors.primary,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            IfYouSkipCallout(
                                text = "The task stays saved. No on-time alarm or late fallback is set.",
                            )
                        }
                        SetupStep.FULL_SCREEN -> {
                            Text(
                                "See an alarm at a glance",
                                Modifier.semantics { heading() },
                                style = MaterialTheme.typography.headlineLarge,
                                fontWeight = FontWeight.Bold,
                                color = colors.onSurface,
                            )
                            Text(
                                "Optional: show an alarm screen when your phone is locked.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.onSurfaceVariant,
                            )
                            Surface(
                                Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(24.dp),
                                color = colors.primary,
                                contentColor = colors.onPrimary,
                            ) {
                                Column(
                                    Modifier.padding(20.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            "LOCK-SCREEN EXAMPLE",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 0.7.sp,
                                            color = colors.onPrimary.copy(alpha = 0.85f),
                                        )
                                        Icon(
                                            Icons.Filled.Notifications,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                            tint = colors.onPrimary.copy(alpha = 0.85f),
                                        )
                                    }
                                    Text("7:30", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
                                    Text("Pick up the keys", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Surface(
                                            Modifier.weight(1f),
                                            shape = RoundedCornerShape(999.dp),
                                            color = colors.secondaryContainer,
                                            contentColor = colors.onSecondaryContainer,
                                        ) {
                                            Box(Modifier.padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                                                Text("Snooze", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                        Surface(
                                            Modifier.weight(1f),
                                            shape = RoundedCornerShape(999.dp),
                                            color = colors.surface,
                                            contentColor = colors.primary,
                                        ) {
                                            Box(Modifier.padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                                                Text("Done", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                }
                            }
                            IfYouSkipCallout(
                                text = "No full-screen alarm. Standard notifications can still appear if enabled.",
                            )
                        }
                        SetupStep.TOUR -> Unit
                    }
                }
            }

            Surface(color = colors.background) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (currentStep == SetupStep.TOUR) {
                        val activePage = pagerState.currentPage.coerceIn(0, 2)
                        val stepDesc = stringResource(R.string.tour_step, activePage + 1)
                        Row(
                            Modifier.fillMaxWidth().padding(bottom = 6.dp).semantics(mergeDescendants = true) { contentDescription = stepDesc },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            repeat(3) { dotIndex ->
                                Box(
                                    Modifier
                                        .padding(horizontal = 5.dp)
                                        .size(9.dp)
                                        .background(
                                            if (dotIndex == activePage) colors.primary
                                            else colors.primary.copy(alpha = 0.25f),
                                            CircleShape,
                                        ),
                                )
                            }
                        }
                    }

                    val isLastTourSlide = currentStep == SetupStep.TOUR && pagerState.currentPage >= 2
                    val primaryText = when (currentStep) {
                        SetupStep.COMMON_SETUP -> stringResource(R.string.tour_continue)
                        SetupStep.NOTIFICATIONS -> if (notificationAccess == SetupAccess.AVAILABLE) {
                            stringResource(R.string.tour_continue)
                        } else {
                            stringResource(R.string.setup_notifications_cta)
                        }
                        SetupStep.EXACT_ALARMS -> if (health.exact) {
                            stringResource(R.string.tour_continue)
                        } else {
                            stringResource(R.string.setup_open_android_settings)
                        }
                        SetupStep.FULL_SCREEN -> if (health.fullScreen) {
                            stringResource(R.string.tour_continue)
                        } else {
                            stringResource(R.string.setup_open_android_settings)
                        }
                        SetupStep.TOUR -> if (isLastTourSlide) stringResource(R.string.tour_start) else stringResource(R.string.tour_continue)
                    }

                    if (currentStep == SetupStep.TOUR && !isLastTourSlide) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            PingMeeSoftPillButton(
                                text = stringResource(R.string.tour_skip),
                                onClick = ::finishOnboarding,
                                enabled = !completed,
                                modifier = Modifier.weight(1f),
                            )
                            PingMeeGradientPillButton(
                                text = primaryText,
                                onClick = {
                                    scope.launch {
                                        pagerState.animateScrollToPage((pagerState.currentPage + 1).coerceAtMost(2))
                                    }
                                },
                                enabled = !completed,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    } else {
                        PingMeeGradientPillButton(
                            text = primaryText,
                            onClick = {
                                when (currentStep) {
                                    SetupStep.COMMON_SETUP -> {
                                        onVoiceConsent(wantVoice)
                                        if (wantVoice && micAccess != SetupAccess.AVAILABLE) {
                                            onRequestMic()
                                        }
                                        goTo(nextStepAfter(SetupStep.COMMON_SETUP))
                                    }
                                    SetupStep.NOTIFICATIONS -> {
                                        onNotificationsReviewed()
                                        if (notificationAccess == SetupAccess.AVAILABLE) {
                                            goTo(nextStepAfter(SetupStep.NOTIFICATIONS))
                                        } else {
                                            onEnableNotifications()
                                        }
                                    }
                                    SetupStep.EXACT_ALARMS -> {
                                        onExactAlarmsReviewed()
                                        if (health.exact) {
                                            goTo(nextStepAfter(SetupStep.EXACT_ALARMS))
                                        } else {
                                            onExactAlarms()
                                        }
                                    }
                                    SetupStep.FULL_SCREEN -> {
                                        if (health.fullScreen) {
                                            goTo(SetupStep.TOUR)
                                        } else {
                                            onFullScreen()
                                        }
                                    }
                                    SetupStep.TOUR -> finishOnboarding()
                                }
                            },
                            enabled = !completed && (currentStep != SetupStep.COMMON_SETUP || age18Confirmed),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    when (currentStep) {
                        SetupStep.COMMON_SETUP -> TextButton(
                            onClick = {
                                if (notificationAccess != SetupAccess.AVAILABLE || !health.exact) {
                                    showSkipSheet = true
                                } else {
                                    goTo(SetupStep.TOUR)
                                }
                            },
                            enabled = !completed,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(stringResource(R.string.tour_later)) }
                        SetupStep.NOTIFICATIONS -> TextButton(
                            onClick = {
                                onNotificationsReviewed()
                                goTo(nextStepAfter(SetupStep.NOTIFICATIONS))
                            },
                            enabled = !completed,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(stringResource(R.string.setup_not_now)) }
                        SetupStep.EXACT_ALARMS -> TextButton(
                            onClick = {
                                onExactAlarmsReviewed()
                                goTo(nextStepAfter(SetupStep.EXACT_ALARMS))
                            },
                            enabled = !completed,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(stringResource(R.string.setup_not_now)) }
                        SetupStep.FULL_SCREEN -> TextButton(
                            onClick = { goTo(SetupStep.TOUR) },
                            enabled = !completed,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Keep standard alerts") }
                        SetupStep.TOUR -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionToggleRow(
    iconName: String,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = { onCheckedChange(!checked) },
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                Modifier.size(40.dp),
                shape = RoundedCornerShape(12.dp),
                color = colors.primaryContainer,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Glyph(iconName, modifier = Modifier.size(20.dp), color = colors.primary)
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = colors.onSurface)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}

@Composable
private fun IfYouSkipCallout(text: String) {
    val colors = MaterialTheme.colorScheme
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.5f)),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                Icons.Outlined.Info,
                contentDescription = null,
                modifier = Modifier.size(20.dp).padding(top = 2.dp),
                tint = colors.secondary,
            )
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("If you skip", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = colors.onSurface)
                Text(text, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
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
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        TourSlideHeroIllustration(
            slideIndex = safeIndex,
            modifier = Modifier.fillMaxWidth().height(210.dp),
        )
        Spacer(Modifier.height(4.dp))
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
            Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            color = colors.onSurfaceVariant,
        )
    }
}

@Composable
private fun SetupHeroIllustration(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val isDark = colors.background == Color(0xFF16121F)
    val shadowColor = colors.primary.copy(alpha = if (isDark) 0.25f else 0.10f)
    val cardBg = if (isDark) colors.surfaceContainerHigh else Color.White
    val softTile = colors.primaryContainer
    val accentTop = if (isDark) colors.secondary else Color(0xFF9C66F5)
    val accentDeep = if (isDark) colors.primary else Color(0xFF6B2DC7)
    val bellBody = if (isDark) Color(0xFF8A5AE0) else Color(0xFFCBB1FA)
    val ringTint = if (isDark) colors.primaryContainer else Color(0xFFD6C2FC)

    Canvas(modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val unit = minOf(size.width * 0.42f, size.height * 0.85f)

        // Soft ground shadow
        drawOval(
            color = shadowColor,
            topLeft = Offset(cx - unit * 0.95f, cy + unit * 0.34f),
            size = Size(unit * 1.9f, unit * 0.26f),
        )

        // Calendar body
        val calLeft = cx - unit * 0.72f
        val calTop = cy - unit * 0.44f
        val calW = unit * 1.15f
        val calH = unit * 0.92f
        drawRoundRect(
            color = cardBg,
            topLeft = Offset(calLeft, calTop),
            size = Size(calW, calH),
            cornerRadius = CornerRadius(unit * 0.16f),
        )
        drawRoundRect(
            brush = Brush.verticalGradient(listOf(accentTop, accentDeep)),
            topLeft = Offset(calLeft, calTop),
            size = Size(calW, calH * 0.26f),
            cornerRadius = CornerRadius(unit * 0.16f),
        )
        // Ring binders
        listOf(0.28f, 0.72f).forEach { rx ->
            drawRoundRect(
                color = ringTint,
                topLeft = Offset(calLeft + calW * rx - unit * 0.05f, calTop - unit * 0.09f),
                size = Size(unit * 0.1f, unit * 0.2f),
                cornerRadius = CornerRadius(unit * 0.05f),
            )
        }
        // Day tiles (neutral, no text)
        for (row in 0..1) {
            for (col in 0..2) {
                drawRoundRect(
                    color = softTile,
                    topLeft = Offset(
                        calLeft + unit * 0.14f + col * unit * 0.30f,
                        calTop + calH * 0.38f + row * unit * 0.24f,
                    ),
                    size = Size(unit * 0.20f, unit * 0.16f),
                    cornerRadius = CornerRadius(unit * 0.05f),
                )
            }
        }

        // Overlapping 3D-feel Bell on right
        val bellCx = cx + unit * 0.38f
        val bellCy = cy + unit * 0.14f
        val bellR = unit * 0.30f
        drawCircle(
            color = accentDeep,
            radius = bellR * 0.22f,
            center = Offset(bellCx, bellCy + bellR * 0.92f),
        )
        val bellPath = Path().apply {
            moveTo(bellCx - bellR * 0.76f, bellCy + bellR * 0.62f)
            cubicTo(
                bellCx - bellR * 0.72f, bellCy - bellR * 0.72f,
                bellCx + bellR * 0.72f, bellCy - bellR * 0.72f,
                bellCx + bellR * 0.76f, bellCy + bellR * 0.62f,
            )
            close()
        }
        drawPath(
            path = bellPath,
            brush = Brush.verticalGradient(listOf(ringTint, bellBody)),
        )
        drawRoundRect(
            color = bellBody,
            topLeft = Offset(bellCx - bellR * 0.92f, bellCy + bellR * 0.48f),
            size = Size(bellR * 1.84f, bellR * 0.26f),
            cornerRadius = CornerRadius(bellR * 0.13f),
        )
        // Checkmark on bell
        val checkPath = Path().apply {
            moveTo(bellCx - bellR * 0.24f, bellCy + bellR * 0.02f)
            lineTo(bellCx - bellR * 0.04f, bellCy + bellR * 0.22f)
            lineTo(bellCx + bellR * 0.30f, bellCy - bellR * 0.16f)
        }
        drawPath(
            path = checkPath,
            color = accentDeep,
            style = Stroke(width = unit * 0.055f, cap = StrokeCap.Round),
        )
        // Ringing dashes
        listOf(-0.4f to -0.95f, -0.05f to -0.65f, 0.25f to -0.35f).forEach { (dy, dx) ->
            drawLine(
                color = accentTop,
                start = Offset(bellCx + bellR * (0.95f - dx * 0.1f), bellCy + bellR * dy),
                end = Offset(bellCx + bellR * (1.28f - dx * 0.1f), bellCy + bellR * (dy - 0.18f)),
                strokeWidth = unit * 0.05f,
                cap = StrokeCap.Round,
            )
        }
    }
}

@Composable
private fun TourSlideHeroIllustration(slideIndex: Int, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val isDark = colors.background == Color(0xFF16121F)
    val shadowColor = colors.primary.copy(alpha = if (isDark) 0.28f else 0.11f)
    val cardBg = if (isDark) colors.surfaceContainerHigh else Color.White
    val softLav = colors.primaryContainer
    val accentTop = if (isDark) colors.secondary else Color(0xFFA06AF7)
    val accentDeep = if (isDark) colors.primary else Color(0xFF6828C4)
    val skinTone = if (isDark) Color(0xFFE6BFA5) else Color(0xFFF3CBB0)

    Canvas(modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val unit = minOf(size.width * 0.42f, size.height * 0.85f)

        when (slideIndex) {
            0 -> {
                // Onboarding-01-Speak: Mic + soundwaves + Calendar card
                drawOval(
                    color = shadowColor,
                    topLeft = Offset(cx - unit * 1.15f, cy + unit * 0.46f),
                    size = Size(unit * 2.3f, unit * 0.28f),
                )
                // Calendar card on right
                val calLeft = cx - unit * 0.06f
                val calTop = cy - unit * 0.34f
                val calW = unit * 1.06f
                val calH = unit * 0.88f
                drawRoundRect(
                    color = cardBg,
                    topLeft = Offset(calLeft, calTop),
                    size = Size(calW, calH),
                    cornerRadius = CornerRadius(unit * 0.15f),
                )
                drawRoundRect(
                    brush = Brush.verticalGradient(listOf(accentTop, accentDeep)),
                    topLeft = Offset(calLeft, calTop),
                    size = Size(calW, calH * 0.25f),
                    cornerRadius = CornerRadius(unit * 0.15f),
                )
                listOf(0.28f, 0.72f).forEach { rx ->
                    drawRoundRect(
                        color = softLav,
                        topLeft = Offset(calLeft + calW * rx - unit * 0.045f, calTop - unit * 0.08f),
                        size = Size(unit * 0.09f, unit * 0.18f),
                        cornerRadius = CornerRadius(unit * 0.045f),
                    )
                }
                // Check tile + lines
                drawRoundRect(
                    color = accentTop,
                    topLeft = Offset(calLeft + unit * 0.14f, calTop + calH * 0.42f),
                    size = Size(unit * 0.24f, unit * 0.24f),
                    cornerRadius = CornerRadius(unit * 0.06f),
                )
                drawPath(
                    path = Path().apply {
                        moveTo(calLeft + unit * 0.20f, calTop + calH * 0.54f)
                        lineTo(calLeft + unit * 0.25f, calTop + calH * 0.60f)
                        lineTo(calLeft + unit * 0.33f, calTop + calH * 0.49f)
                    },
                    color = Color.White,
                    style = Stroke(width = unit * 0.04f, cap = StrokeCap.Round),
                )
                drawLine(
                    color = softLav,
                    start = Offset(calLeft + unit * 0.46f, calTop + calH * 0.48f),
                    end = Offset(calLeft + calW - unit * 0.14f, calTop + calH * 0.48f),
                    strokeWidth = unit * 0.06f,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = softLav,
                    start = Offset(calLeft + unit * 0.46f, calTop + calH * 0.62f),
                    end = Offset(calLeft + calW - unit * 0.22f, calTop + calH * 0.62f),
                    strokeWidth = unit * 0.06f,
                    cap = StrokeCap.Round,
                )

                // Microphone on left
                val micCx = cx - unit * 0.44f
                val micTop = cy - unit * 0.48f
                val micW = unit * 0.50f
                val micH = unit * 0.72f
                // Base & stem
                drawOval(
                    brush = Brush.verticalGradient(listOf(accentTop, accentDeep)),
                    topLeft = Offset(micCx - unit * 0.30f, cy + unit * 0.40f),
                    size = Size(unit * 0.60f, unit * 0.16f),
                )
                drawLine(
                    color = accentDeep,
                    start = Offset(micCx, cy + unit * 0.32f),
                    end = Offset(micCx, cy + unit * 0.46f),
                    strokeWidth = unit * 0.11f,
                    cap = StrokeCap.Round,
                )
                // U-cradle
                drawArc(
                    color = accentTop,
                    startAngle = 0f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(micCx - unit * 0.36f, cy - unit * 0.18f),
                    size = Size(unit * 0.72f, unit * 0.50f),
                    style = Stroke(width = unit * 0.09f, cap = StrokeCap.Round),
                )
                // Mic capsule
                drawRoundRect(
                    brush = Brush.verticalGradient(listOf(cardBg, softLav)),
                    topLeft = Offset(micCx - micW / 2f, micTop),
                    size = Size(micW, micH),
                    cornerRadius = CornerRadius(micW / 2f),
                )
                // Grille slots
                listOf(0.32f, 0.48f, 0.64f).forEach { ry ->
                    drawLine(
                        color = accentDeep.copy(alpha = 0.65f),
                        start = Offset(micCx - micW * 0.24f, micTop + micH * ry),
                        end = Offset(micCx + micW * 0.24f, micTop + micH * ry),
                        strokeWidth = unit * 0.045f,
                        cap = StrokeCap.Round,
                    )
                }
                // Soundwave dashes
                listOf(-0.58f to -0.10f, -0.44f to 0.04f, -0.28f to 0.14f).forEach { (dy, dx) ->
                    drawLine(
                        color = accentTop,
                        start = Offset(micCx + unit * (0.34f + dx), cy + unit * dy),
                        end = Offset(micCx + unit * (0.48f + dx), cy + unit * (dy - 0.12f)),
                        strokeWidth = unit * 0.055f,
                        cap = StrokeCap.Round,
                    )
                }
            }
            1 -> {
                // Onboarding-02-Planner: Calendar grid (no English weekday text) + overlapping Clock
                drawOval(
                    color = shadowColor,
                    topLeft = Offset(cx - unit * 1.10f, cy + unit * 0.46f),
                    size = Size(unit * 2.2f, unit * 0.26f),
                )
                val calLeft = cx - unit * 0.92f
                val calTop = cy - unit * 0.48f
                val calW = unit * 1.56f
                val calH = unit * 1.04f
                drawRoundRect(
                    color = cardBg,
                    topLeft = Offset(calLeft, calTop),
                    size = Size(calW, calH),
                    cornerRadius = CornerRadius(unit * 0.18f),
                )
                drawRoundRect(
                    brush = Brush.verticalGradient(listOf(accentTop, accentDeep)),
                    topLeft = Offset(calLeft, calTop),
                    size = Size(calW, calH * 0.22f),
                    cornerRadius = CornerRadius(unit * 0.18f),
                )
                listOf(0.22f, 0.50f, 0.78f).forEach { rx ->
                    drawRoundRect(
                        color = softLav,
                        topLeft = Offset(calLeft + calW * rx - unit * 0.05f, calTop - unit * 0.10f),
                        size = Size(unit * 0.10f, unit * 0.22f),
                        cornerRadius = CornerRadius(unit * 0.05f),
                    )
                }
                // 5x3 neutral day grid with 2 checked purple tiles
                val checkedCells = setOf(0 to 1, 0 to 3, 1 to 4)
                for (r in 0..2) {
                    for (c in 0..4) {
                        val isChecked = (r to c) in checkedCells
                        val tx = calLeft + unit * 0.14f + c * unit * 0.265f
                        val ty = calTop + calH * 0.30f + r * unit * 0.22f
                        drawRoundRect(
                            color = if (isChecked) accentTop else softLav,
                            topLeft = Offset(tx, ty),
                            size = Size(unit * 0.20f, unit * 0.17f),
                            cornerRadius = CornerRadius(unit * 0.05f),
                        )
                        if (isChecked) {
                            drawPath(
                                path = Path().apply {
                                    moveTo(tx + unit * 0.05f, ty + unit * 0.09f)
                                    lineTo(tx + unit * 0.09f, ty + unit * 0.13f)
                                    lineTo(tx + unit * 0.15f, ty + unit * 0.05f)
                                },
                                color = Color.White,
                                style = Stroke(width = unit * 0.03f, cap = StrokeCap.Round),
                            )
                        }
                    }
                }
                // Overlapping Clock bottom-right
                val clkCx = cx + unit * 0.56f
                val clkCy = cy + unit * 0.24f
                val clkR = unit * 0.36f
                drawCircle(
                    brush = Brush.verticalGradient(listOf(accentTop, accentDeep)),
                    radius = clkR,
                    center = Offset(clkCx, clkCy),
                )
                drawCircle(
                    color = cardBg,
                    radius = clkR * 0.76f,
                    center = Offset(clkCx, clkCy),
                )
                drawLine(
                    color = accentDeep,
                    start = Offset(clkCx, clkCy),
                    end = Offset(clkCx - clkR * 0.26f, clkCy - clkR * 0.28f),
                    strokeWidth = unit * 0.05f,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = accentTop,
                    start = Offset(clkCx, clkCy),
                    end = Offset(clkCx + clkR * 0.34f, clkCy - clkR * 0.26f),
                    strokeWidth = unit * 0.045f,
                    cap = StrokeCap.Round,
                )
                drawCircle(color = accentDeep, radius = unit * 0.05f, center = Offset(clkCx, clkCy))
            }
            else -> {
                // Onboarding-03-Family: Soft lavender aura + two people + shared reminder card + arrow
                drawCircle(
                    color = softLav.copy(alpha = if (isDark) 0.35f else 0.75f),
                    radius = unit * 0.88f,
                    center = Offset(cx, cy),
                )
                // Left person (lavender)
                val p1x = cx - unit * 0.54f
                drawRoundRect(
                    color = accentTop.copy(alpha = 0.75f),
                    topLeft = Offset(p1x - unit * 0.36f, cy + unit * 0.04f),
                    size = Size(unit * 0.72f, unit * 0.52f),
                    cornerRadius = CornerRadius(unit * 0.28f),
                )
                drawCircle(color = skinTone, radius = unit * 0.20f, center = Offset(p1x, cy - unit * 0.18f))
                drawArc(
                    color = accentDeep,
                    startAngle = 160f,
                    sweepAngle = 220f,
                    useCenter = true,
                    topLeft = Offset(p1x - unit * 0.22f, cy - unit * 0.42f),
                    size = Size(unit * 0.44f, unit * 0.32f),
                )
                // Right person (deeper purple)
                val p2x = cx + unit * 0.56f
                drawRoundRect(
                    brush = Brush.verticalGradient(listOf(accentTop, accentDeep)),
                    topLeft = Offset(p2x - unit * 0.32f, cy + unit * 0.10f),
                    size = Size(unit * 0.64f, unit * 0.46f),
                    cornerRadius = CornerRadius(unit * 0.26f),
                )
                drawCircle(color = skinTone, radius = unit * 0.18f, center = Offset(p2x, cy - unit * 0.12f))
                drawCircle(color = accentDeep, radius = unit * 0.10f, center = Offset(p2x + unit * 0.06f, cy - unit * 0.34f))

                // Shared reminder card in center
                val cardW = unit * 0.62f
                val cardH = unit * 0.74f
                val cardLeft = cx - cardW * 0.52f
                val cardTop = cy - unit * 0.22f
                drawRoundRect(
                    color = cardBg,
                    topLeft = Offset(cardLeft, cardTop),
                    size = Size(cardW, cardH),
                    cornerRadius = CornerRadius(unit * 0.12f),
                )
                drawRoundRect(
                    color = softLav,
                    topLeft = Offset(cardLeft + cardW * 0.25f, cardTop + unit * 0.12f),
                    size = Size(cardW * 0.50f, unit * 0.24f),
                    cornerRadius = CornerRadius(unit * 0.06f),
                )
                drawPath(
                    path = Path().apply {
                        moveTo(cardLeft + cardW * 0.38f, cardTop + unit * 0.24f)
                        lineTo(cardLeft + cardW * 0.47f, cardTop + unit * 0.30f)
                        lineTo(cardLeft + cardW * 0.63f, cardTop + unit * 0.18f)
                    },
                    color = accentDeep,
                    style = Stroke(width = unit * 0.04f, cap = StrokeCap.Round),
                )
                drawLine(
                    color = softLav,
                    start = Offset(cardLeft + cardW * 0.22f, cardTop + unit * 0.48f),
                    end = Offset(cardLeft + cardW * 0.78f, cardTop + unit * 0.48f),
                    strokeWidth = unit * 0.055f,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = softLav,
                    start = Offset(cardLeft + cardW * 0.28f, cardTop + unit * 0.60f),
                    end = Offset(cardLeft + cardW * 0.72f, cardTop + unit * 0.60f),
                    strokeWidth = unit * 0.055f,
                    cap = StrokeCap.Round,
                )
                // Curved handoff arrow above card
                drawArc(
                    color = accentTop,
                    startAngle = 210f,
                    sweepAngle = 120f,
                    useCenter = false,
                    topLeft = Offset(cx - unit * 0.26f, cy - unit * 0.54f),
                    size = Size(unit * 0.52f, unit * 0.34f),
                    style = Stroke(width = unit * 0.055f, cap = StrokeCap.Round),
                )
            }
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
