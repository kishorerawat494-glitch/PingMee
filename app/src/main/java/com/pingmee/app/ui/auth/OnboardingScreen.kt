package com.pingmee.app.ui.auth

import com.pingmee.app.ui.theme.PingMeeIcons
import com.pingmee.app.ui.theme.CatalogIcon

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.layout.ContentScale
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
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    stringResource(R.string.setup_notifications_decline_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface,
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
                                Surface(
                                    Modifier.size(44.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    color = colors.primaryContainer,
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Image(
                                            painter = painterResource(PingMeeIcons.onboarding_perm_notifications),
                                            contentDescription = null,
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier.size(32.dp),
                                        )
                                    }
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(stringResource(R.string.tour_notifications), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    Text(stringResource(R.string.setup_notifications_decline_hint), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                                }
                            }
                        }
                        if (missingNotifications && missingExact) {
                            HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))
                        }
                        if (missingExact) {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    Modifier.size(44.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    color = colors.primaryContainer,
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Image(
                                            painter = painterResource(PingMeeIcons.onboarding_perm_alarms),
                                            contentDescription = null,
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier.size(32.dp),
                                        )
                                    }
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(stringResource(R.string.tour_exact), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    Text(stringResource(R.string.ui_skip_alarm), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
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
                    Text(stringResource(R.string.ui_review))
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
                    Text(stringResource(R.string.ui_skip_alerts))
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
                            painterResource(PingMeeIcons.pingmee_auth_mark),
                            contentDescription = null,
                            modifier = Modifier.size(36.dp).clip(RoundedCornerShape(8.dp)),
                        )
                        Text(
                            stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface,
                        )
                    }
                    val stepBadge = when (currentStep) {
                        SetupStep.COMMON_SETUP -> stringResource(R.string.tour_configure)
                        SetupStep.NOTIFICATIONS -> "1 / 3"
                        SetupStep.EXACT_ALARMS -> "2 / 3"
                        SetupStep.FULL_SCREEN -> stringResource(R.string.tour_fullscreen)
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
                                modifier = Modifier.fillMaxWidth().height(160.dp),
                            )
                            Text(
                                stringResource(R.string.tour_setup),
                                Modifier.fillMaxWidth().semantics { heading() },
                                style = MaterialTheme.typography.headlineLarge,
                                                    fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                color = colors.onSurface,
                            )
                            Text(
                                stringResource(R.string.tour_setup_hint),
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
                                            stringResource(R.string.ui_select_access),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.onSurface,
                                        )
                                        Text(
                                            stringResource(R.string.settings_privacy_reminder_hint),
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
                                iconRes = PingMeeIcons.onboarding_perm_notifications,
                                title = stringResource(R.string.tour_notifications),
                                subtitle = stringResource(R.string.tour_notifications_hint),
                                checked = wantNotifications,
                                onCheckedChange = { wantNotifications = it },
                            )
                            PermissionToggleRow(
                                iconRes = PingMeeIcons.onboarding_perm_alarms,
                                title = stringResource(R.string.tour_exact),
                                subtitle = stringResource(R.string.tour_exact_hint),
                                checked = wantExactAlarms,
                                onCheckedChange = { wantExactAlarms = it },
                            )
                            PermissionToggleRow(
                                iconName = "Important",
                                title = stringResource(R.string.tour_fullscreen),
                                subtitle = stringResource(R.string.tour_fullscreen_hint),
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
                                            Modifier.size(48.dp),
                                            shape = RoundedCornerShape(14.dp),
                                            color = colors.primaryContainer,
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Image(
                                                    painter = painterResource(PingMeeIcons.onboarding_perm_microphone),
                                                    contentDescription = null,
                                                    contentScale = ContentScale.Fit,
                                                    modifier = Modifier.size(36.dp),
                                                )
                                            }
                                        }
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                stringResource(R.string.setup_speak_title),
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = colors.onSurface,
                                            )
                                            if (!wantVoice) {
                                                Text(
                                                    stringResource(R.string.setup_speak_subtitle),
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
                                            stringResource(R.string.setup_cloud_ai_hint),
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
                                                    if (micAccess == SetupAccess.AVAILABLE) stringResource(R.string.setup_status_enabled)
                                                    else stringResource(R.string.setup_speak_agree_cta),
                                                )
                                            }
                                            TextButton(
                                                onClick = {
                                                    wantVoice = false
                                                    onVoiceConsent(false)
                                                },
                                            ) {
                                                Text(stringResource(R.string.voice_type))
                                            }
                                        }
                                        Text(
                                            stringResource(R.string.setup_mic_hint),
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
                                    stringResource(R.string.ui_adult),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = colors.onSurface,
                                )
                            }
                            Text(
                                stringResource(R.string.ui_request_later),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                            Text(
                                stringResource(R.string.ui_privacy),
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
                                stringResource(R.string.setup_notifications_title),
                                Modifier.semantics { heading() },
                                style = MaterialTheme.typography.headlineLarge,
                                fontWeight = FontWeight.Bold,
                                color = colors.onSurface,
                            )
                            Text(
                                stringResource(R.string.setup_notifications_subtitle),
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
                                        stringResource(R.string.tour_example),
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
                                                        painterResource(PingMeeIcons.pingmee_auth_mark),
                                                        contentDescription = null,
                                                        modifier = Modifier.size(26.dp).clip(RoundedCornerShape(4.dp)),
                                                    )
                                                    Text(
                                                        stringResource(R.string.app_name),
                                                        style = MaterialTheme.typography.labelLarge,
                                                        color = colors.primary,
                                                        fontWeight = FontWeight.SemiBold,
                                                    )
                                                }
                                                Text(
                                                    stringResource(R.string.pm_today),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = colors.onSurfaceVariant,
                                                )
                                            }
                                            Text(stringResource(R.string.tour_vitamins), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                            Text("${stringResource(R.string.pm_today)} · 09:00", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Surface(
                                                    shape = RoundedCornerShape(999.dp),
                                                    color = colors.primaryContainer,
                                                ) {
                                                    Text(
                                                        stringResource(R.string.done),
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
                                                        stringResource(R.string.snooze),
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
                                text = stringResource(R.string.setup_notifications_decline_hint),
                            )
                        }
                        SetupStep.EXACT_ALARMS -> {
                            Text(
                                stringResource(R.string.setup_exact_title),
                                Modifier.semantics { heading() },
                                style = MaterialTheme.typography.headlineLarge,
                                fontWeight = FontWeight.Bold,
                                color = colors.onSurface,
                            )
                            Text(
                                stringResource(R.string.setup_exact_subtitle),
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
                                        stringResource(R.string.tour_example),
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
                                                    Modifier.size(52.dp),
                                                    shape = RoundedCornerShape(14.dp),
                                                    color = colors.primaryContainer,
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Image(
                                                            painter = painterResource(PingMeeIcons.onboarding_perm_alarms),
                                                            contentDescription = null,
                                                            contentScale = ContentScale.Fit,
                                                            modifier = Modifier.size(38.dp),
                                                        )
                                                    }
                                                }
                                                Column {
                                                    Text("9:00 AM", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                                                    Text(stringResource(R.string.tour_vitamins), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                                                }
                                            }
                                            HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                CatalogIcon(
                                                    PingMeeIcons.Settings,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp),
                                                    tint = colors.primary,
                                                )
                                                Text(
                                                    if (health.exact) stringResource(R.string.tour_exact_on) else stringResource(R.string.setup_exact_card_hint),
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
                                text = stringResource(R.string.ui_skip_alarm),
                            )
                        }
                        SetupStep.FULL_SCREEN -> {
                            Text(
                                stringResource(R.string.tour_fullscreen),
                                Modifier.semantics { heading() },
                                style = MaterialTheme.typography.headlineLarge,
                                fontWeight = FontWeight.Bold,
                                color = colors.onSurface,
                            )
                            Text(
                                stringResource(R.string.tour_fullscreen_hint),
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
                                            stringResource(R.string.tour_example),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 0.7.sp,
                                            color = colors.onPrimary.copy(alpha = 0.85f),
                                        )
                                        CatalogIcon(
                                            PingMeeIcons.Notifications,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                            tint = colors.onPrimary.copy(alpha = 0.85f),
                                        )
                                    }
                                    Text("7:30", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
                                    Text(stringResource(R.string.tour_vitamins), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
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
                                                Text(stringResource(R.string.snooze), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                        Surface(
                                            Modifier.weight(1f),
                                            shape = RoundedCornerShape(999.dp),
                                            color = colors.surface,
                                            contentColor = colors.primary,
                                        ) {
                                            Box(Modifier.padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                                                Text(stringResource(R.string.done), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                }
                            }
                            IfYouSkipCallout(
                                text = stringResource(R.string.tour_full_off),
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
                        ) { Text(stringResource(R.string.ui_standard)) }
                        SetupStep.TOUR -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionToggleRow(
    iconName: String = "",
    @DrawableRes iconRes: Int? = null,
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
                Modifier.size(48.dp),
                shape = RoundedCornerShape(14.dp),
                color = colors.primaryContainer,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (iconRes != null) {
                        Image(
                            painter = painterResource(iconRes),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.size(36.dp),
                        )
                    } else {
                        Glyph(iconName, modifier = Modifier.size(24.dp), color = colors.primary)
                    }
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
            CatalogIcon(
                PingMeeIcons.Info,
                contentDescription = null,
                modifier = Modifier.size(20.dp).padding(top = 2.dp),
                tint = colors.secondary,
            )
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(stringResource(R.string.setup_notifications_decline_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = colors.onSurface)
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
            modifier = Modifier.fillMaxWidth().height((androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.27f).dp.coerceIn(120.dp, 220.dp)),
        )
        Spacer(Modifier.height(4.dp))
        Text(
            title,
            Modifier.fillMaxWidth().semantics { heading() },
            style = MaterialTheme.typography.headlineLarge,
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
private fun TourSlideHeroIllustration(slideIndex: Int, modifier: Modifier = Modifier) {
    val drawableRes = when (slideIndex) {
        0 -> PingMeeIcons.onboarding_hero_speak
        1 -> PingMeeIcons.onboarding_hero_planner
        else -> PingMeeIcons.onboarding_hero_family
    }
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Image(
            painter = painterResource(drawableRes),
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
