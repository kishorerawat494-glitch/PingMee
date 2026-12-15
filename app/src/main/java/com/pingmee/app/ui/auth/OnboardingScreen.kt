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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import com.pingmee.app.ui.theme.Glyph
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
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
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
                    TextButton(onClick = ::finishOnboarding, enabled = !completed) {
                        Text(stringResource(R.string.tour_skip))
                    }
                }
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
                            Text(
                                "Make reminders work",
                                Modifier.semantics { heading() },
                                style = MaterialTheme.typography.headlineLarge,
                                fontWeight = FontWeight.Bold,
                                color = colors.onSurface,
                            )
                            Text(
                                "Choose what you'd like PingMee to set up on this phone.",
                                style = MaterialTheme.typography.bodyLarge,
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
                            Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = stepDesc },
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
                                            else colors.outlineVariant,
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

                    Button(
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
                                SetupStep.TOUR -> {
                                    if (isLastTourSlide) finishOnboarding()
                                    else scope.launch {
                                        pagerState.animateScrollToPage((pagerState.currentPage + 1).coerceAtMost(2))
                                    }
                                }
                            }
                        },
                        enabled = !completed && (currentStep != SetupStep.COMMON_SETUP || age18Confirmed),
                        shape = RoundedCornerShape(if (currentStep == SetupStep.TOUR) 999.dp else 12.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    ) {
                        Text(primaryText)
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
        when (safeIndex) {
            0 -> {
                Surface(
                    Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    color = colors.primary,
                    contentColor = colors.onPrimary,
                ) {
                    Column(
                        Modifier.padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                listOf(10.dp, 20.dp, 28.dp, 16.dp).forEach { h ->
                                    Box(
                                        Modifier.width(4.dp).height(h)
                                            .background(colors.onPrimary.copy(alpha = 0.55f), CircleShape),
                                    )
                                }
                            }
                            Glyph(
                                "Microphone",
                                modifier = Modifier.size(34.dp),
                                color = colors.onPrimary,
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                listOf(16.dp, 28.dp, 20.dp, 10.dp).forEach { h ->
                                    Box(
                                        Modifier.width(4.dp).height(h)
                                            .background(colors.onPrimary.copy(alpha = 0.55f), CircleShape),
                                    )
                                }
                            }
                        }
                        Column(
                            Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            val bubbleColor = colors.primaryContainer
                            Canvas(Modifier.size(width = 18.dp, height = 9.dp)) {
                                drawPath(
                                    path = Path().apply {
                                        moveTo(size.width / 2f, 0f)
                                        lineTo(size.width, size.height)
                                        lineTo(0f, size.height)
                                        close()
                                    },
                                    color = bubbleColor,
                                )
                            }
                            Surface(
                                Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(18.dp),
                                color = bubbleColor,
                                contentColor = colors.onPrimaryContainer,
                            ) {
                                Text(
                                    example,
                                    Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                        HorizontalDivider(color = colors.onPrimary.copy(alpha = 0.22f))
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Glyph(
                                "Planner",
                                modifier = Modifier.size(20.dp),
                                color = colors.onPrimary.copy(alpha = 0.9f),
                            )
                            Text(
                                detail,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = colors.onPrimary.copy(alpha = 0.92f),
                            )
                        }
                    }
                }
            }
            1 -> {
                Surface(
                    Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    color = colors.primary,
                    contentColor = colors.onPrimary,
                ) {
                    Column(
                        Modifier.padding(22.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                example,
                                Modifier.weight(1f),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = colors.onPrimary,
                            )
                            Surface(
                                Modifier.size(44.dp),
                                shape = RoundedCornerShape(12.dp),
                                color = colors.primaryContainer,
                                contentColor = colors.primary,
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Glyph("Planner", modifier = Modifier.size(22.dp), color = colors.primary)
                                }
                            }
                        }
                        val agendaLines = remember(detail) {
                            detail.split("\n", " / ").map { it.trim() }.filter { it.isNotEmpty() }
                        }
                        Column(Modifier.fillMaxWidth()) {
                            agendaLines.forEachIndexed { lineIdx, line ->
                                Row(
                                    Modifier.height(IntrinsicSize.Min),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        Modifier.width(12.dp).fillMaxHeight(),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (agendaLines.size > 1) {
                                            Column(Modifier.fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                                                Box(
                                                    Modifier
                                                        .width(2.dp)
                                                        .weight(1f)
                                                        .background(
                                                            if (lineIdx == 0) colors.primary
                                                            else colors.primaryContainer.copy(alpha = 0.7f),
                                                        ),
                                                )
                                                Box(
                                                    Modifier
                                                        .width(2.dp)
                                                        .weight(1f)
                                                        .background(
                                                            if (lineIdx == agendaLines.lastIndex) colors.primary
                                                            else colors.primaryContainer.copy(alpha = 0.7f),
                                                        ),
                                                )
                                            }
                                        }
                                        Box(
                                            Modifier.size(9.dp)
                                                .background(colors.primaryContainer, CircleShape),
                                        )
                                    }
                                    Text(
                                        line,
                                        Modifier.padding(vertical = 6.dp),
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Medium,
                                        color = colors.onPrimary.copy(alpha = 0.94f),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            else -> {
                Glyph(
                    "Family",
                    modifier = Modifier.size(80.dp).padding(vertical = 4.dp),
                    color = colors.primary,
                )
                Surface(
                    Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    color = colors.primary,
                    contentColor = colors.onPrimary,
                ) {
                    Row(
                        Modifier.padding(20.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            Modifier.size(48.dp),
                            shape = RoundedCornerShape(14.dp),
                            color = colors.primaryContainer,
                            contentColor = colors.primary,
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Glyph("Health", modifier = Modifier.size(24.dp), color = colors.primary)
                            }
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                example,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = colors.onPrimary,
                            )
                            Text(
                                detail,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onPrimary.copy(alpha = 0.88f),
                            )
                        }
                    }
                }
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
