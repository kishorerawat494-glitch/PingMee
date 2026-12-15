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
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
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
    PRIVACY_TERMS,
    NOTIFICATIONS,
    EXACT_ALARMS,
    SPEAK_CONSENT,
    VERIFY_READY,
    TOUR,
}

@Composable
fun OnboardingScreen(
    languageTag: String,
    notificationAccess: SetupAccess,
    micAccess: SetupAccess = SetupAccess.REQUEST,
    initialTermsAccepted: Boolean = false,
    initialVoiceConsent: Boolean = false,
    onLanguageChange: (String) -> Unit,
    onTermsAccepted: () -> Unit = {},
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
    var stepOrdinal by rememberSaveable { mutableIntStateOf(SetupStep.PRIVACY_TERMS.ordinal) }
    var termsChecked by rememberSaveable { mutableStateOf(initialTermsAccepted) }
    var voiceConsentChecked by rememberSaveable { mutableStateOf(initialVoiceConsent) }
    var testScheduled by rememberSaveable { mutableStateOf(false) }
    var completed by remember { mutableStateOf(false) }
    val currentStep = SetupStep.entries[stepOrdinal.coerceIn(0, SetupStep.entries.lastIndex)]
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 3 })
    val scope = rememberCoroutineScope()
    val health = rememberAlarmHealth()
    val uriHandler = LocalUriHandler.current
    val colors = MaterialTheme.colorScheme
    val pendingColor = if (isSystemInDarkTheme()) Color(0xFFFBBF24) else Color(0xFFB45309)

    fun goTo(next: SetupStep) {
        stepOrdinal = next.ordinal
    }

    fun finishOnboarding() {
        if (completed) return
        completed = true
        onContinue()
    }

    BackHandler(enabled = currentStep != SetupStep.PRIVACY_TERMS && !completed) {
        if (currentStep == SetupStep.TOUR) {
            if (pagerState.currentPage > 0) {
                scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
            } else {
                goTo(SetupStep.VERIFY_READY)
            }
        } else {
            goTo(SetupStep.entries[(currentStep.ordinal - 1).coerceAtLeast(0)])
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
                Text(
                    stringResource(R.string.app_name),
                    Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 4.dp),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = colors.primary,
                )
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
                        SetupStep.PRIVACY_TERMS -> {
                            SetupStepHeader(
                                stepLabel = stringResource(R.string.setup_step_privacy_label),
                                title = stringResource(R.string.setup_privacy_title),
                                subtitle = stringResource(R.string.setup_privacy_subtitle),
                            )
                            SetupInfoCard(
                                title = stringResource(R.string.setup_terms_title),
                                description = stringResource(R.string.setup_terms_hint),
                            ) {
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .toggleable(
                                            value = termsChecked,
                                            role = Role.Checkbox,
                                            onValueChange = { termsChecked = it },
                                        )
                                        .padding(top = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Checkbox(
                                        checked = termsChecked,
                                        onCheckedChange = null,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Text(
                                        stringResource(R.string.setup_terms_accept),
                                        Modifier.weight(1f),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.primary,
                                    )
                                    Text(
                                        stringResource(R.string.setup_terms_open),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colors.primary,
                                        modifier = Modifier.clickable {
                                            uriHandler.openUri("https://www.pingmeeapp.in/terms/")
                                        },
                                    )
                                }
                            }
                            SetupInfoCard(
                                title = stringResource(R.string.setup_notice_title),
                                description = stringResource(R.string.setup_notice_hint),
                                statusText = stringResource(R.string.setup_notice_open),
                                statusColor = colors.primary,
                                onStatusClick = { uriHandler.openUri("https://www.pingmeeapp.in/privacy/") },
                            )
                            SetupInfoCard(
                                title = stringResource(R.string.setup_voice_ai_title),
                                description = stringResource(R.string.setup_voice_ai_hint),
                                statusText = if (voiceConsentChecked) {
                                    stringResource(R.string.setup_status_enabled)
                                } else {
                                    stringResource(R.string.setup_status_not_enabled)
                                },
                                statusColor = if (voiceConsentChecked) colors.primary else pendingColor,
                            )
                        }
                        SetupStep.NOTIFICATIONS -> {
                            SetupStepHeader(
                                stepLabel = stringResource(R.string.setup_step_notifications_label),
                                title = stringResource(R.string.setup_notifications_title),
                                subtitle = stringResource(R.string.setup_notifications_subtitle),
                            )
                            SetupInfoCard(
                                title = stringResource(R.string.setup_notifications_card_title),
                                description = stringResource(R.string.setup_notifications_card_hint),
                                statusText = when (notificationAccess) {
                                    SetupAccess.AVAILABLE -> stringResource(R.string.setup_status_enabled)
                                    SetupAccess.REQUEST -> stringResource(R.string.setup_status_pending)
                                    SetupAccess.SETTINGS -> stringResource(R.string.setup_status_denied)
                                },
                                statusColor = if (notificationAccess == SetupAccess.AVAILABLE) colors.primary else pendingColor,
                            )
                            SetupInfoCard(
                                title = stringResource(R.string.setup_notifications_decline_title),
                                description = stringResource(R.string.setup_notifications_decline_hint),
                            )
                        }
                        SetupStep.EXACT_ALARMS -> {
                            SetupStepHeader(
                                stepLabel = stringResource(R.string.setup_step_exact_label),
                                title = stringResource(R.string.setup_exact_title),
                                subtitle = stringResource(R.string.setup_exact_subtitle),
                            )
                            SetupInfoCard(
                                title = stringResource(R.string.tour_exact),
                                description = stringResource(R.string.setup_exact_card_hint),
                                statusText = if (health.exact) {
                                    stringResource(R.string.setup_status_enabled)
                                } else {
                                    stringResource(R.string.setup_status_not_enabled)
                                },
                                statusColor = if (health.exact) colors.primary else pendingColor,
                            )
                            SetupInfoCard(
                                title = stringResource(R.string.setup_approx_title),
                                description = stringResource(R.string.setup_approx_hint),
                                statusText = stringResource(R.string.setup_status_available),
                                statusColor = colors.primary,
                            )
                            SetupInfoCard(
                                title = stringResource(R.string.setup_lockscreen_title),
                                description = stringResource(R.string.setup_lockscreen_hint),
                                statusText = if (health.fullScreen) {
                                    stringResource(R.string.setup_status_enabled)
                                } else {
                                    stringResource(R.string.setup_configure_later)
                                },
                                statusColor = colors.primary,
                                onStatusClick = if (health.fullScreen) null else onFullScreen,
                            )
                        }
                        SetupStep.SPEAK_CONSENT -> {
                            SetupStepHeader(
                                stepLabel = stringResource(R.string.setup_step_speak_label),
                                title = stringResource(R.string.setup_speak_title),
                                subtitle = stringResource(R.string.setup_speak_subtitle),
                            )
                            SetupInfoCard(
                                title = stringResource(R.string.setup_cloud_ai_title),
                                description = stringResource(R.string.setup_cloud_ai_hint),
                            ) {
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .toggleable(
                                            value = voiceConsentChecked,
                                            role = Role.Checkbox,
                                            onValueChange = { voiceConsentChecked = it },
                                        )
                                        .padding(top = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Checkbox(
                                        checked = voiceConsentChecked,
                                        onCheckedChange = null,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Text(
                                        stringResource(R.string.setup_cloud_ai_agree),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.primary,
                                    )
                                }
                            }
                            SetupInfoCard(
                                title = stringResource(R.string.setup_mic_title),
                                description = stringResource(R.string.setup_mic_hint),
                                statusText = when (micAccess) {
                                    SetupAccess.AVAILABLE -> stringResource(R.string.setup_status_enabled)
                                    SetupAccess.REQUEST -> stringResource(R.string.setup_status_pending)
                                    SetupAccess.SETTINGS -> stringResource(R.string.setup_status_denied)
                                },
                                statusColor = if (micAccess == SetupAccess.AVAILABLE) colors.primary else pendingColor,
                            )
                            SetupInfoCard(
                                title = stringResource(R.string.setup_choice_title),
                                description = stringResource(R.string.setup_choice_hint),
                            )
                        }
                        SetupStep.VERIFY_READY -> {
                            SetupStepHeader(
                                stepLabel = stringResource(R.string.setup_step_check_label),
                                title = stringResource(R.string.setup_check_title),
                                subtitle = stringResource(R.string.setup_check_subtitle),
                            )
                            SetupInfoCard(
                                title = stringResource(R.string.tour_notifications),
                                description = if (notificationAccess == SetupAccess.AVAILABLE) {
                                    stringResource(R.string.setup_check_notif_ok)
                                } else {
                                    stringResource(R.string.setup_check_notif_off)
                                },
                                statusText = if (notificationAccess == SetupAccess.AVAILABLE) {
                                    stringResource(R.string.setup_status_enabled)
                                } else {
                                    stringResource(R.string.tour_settings)
                                },
                                statusColor = if (notificationAccess == SetupAccess.AVAILABLE) colors.primary else pendingColor,
                                onStatusClick = if (notificationAccess == SetupAccess.AVAILABLE) null else onEnableNotifications,
                            )
                            SetupInfoCard(
                                title = stringResource(R.string.tour_exact),
                                description = if (health.exact) {
                                    stringResource(R.string.tour_exact_on)
                                } else {
                                    stringResource(R.string.setup_check_exact_off)
                                },
                                statusText = if (health.exact) {
                                    stringResource(R.string.setup_status_enabled)
                                } else {
                                    stringResource(R.string.setup_status_approx)
                                },
                                statusColor = colors.primary,
                                onStatusClick = if (health.exact) null else onExactAlarms,
                            )
                            SetupInfoCard(
                                title = stringResource(R.string.setup_check_voice_alarm_title),
                                description = if (voiceConsentChecked) {
                                    stringResource(R.string.setup_check_voice_on)
                                } else {
                                    stringResource(R.string.setup_check_voice_off)
                                },
                                statusText = stringResource(R.string.setup_status_reviewed),
                                statusColor = colors.primary,
                            )
                            SetupInfoCard(
                                title = stringResource(R.string.setup_test_title),
                                description = stringResource(R.string.setup_test_hint),
                                statusText = if (testScheduled) {
                                    "${stringResource(R.string.setup_test_scheduled)} · ${stringResource(R.string.setup_test_cancel)}"
                                } else {
                                    stringResource(R.string.setup_test_not_tested)
                                },
                                statusColor = if (testScheduled) colors.primary else pendingColor,
                                onStatusClick = {
                                    if (testScheduled) {
                                        onCancelTestReminder()
                                        testScheduled = false
                                    } else {
                                        testScheduled = onTestReminder()
                                    }
                                },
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
                    verticalArrangement = Arrangement.spacedBy(12.dp),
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

                    val primaryEnabled = when (currentStep) {
                        SetupStep.PRIVACY_TERMS -> !completed && termsChecked
                        SetupStep.SPEAK_CONSENT -> !completed && voiceConsentChecked
                        else -> !completed
                    }
                    val isLastTourSlide = currentStep == SetupStep.TOUR && pagerState.currentPage >= 2
                    val primaryText = when (currentStep) {
                        SetupStep.PRIVACY_TERMS -> stringResource(R.string.tour_continue)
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
                        SetupStep.SPEAK_CONSENT -> stringResource(R.string.setup_speak_agree_cta)
                        SetupStep.VERIFY_READY -> stringResource(R.string.setup_start_using)
                        SetupStep.TOUR -> if (isLastTourSlide) stringResource(R.string.tour_start) else stringResource(R.string.tour_continue)
                    }

                    Button(
                        onClick = {
                            when (currentStep) {
                                SetupStep.PRIVACY_TERMS -> {
                                    onTermsAccepted()
                                    goTo(SetupStep.NOTIFICATIONS)
                                }
                                SetupStep.NOTIFICATIONS -> {
                                    onNotificationsReviewed()
                                    if (notificationAccess == SetupAccess.AVAILABLE) {
                                        goTo(SetupStep.EXACT_ALARMS)
                                    } else {
                                        onEnableNotifications()
                                    }
                                }
                                SetupStep.EXACT_ALARMS -> {
                                    onExactAlarmsReviewed()
                                    if (health.exact) {
                                        goTo(SetupStep.SPEAK_CONSENT)
                                    } else {
                                        onExactAlarms()
                                    }
                                }
                                SetupStep.SPEAK_CONSENT -> {
                                    onVoiceConsent(true)
                                    if (micAccess != SetupAccess.AVAILABLE) onRequestMic()
                                    goTo(SetupStep.VERIFY_READY)
                                }
                                SetupStep.VERIFY_READY -> {
                                    goTo(SetupStep.TOUR)
                                    scope.launch { pagerState.scrollToPage(0) }
                                }
                                SetupStep.TOUR -> {
                                    if (isLastTourSlide) finishOnboarding()
                                    else scope.launch {
                                        pagerState.animateScrollToPage((pagerState.currentPage + 1).coerceAtMost(2))
                                    }
                                }
                            }
                        },
                        enabled = primaryEnabled,
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    ) {
                        Text(primaryText)
                    }

                    when (currentStep) {
                        SetupStep.PRIVACY_TERMS -> Text(
                            stringResource(R.string.setup_terms_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                        SetupStep.NOTIFICATIONS -> TextButton(
                            onClick = {
                                onNotificationsReviewed()
                                goTo(SetupStep.EXACT_ALARMS)
                            },
                            enabled = !completed,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(stringResource(R.string.setup_not_now)) }
                        SetupStep.EXACT_ALARMS -> TextButton(
                            onClick = {
                                onExactAlarmsReviewed()
                                goTo(SetupStep.SPEAK_CONSENT)
                            },
                            enabled = !completed,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(stringResource(R.string.setup_use_approx)) }
                        SetupStep.SPEAK_CONSENT -> TextButton(
                            onClick = {
                                voiceConsentChecked = false
                                onVoiceConsent(false)
                                goTo(SetupStep.VERIFY_READY)
                            },
                            enabled = !completed,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(stringResource(R.string.setup_speak_skip)) }
                        SetupStep.VERIFY_READY -> Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextButton(
                                onClick = {
                                    if (testScheduled) {
                                        onCancelTestReminder()
                                        testScheduled = false
                                    } else {
                                        testScheduled = onTestReminder()
                                    }
                                },
                                enabled = !completed,
                            ) {
                                Text(
                                    if (testScheduled) stringResource(R.string.setup_test_cancel)
                                    else stringResource(R.string.setup_test_title),
                                )
                            }
                            Text(" / ", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                            TextButton(
                                onClick = { goTo(SetupStep.PRIVACY_TERMS) },
                                enabled = !completed,
                            ) { Text(stringResource(R.string.setup_review_again)) }
                        }
                        SetupStep.TOUR -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun SetupStepHeader(
    stepLabel: String,
    title: String,
    subtitle: String,
) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            stepLabel,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp,
            color = colors.primary,
        )
        Text(
            title,
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.headlineLarge,
            fontFamily = FontFamily.Serif,
            fontWeight = FontWeight.Bold,
            color = colors.onSurface,
        )
        Text(
            subtitle,
            style = MaterialTheme.typography.bodyLarge,
            color = colors.onSurfaceVariant,
        )
    }
}

@Composable
private fun SetupInfoCard(
    title: String,
    description: String,
    statusText: String? = null,
    statusColor: Color = MaterialTheme.colorScheme.primary,
    onStatusClick: (() -> Unit)? = null,
    extra: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
            )
            Text(
                description,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
            if (statusText != null) {
                Text(
                    statusText,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = statusColor,
                    modifier = if (onStatusClick != null) {
                        Modifier.clickable(onClick = onStatusClick).padding(top = 4.dp)
                    } else {
                        Modifier.padding(top = 2.dp)
                    },
                )
            }
            extra?.invoke()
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
