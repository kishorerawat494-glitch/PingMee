package com.pingmee.app

import com.pingmee.app.util.AppLog

import android.Manifest
import android.app.AlarmManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import com.pingmee.app.ui.navigation.FloatingSpeakOverlay
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.pingmee.app.alarm.NotificationHelper
import com.pingmee.app.alarm.alarmLanguage
import com.pingmee.app.data.AuthManager
import com.pingmee.app.data.FamilyPush
import com.pingmee.app.data.FamilySyncWorker
import com.pingmee.app.data.GUEST_OWNER
import com.pingmee.app.data.GuestAccess
import com.pingmee.app.data.PersonalSyncWorker
import com.pingmee.app.data.ReminderRepository
import com.pingmee.app.data.UserPrefs
import com.pingmee.app.speak.LiveTokenClient
import com.pingmee.app.ui.auth.AuthScreen
import com.pingmee.app.ui.auth.GuestImportScreen
import com.pingmee.app.ui.auth.OnboardingLanguageTags
import com.pingmee.app.ui.auth.OnboardingScreen
import com.pingmee.app.ui.auth.ProfileScreen
import com.pingmee.app.ui.auth.SettingsScreen
import com.pingmee.app.ui.auth.SetupAccess
import com.pingmee.app.ui.family.FamilyScreen
import com.pingmee.app.ui.navigation.NavGraph
import com.pingmee.app.ui.speak.SpeakScreen
import com.pingmee.app.ui.utilities.ExpenseCloudGateway
import com.pingmee.app.ui.utilities.ExpenseRecord
import com.pingmee.app.ui.utilities.FocusTimerStore
import com.pingmee.app.ui.utilities.clearUtilitiesForOwner
import com.pingmee.app.ui.utilities.guestUtilityCounts
import com.pingmee.app.ui.utilities.importGuestUtilities
import com.pingmee.app.ui.utilities.UtilitiesIo
import com.pingmee.app.ui.utilities.runExpenseCloudCall
import com.pingmee.app.ui.utilities.runExpenseCloudCallValue
import com.pingmee.app.ui.utilities.toCloudItem
import com.pingmee.app.ui.theme.PageBackdrop
import com.pingmee.app.ui.theme.pingMeePageBackdrop
import com.pingmee.app.ui.theme.PingMeeTheme
import com.pingmee.app.ui.theme.PingMeeBackdrop
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private enum class Page { REMINDERS, SETTINGS, SPEAK, ACCOUNT, RECOVERY, IMPORT, PROFILE, FAMILY }
    private data class Account(val session: AuthManager.VerifiedSession, val profile: AuthManager.Profile)

    private val app get() = application as PingMeeApp
    private var speakTapOwner: String? = null
    private val notesTarget = MutableStateFlow<String?>(null)
    private val page = MutableStateFlow(Page.REMINDERS)
    private val requestedNavTab = MutableStateFlow<String?>(null)
    private val manualAdd = MutableStateFlow(false)
    private val busy = MutableStateFlow(false)
    private val status = MutableStateFlow<String?>(null)
    private val account = MutableStateFlow<Account?>(null)
    private val guestUtilities = MutableStateFlow<Map<String, Int>>(emptyMap())
    private val profile = MutableStateFlow<AuthManager.Profile?>(null)
    private val profileEmail = MutableStateFlow<String?>(null)
    private val deletionRefresh = MutableStateFlow(0)
    private val familySession = MutableStateFlow<AuthManager.VerifiedSession?>(null)
    private val pendingFamilyInvite = MutableStateFlow<String?>(null)
    private val permissionsChanged = MutableStateFlow(0)
    private var activeLanguageTag: String? = null
    private var alertsAvailable = false
    private var exactAvailable: Boolean? = null
    private var deletionCheck: Job? = null
    private var lastSyncedConsentSignature: String? = null
    private val pendingAuthCallback = MutableStateFlow<Uri?>(null)
    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        permissionsChanged.value++
        if (granted) lifecycleScope.launch { app.restoreAlarms() }
    }
    private val micPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { _ ->
        permissionsChanged.value++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                app.reminders.activeOwner.collectLatest { owner ->
                    if (owner != GUEST_OWNER) app.backend?.observeChanges(owner)
                }
            }
        }
        savedInstanceState?.getString("page")?.let { saved ->
            if (saved in RESTORABLE_PAGES) page.value = Page.valueOf(saved)
        }
        if (savedInstanceState == null) {
            route(intent)
        } else if (page.value == Page.PROFILE && profile.value == null && app.backend != null) {
            openProfile()
        } else if (page.value == Page.FAMILY && familySession.value == null && app.backend != null) {
            openFamily()
        }
        enableEdgeToEdge()
        setContent {
            val target by notesTarget.collectAsStateWithLifecycle()
            val requestedPage by page.collectAsStateWithLifecycle()
            val add by manualAdd.collectAsStateWithLifecycle()
            val working by busy.collectAsStateWithLifecycle()
            val message by status.collectAsStateWithLifecycle()
            val session by familySession.collectAsStateWithLifecycle()
            val familyInvite by pendingFamilyInvite.collectAsStateWithLifecycle()
            val accountProfile by profile.collectAsStateWithLifecycle()
            val accountProfileEmail by profileEmail.collectAsStateWithLifecycle()
            val pendingAccount by account.collectAsStateWithLifecycle()
            val refresh by deletionRefresh.collectAsStateWithLifecycle()
            val permissionVersion by permissionsChanged.collectAsStateWithLifecycle()
            val settings by app.prefs.settings.collectAsStateWithLifecycle(null)
            val tag = settings?.takeIf { it.setupComplete }?.languageTag
            activeLanguageTag = tag
            val base = LocalConfiguration.current
            val localized = remember(tag, base) {
                if (tag == null) this@MainActivity else android.view.ContextThemeWrapper(
                    this@MainActivity, theme,
                ).apply {
                    applyOverrideConfiguration(android.content.res.Configuration(base).apply {
                        setLocale(java.util.Locale.forLanguageTag(tag))
                    })
                }
            }
            val configuration = localized.resources.configuration
            CompositionLocalProvider(
                LocalContext provides localized,
                LocalConfiguration provides configuration,
                LocalLayoutDirection provides if (configuration.layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL)
                    LayoutDirection.Rtl else LayoutDirection.Ltr,
            ) {
                val darkMode = settings?.darkMode == true
                SideEffect {
                    WindowCompat.getInsetsController(window, window.decorView).apply {
                        isAppearanceLightStatusBars = !darkMode
                        isAppearanceLightNavigationBars = !darkMode
                    }
                }
                PingMeeTheme(dark = darkMode) {
                    PingMeeBackdrop()
                    settings?.let { preferences ->
                        val owner = preferences.activeAuthId ?: GUEST_OWNER
                        val backend = app.backend
                        val speakActive = backend?.speak?.isRunning?.collectAsStateWithLifecycle()?.value == true
                        val speakResultOwner = backend?.speak?.resultOwner?.collectAsStateWithLifecycle()?.value
                        val speakShift = backend?.speak?.shift?.collectAsStateWithLifecycle()?.value?.takeIf { speakResultOwner == owner }
                        val guest = owner == GUEST_OWNER
                        val trialEndsAt = preferences.guestTrialEndsAt
                        // Persist the Guest choice with its deadline, not in the onboarding page state.
                        val needsGuestChoice = guest && preferences.setupComplete && trialEndsAt == null && backend != null
                        // permissionVersion advances synchronously on every resume, including offline returns.
                        var now by remember(trialEndsAt, permissionVersion) { mutableLongStateOf(System.currentTimeMillis()) }
                        LaunchedEffect(guest, preferences.setupComplete, trialEndsAt, backend, permissionVersion) {
                            if (!guest || !preferences.setupComplete) return@LaunchedEffect
                            if (trialEndsAt == null) {
                                if (backend == null) app.prefs.startGuestTrialIfNeeded()
                                return@LaunchedEffect
                            }
                            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                                do {
                                    now = System.currentTimeMillis()
                                    if (now >= trialEndsAt) break
                                    delay((trialEndsAt - now).coerceAtMost(30_000L))
                                } while (true)
                            }
                        }
                        val guestExpired = guest && GuestAccess.expired(trialEndsAt, now)
                        val destination = when {
                            requestedPage == Page.RECOVERY -> Page.RECOVERY
                            requestedPage == Page.IMPORT -> {
                                val verified = pendingAccount?.session
                                if (guest && verified != null && backend?.auth?.isCurrentVerifiedSession(verified) == true)
                                    Page.IMPORT else Page.ACCOUNT
                            }
                            guestExpired || needsGuestChoice -> Page.ACCOUNT
                            else -> requestedPage
                        }
                        LaunchedEffect(owner, backend, preferences.pendingWithdrawals) {
                            if (owner == GUEST_OWNER || backend == null) return@LaunchedEffect
                            val event = com.pingmee.app.data.VoiceWithdrawal.next(preferences.pendingWithdrawals, owner)
                                ?: return@LaunchedEffect
                            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                                var retryMillis = 5_000L
                                while (true) {
                                    try {
                                        val verified = backend.auth.verifiedSession()
                                        if (verified?.authUserId == owner) {
                                            backend.rpc.recordWithdrawal(verified, event)
                                            app.prefs.acknowledgeWithdrawal(event)
                                            return@repeatOnLifecycle
                                        }
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (failure: com.pingmee.app.data.SupabaseHttpException) {
                                        AppLog.w("MainActivity", "retryWithdrawal", failure)
                                        if (failure.status in setOf(400, 404)) return@repeatOnLifecycle
                                    } catch (failure: Exception) {
                                        AppLog.w("MainActivity", "retryWithdrawal", failure)
                                        // Keep the same event ID when a response is lost.
                                    }
                                    delay(retryMillis)
                                    retryMillis = (retryMillis * 2).coerceAtMost(300_000L)
                                }
                            }
                        }
                        val currentIdentity: suspend () -> LiveTokenClient.Identity? = {
                            backend?.auth?.let { auth ->
                                if (guest) trialEndsAt?.let { auth.guestSpeakIdentity(it) }
                                else auth.verifiedSession()?.takeIf { it.authUserId == owner }?.let { verified ->
                                    LiveTokenClient.Identity(verified.authUserId, verified.accessToken) {
                                        auth.isCurrentVerifiedSession(verified)
                                    }
                                }
                            }
                        }
                        LaunchedEffect(
                            owner, preferences.setupComplete, preferences.termsAccepted, preferences.ageConfirmed18Plus,
                            preferences.voiceConsentGranted, preferences.notificationsReviewed,
                            preferences.exactAlarmsReviewed, preferences.consentSyncPending, permissionVersion, backend,
                            preferences.termsNoticeVersion, preferences.voiceNoticeVersion,
                        ) {
                            if (owner == GUEST_OWNER || backend == null) return@LaunchedEffect
                            val verified = backend.auth.verifiedSession()?.takeIf { it.authUserId == owner } ?: return@LaunchedEffect
                            val notifState = when (notificationSetupAccess()) {
                                SetupAccess.AVAILABLE -> "granted"
                                SetupAccess.SETTINGS -> "settings_required"
                                SetupAccess.REQUEST -> if (preferences.notificationsReviewed) "denied" else "not_requested"
                            }
                            val exactAllowed = Build.VERSION.SDK_INT < 31 || runCatching {
                                getSystemService(android.app.AlarmManager::class.java)?.canScheduleExactAlarms() == true
                            }.getOrDefault(false)
                            val fullScreenAllowed = Build.VERSION.SDK_INT < 34 || runCatching {
                                getSystemService(android.app.NotificationManager::class.java)?.canUseFullScreenIntent() == true
                            }.getOrDefault(false)
                            val micOs = when (setupAccess(Manifest.permission.RECORD_AUDIO)) {
                                SetupAccess.AVAILABLE -> "granted"
                                SetupAccess.SETTINGS -> "settings_required"
                                SetupAccess.REQUEST -> "not_requested"
                            }
                            val termsIso = preferences.termsAcceptedAt?.let { java.time.Instant.ofEpochMilli(it).toString() }
                            val voiceIso = preferences.voiceConsentAt?.let { java.time.Instant.ofEpochMilli(it).toString() }
                            val nowIso = java.time.Instant.now().toString()
                            val items = listOf(
                                com.pingmee.app.data.SupabaseRpc.ConsentSyncItem(
                                    key = "terms_privacy",
                                    granted = preferences.termsAccepted,
                                    osState = if (preferences.termsAccepted) "reviewed" else "not_requested",
                                    noticeVersion = preferences.termsNoticeVersion,
                                    appVersionCode = BuildConfig.VERSION_CODE,
                                    clientRecordedAtIso = termsIso ?: nowIso,
                                ),
                                com.pingmee.app.data.SupabaseRpc.ConsentSyncItem(
                                    key = "age_18_plus",
                                    granted = preferences.ageConfirmed18Plus,
                                    osState = if (preferences.ageConfirmed18Plus) "reviewed" else "not_requested",
                                    noticeVersion = preferences.termsNoticeVersion,
                                    appVersionCode = BuildConfig.VERSION_CODE,
                                    clientRecordedAtIso = nowIso,
                                ),
                                com.pingmee.app.data.SupabaseRpc.ConsentSyncItem(
                                    key = "voice_ai",
                                    granted = preferences.voiceConsentGranted,
                                    osState = if (preferences.voiceConsentGranted) "granted" else "denied",
                                    noticeVersion = preferences.voiceNoticeVersion,
                                    appVersionCode = BuildConfig.VERSION_CODE,
                                    clientRecordedAtIso = voiceIso ?: nowIso,
                                ),
                                com.pingmee.app.data.SupabaseRpc.ConsentSyncItem(
                                    key = "notifications",
                                    granted = notifState == "granted",
                                    osState = notifState,
                                    noticeVersion = UserPrefs.CURRENT_NOTICE_VERSION,
                                    appVersionCode = BuildConfig.VERSION_CODE,
                                    clientRecordedAtIso = nowIso,
                                ),
                                com.pingmee.app.data.SupabaseRpc.ConsentSyncItem(
                                    key = "exact_alarms",
                                    granted = exactAllowed,
                                    osState = if (exactAllowed) "granted" else if (preferences.exactAlarmsReviewed) "denied" else "not_requested",
                                    noticeVersion = UserPrefs.CURRENT_NOTICE_VERSION,
                                    appVersionCode = BuildConfig.VERSION_CODE,
                                    clientRecordedAtIso = nowIso,
                                ),
                                com.pingmee.app.data.SupabaseRpc.ConsentSyncItem(
                                    key = "full_screen_alarms",
                                    granted = fullScreenAllowed,
                                    osState = if (fullScreenAllowed) "granted" else "not_requested",
                                    noticeVersion = UserPrefs.CURRENT_NOTICE_VERSION,
                                    appVersionCode = BuildConfig.VERSION_CODE,
                                    clientRecordedAtIso = nowIso,
                                ),
                                com.pingmee.app.data.SupabaseRpc.ConsentSyncItem(
                                    key = "microphone",
                                    granted = micOs == "granted",
                                    osState = micOs,
                                    noticeVersion = UserPrefs.CURRENT_NOTICE_VERSION,
                                    appVersionCode = BuildConfig.VERSION_CODE,
                                    clientRecordedAtIso = nowIso,
                                ),
                            )
                            val consentSignature = listOf(
                                owner,
                                preferences.termsAccepted,
                                preferences.termsNoticeVersion,
                                preferences.ageConfirmed18Plus,
                                preferences.voiceConsentGranted,
                                preferences.voiceNoticeVersion,
                                notifState,
                                exactAllowed,
                                preferences.exactAlarmsReviewed,
                                fullScreenAllowed,
                                micOs,
                            ).joinToString("|")
                            if (!preferences.consentSyncPending && consentSignature == lastSyncedConsentSignature) {
                                return@LaunchedEffect
                            }
                            try {
                                backend.rpc.recordUserConsents(verified, items)
                                lastSyncedConsentSignature = consentSignature
                                app.prefs.markConsentSynced(owner)
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (failure: Exception) {
                                AppLog.w("MainActivity", "recordUserConsents", failure)
                            }
                        }
                        LaunchedEffect(guestExpired, preferences.voiceConsentGranted, preferences.speakEnabled, backend) {
                            if (guestExpired || !preferences.voiceConsentGranted || !preferences.speakEnabled) {
                                speakTapOwner = null
                                backend?.speak?.stop()
                            }
                        }
                        val remindersState = androidx.compose.runtime.key(owner) {
                            androidx.compose.runtime.saveable.rememberSaveableStateHolder()
                        }
                        var speakOrigin by rememberSaveable(owner) { mutableStateOf(Page.REMINDERS) }
                        var speakEditTarget by remember(owner) { mutableStateOf<String?>(null) }
                        var speakX by rememberSaveable(owner) { mutableStateOf(1f) }
                        var speakY by rememberSaveable(owner) { mutableStateOf(1f) }
                        BackHandler(!guestExpired && !needsGuestChoice && destination != Page.REMINDERS) {
                            if (!working) page.value = if (destination == Page.SPEAK) speakOrigin else Page.REMINDERS
                        }
                        if (destination == Page.REMINDERS && !preferences.setupComplete) {
                            var language by rememberSaveable {
                                mutableStateOf(app.prefs.suggestedLanguage(OnboardingLanguageTags))
                            }
                            val notifications = remember(permissionVersion) { notificationSetupAccess() }
                            val micAccess = remember(permissionVersion) { setupAccess(Manifest.permission.RECORD_AUDIO) }
                            fun completeSetup() {
                                accountAction(localized.getString(R.string.error_save_setup)) {
                                    app.prefs.completeSetup(language, OnboardingLanguageTags)
                                }
                            }
                            val setupPermissions = rememberLauncherForActivityResult(
                                ActivityResultContracts.RequestMultiplePermissions(),
                            ) { grants ->
                                permissionsChanged.value++
                                if (grants[Manifest.permission.POST_NOTIFICATIONS] == true) {
                                    lifecycleScope.launch { app.restoreAlarms() }
                                }
                                // Denying an optional permission must not block manual reminders.
                                completeSetup()
                            }
                            Scaffold(
                                containerColor = androidx.compose.ui.graphics.Color.Transparent,
                                contentColor = androidx.compose.material3.MaterialTheme.colorScheme.onBackground,
                            ) { padding ->
                                OnboardingScreen(
                                    language,
                                    notifications,
                                    micAccess = micAccess,
                                    onLanguageChange = { language = it },
                                    onConsent = { enableVoice ->
                                        if (!enableVoice) backend?.speak?.stop()
                                        try {
                                            app.prefs.recordSetupConsent(enableVoice)
                                            true
                                        } catch (cancelled: CancellationException) {
                                            throw cancelled
                                        } catch (failure: Exception) {
                                            AppLog.w("MainActivity", "saveSetup", failure)
                                            status.value = localized.getString(R.string.error_save_setup)
                                            false
                                        }
                                    },
                                    onEnableNotifications = {
                                        enableAlerts()
                                        lifecycleScope.launch { app.prefs.markNotificationsReviewed() }
                                    },
                                    onExactAlarms = {
                                        enableExactAlarms()
                                        lifecycleScope.launch { app.prefs.markExactAlarmsReviewed() }
                                    },
                                    onFullScreen = ::enableFullScreen,
                                    onRequestMic = ::requestMicPermission,
                                    onContinue = { requested ->
                                        if (requested.isEmpty()) {
                                            completeSetup()
                                        } else {
                                            val editor = getPreferences(MODE_PRIVATE).edit()
                                            requested.forEach { editor.putBoolean(it, true) }
                                            editor.apply()
                                            if (Manifest.permission.POST_NOTIFICATIONS in requested) {
                                                lifecycleScope.launch { app.prefs.markNotificationsReviewed() }
                                            }
                                            setupPermissions.launch(requested.toTypedArray())
                                        }
                                    },
                                    modifier = Modifier.padding(padding),
                                )
                            }
                        } else if (destination == Page.REMINDERS) {
                            val expenseCloud = remember(backend, owner, guest) {
                                if (backend == null || guest) null else object : ExpenseCloudGateway {
                                    override suspend fun read(fromDateIso: String, toDateIso: String, limit: Int) =
                                        runExpenseCloudCallValue(
                                            block = {
                                                val session = verifyActiveAccount(backend.auth)
                                                check(session.authUserId == owner)
                                                backend.rpc.readExpenses(session, fromDateIso, toDateIso, limit)
                                            },
                                            onError = { AppLog.w("ExpensesSync", "read", it) },
                                        )

                                    override suspend fun upsert(record: ExpenseRecord, currencyCode: String, mutationId: String) =
                                        runExpenseCloudCall(
                                            block = {
                                                val session = verifyActiveAccount(backend.auth)
                                                check(session.authUserId == owner)
                                                backend.rpc.upsertExpense(session, record.toCloudItem(currencyCode), mutationId)
                                            },
                                            onError = { AppLog.w("ExpensesSync", "upsert", it) },
                                        )

                                    override suspend fun delete(id: String, mutationId: String) =
                                        runExpenseCloudCall(
                                            block = {
                                                val session = verifyActiveAccount(backend.auth)
                                                check(session.authUserId == owner)
                                                backend.rpc.deleteExpense(session, id, mutationId)
                                            },
                                            onError = { AppLog.w("ExpensesSync", "delete", it) },
                                        )

                                    override suspend fun savePrefs(currencyCode: String, monthlyBudget: Double) =
                                        runExpenseCloudCall(
                                            block = {
                                                val session = verifyActiveAccount(backend.auth)
                                                check(session.authUserId == owner)
                                                backend.rpc.saveExpensePrefs(session, currencyCode, monthlyBudget)
                                            },
                                            onError = { AppLog.w("ExpensesSync", "savePrefs", it) },
                                        )
                                }
                            }
                            remindersState.SaveableStateProvider(owner) {
                                NavGraph(
                                    app.reminders, app.notes, owner, preferences.languageTag, target, { notesTarget.value = null },
                                    add, { manualAdd.value = false }, { speakOrigin = Page.REMINDERS; if (!speakActive) speakTapOwner = owner; page.value = Page.SPEAK },
                                    { page.value = Page.SETTINGS }, ::enableAlerts, ::enableExactAlarms,
                                    preferences.displayName,
                                    {
                                        if (backend == null) status.value = localized.getString(R.string.family_needs_account)
                                        else if (guest) openAccount()
                                        else openFamily()
                                    },
                                    pendingFamilyInvite = familyInvite,
                                    onConsumeFamilyInvite = { pendingFamilyInvite.value = null },
                                    onOpenProfile = if (backend != null && !guest) ::openProfile else null,
                                    requestedScreen = requestedNavTab.collectAsStateWithLifecycle().value,
                                    onConsumeRequestedScreen = { requestedNavTab.value = null },
                                    timeFormatMode = preferences.timeFormatMode,
                                    expenseCloud = expenseCloud,
                                    speakActive = speakActive,
                                    onStopSpeak = { backend?.speak?.requestStop() },
                                    speakX = speakX,
                                    speakY = speakY,
                                    onSpeakPositionChanged = { x, y -> speakX = x; speakY = y },
                                    requestedEditReminder = speakEditTarget,
                                    onConsumeRequestedEditReminder = { speakEditTarget = null },
                                )
                            }
                        } else {
                            Scaffold(
                                containerColor = androidx.compose.ui.graphics.Color.Transparent,
                                contentColor = androidx.compose.material3.MaterialTheme.colorScheme.onBackground,
                                bottomBar = {
                                    if (destination in listOf(Page.SETTINGS, Page.PROFILE, Page.FAMILY, Page.SPEAK)) {
                                        Column(Modifier.fillMaxWidth().imePadding()) {
                                            com.pingmee.app.ui.theme.PingMeeBottomBar(
                                                activeTab = null,
                                                onSelectTab = { tab ->
                                                    requestedNavTab.value = tab
                                                    page.value = Page.REMINDERS
                                                },
                                            )
                                        }
                                    }
                                },
                            ) { padding ->
                                val backdrop = when (destination) {
                                    Page.SETTINGS -> PageBackdrop.SETTINGS
                                    Page.PROFILE -> PageBackdrop.PROFILE
                                    Page.FAMILY -> PageBackdrop.FAMILY
                                    Page.SPEAK -> PageBackdrop.VOICE
                                    Page.ACCOUNT, Page.RECOVERY -> PageBackdrop.ACCOUNT
                                    Page.IMPORT -> PageBackdrop.SETUP
                                    Page.REMINDERS -> PageBackdrop.HOME
                                }
                                androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().padding(padding)
                                    .pingMeePageBackdrop(backdrop)) {
                                Column(Modifier.fillMaxSize()) {
                                    if (destination == Page.SPEAK) {
                                        com.pingmee.app.ui.theme.PingMeeBrandBar(
                                            modifier = Modifier.padding(horizontal = 16.dp),
                                            onBack = { page.value = speakOrigin },
                                        )
                                    } else if (destination != Page.ACCOUNT && destination != Page.RECOVERY &&
                                        destination != Page.PROFILE && destination != Page.SETTINGS &&
                                        destination != Page.IMPORT
                                    ) {
                                        TextButton(
                                            enabled = !working,
                                            onClick = { page.value = Page.REMINDERS },
                                        ) { Text(stringResource(R.string.back_to_reminders)) }
                                    }
                                    when (destination) {
                                        Page.SETTINGS -> SettingsScreen(
                                            preferences,
                                            backend != null,
                                            repository = app.reminders,
                                            onSync = { PersonalSyncWorker.enqueue(app, owner) },
                                            onResolve = { conflict, local, useCloud ->
                                                accountAction(localized.getString(R.string.error_reminder_changed_review)) {
                                                    app.reminders.resolveConflict(conflict, local, useCloud)
                                                }
                                            },
                                            onSignIn = ::openAccount,
                                            onProfile = ::openProfile,
                                            onSignOut = ::signOut,
                                            onFamily = ::openFamily,
                                            onNotifications = ::enableAlerts,
                                            notificationAccess = remember(permissionVersion) { notificationSetupAccess() },
                                            micAccess = remember(permissionVersion) { setupAccess(Manifest.permission.RECORD_AUDIO) },
                                            onRequestMic = ::requestMicPermission,
                                            onExactAlarms = ::enableExactAlarms,
                                            onFullScreen = ::enableFullScreen,
                                            onBatterySettings = ::openBatterySettings,
                                            onLanguageChanged = { language ->
                                                accountAction(localized.getString(R.string.error_save_language)) {
                                                    app.prefs.setLanguage(language, OnboardingLanguageTags)
                                                }
                                            },
                                            onBack = { page.value = Page.REMINDERS },
                                            onTimeFormatChanged = { mode ->
                                                lifecycleScope.launch { app.prefs.setTimeFormatMode(mode) }
                                            },
                                            onAlertsChanged = { speech, privateWhenLocked ->
                                                accountAction(localized.getString(R.string.error_save_alerts)) {
                                                    app.prefs.setAlertPreferences(speech, privateWhenLocked)
                                                }
                                            },
                                            onAppearanceChanged = { dark ->
                                                accountAction(localized.getString(R.string.error_save_appearance)) {
                                                    app.prefs.setDarkMode(dark)
                                                }
                                            },
                                            voiceSessionActive = speakActive,
                                            onSpeakVoiceChanged = { style ->
                                                accountAction(localized.getString(R.string.error_save_speak)) { app.prefs.setSpeakVoice(style) }
                                            },
                                            onSpeakChanged = { enabled ->
                                                accountAction(localized.getString(R.string.error_save_speak)) {
                                                    app.prefs.setSpeakEnabled(enabled)
                                                }
                                            },
                                            onVoiceConsentChanged = { granted ->
                                                lifecycleScope.launch {
                                                    if (!granted) backend?.speak?.stop()
                                                    try {
                                                        app.prefs.setVoiceConsent(granted, if (granted)
                                                            UserPrefs.ITEMISED_NOTICE_VERSION else preferences.voiceNoticeVersion)
                                                        if (granted) app.prefs.setSpeakEnabled(true)
                                                    } catch (cancelled: CancellationException) {
                                                        throw cancelled
                                                    } catch (failure: Exception) {
                                                        AppLog.w("MainActivity", "updateSettings", failure)
                                                        status.value = localized.getString(R.string.error_save_speak)
                                                    }
                                                }
                                            },
                                            onTestReminder = {
                                                if (!NotificationHelper.allowed(this@MainActivity)) {
                                                    enableAlerts()
                                                } else if (!scheduleTestReminder()) {
                                                    enableAlerts()
                                                } else {
                                                    status.value = localized.getString(R.string.setup_test_scheduled)
                                                }
                                            },
                                        )
                                        Page.SPEAK -> SpeakScreen(
                                            timeFormatMode = preferences.timeFormatMode,
                                            voiceStyle = preferences.speakVoice,
                                            onSpeakVoiceChanged = { style ->
                                                accountAction(localized.getString(R.string.error_save_speak)) { app.prefs.setSpeakVoice(style) }
                                            },
                                            onEditReminder = { id ->
                                                speakEditTarget = id
                                                manualAdd.value = false
                                                speakTapOwner = null
                                                page.value = Page.REMINDERS
                                            },
                                            onSignIn = ::openAccount,
                                            session = backend?.speak?.takeIf { preferences.speakEnabled && preferences.voiceConsentGranted },
                                            owner = owner,
                                            draftRepository = app.reminders,
                                            consumeTap = { (speakTapOwner == owner).also { speakTapOwner = null } },
                                            currentIdentity = currentIdentity,
                                            onManualAdd = {
                                                manualAdd.value = true
                                                page.value = Page.REMINDERS
                                            },
                                            languageTag = preferences.languageTag,
                                            voiceConsentGranted = preferences.voiceConsentGranted,
                                            micWasRequested = getPreferences(MODE_PRIVATE)
                                                .getBoolean(Manifest.permission.RECORD_AUDIO, false),
                                            onMicRequested = {
                                                getPreferences(MODE_PRIVATE).edit()
                                                    .putBoolean(Manifest.permission.RECORD_AUDIO, true).apply()
                                            },
                                            onGrantVoiceConsent = {
                                                lifecycleScope.launch {
                                                    try {
                                                        app.prefs.setVoiceConsent(true, UserPrefs.ITEMISED_NOTICE_VERSION)
                                                        app.prefs.setSpeakEnabled(true)
                                                    } catch (cancelled: CancellationException) {
                                                        throw cancelled
                                                    } catch (failure: Exception) {
                                                        AppLog.w("MainActivity", "grantVoiceConsent", failure)
                                                        status.value = localized.getString(R.string.error_save_speak)
                                                    }
                                                }
                                            },
                                        )
                                        Page.ACCOUNT, Page.RECOVERY -> if (backend != null) {
                                            if (guestExpired) Text(stringResource(R.string.guest_access_ended))
                                            AuthScreen(
                                                backend.auth,
                                                onSignedIn = ::prepareAccount,
                                                onBack = {
                                                    if (guestExpired || needsGuestChoice) finish()
                                                    else page.value = Page.SETTINGS
                                                },
                                                onGoogleSignIn = ::startGoogleSignIn,
                                                onPasswordReset = {
                                                    page.value = Page.ACCOUNT
                                                    status.value = localized.getString(R.string.password_updated_sign_in)
                                                },
                                                onContinueAsGuest = if (guestExpired || !guest || destination == Page.RECOVERY) null else ({
                                                    accountAction(localized.getString(R.string.error_save_setup)) {
                                                        app.prefs.startGuestTrialIfNeeded()
                                                        page.value = Page.REMINDERS
                                                    }
                                                }),
                                                resetPassword = destination == Page.RECOVERY,
                                                externalBusy = working,
                                            )
                                        } else {
                                            if (guestExpired) Text(stringResource(R.string.guest_access_ended))
                                            Text(stringResource(R.string.sign_in_unavailable))
                                        }
                                        Page.PROFILE -> if (backend != null) accountProfile?.let { current ->
                                            ProfileScreen(
                                                current,
                                                onBack = { page.value = Page.SETTINGS },
                                                onSaveProfile = { name, country, phone ->
                                                    val verified = verifyActiveAccount(backend.auth)
                                                    backend.rpc.updateAccountProfile(verified, name, country, phone).also {
                                                        app.prefs.updateDisplayName(verified.authUserId, it.displayName)
                                                        profile.value = it
                                                    }
                                                },
                                                onLoadDeletionStatus = {
                                                    val verified = verifyActiveAccount(backend.auth)
                                                    backend.rpc.accountDeletionStatus(verified)?.also {
                                                        backend.auth.rememberDeletionRequest(verified.authUserId, it.requestId)
                                                    }
                                                },
                                                loadOwnedFamilies = {
                                                    val verified = verifyActiveAccount(backend.auth)
                                                    backend.rpc.familyGroups(verified).filter { it.owner }.associateWith {
                                                        backend.rpc.familyMembers(verified, it.id)
                                                    }
                                                },
                                                onRequestDeletionWithPassword = { password, plan ->
                                                    val verified = backend.auth.reauthenticatePassword(password)
                                                    check(app.prefs.settings.first().activeAuthId == verified.authUserId)
                                                    backend.rpc.requestAccountDeletion(verified, plan).also {
                                                        backend.auth.rememberDeletionRequest(verified.authUserId, it.requestId)
                                                    }
                                                },
                                                onGoogleReauthenticate = ::startGoogleDeletionConfirmation,
                                                deletionRefreshKey = refresh,
                                                onLoadProfilePhoto = {
                                                    val verified = verifyActiveAccount(backend.auth)
                                                    backend.rpc.profilePhoto(verified)
                                                },
                                                onUploadProfilePhoto = { bytes ->
                                                    val verified = verifyActiveAccount(backend.auth)
                                                    backend.rpc.profilePhoto(verified, bytes)
                                                },
                                                onDeleteProfilePhoto = {
                                                    val verified = verifyActiveAccount(backend.auth)
                                                    backend.rpc.deleteProfilePhoto(verified)
                                                },
                                                email = accountProfileEmail,
                                                languageTag = preferences.languageTag,
                                                onLanguageChanged = { language ->
                                                    accountAction(localized.getString(R.string.error_save_language)) {
                                                        app.prefs.setLanguage(language, OnboardingLanguageTags)
                                                    }
                                                },
                                                onOpenSettings = { page.value = Page.SETTINGS },
                                            )
                                        }
                                        Page.IMPORT -> {
                                            val guestReminders by app.reminders.rememberGuestReminders()
                                                .collectAsStateWithLifecycle(emptyList())
                                            val guestNotes by remember { app.notes.observeAll(GUEST_OWNER) }
                                                .collectAsStateWithLifecycle(emptyList())
                                            val utilityCounts by guestUtilities.collectAsStateWithLifecycle()
                                            GuestImportScreen(guestReminders, guestNotes, ::activateAccount, {
                                                activateAccount(emptySet(), emptySet(), emptySet())
                                            }, working, utilityCounts = utilityCounts)
                                        }
                                        Page.FAMILY -> if (backend != null) {
                                            FamilyScreen(
                                                session,
                                                backend.rpc,
                                                onSignIn = ::openAccount,
                                                onAssignmentsChanged = {
                                                    session?.let { app.queueFamilySync(it.authUserId) }
                                                },
                                                onEnableDelivery = {
                                                    val verified = session
                                                    if (verified != null && verified.authUserId == owner &&
                                                        backend.auth.isCurrentVerifiedSession(verified)
                                                    ) {
                                                        if (FamilyPush.enable(app, owner)) {
                                                            status.value = localized.getString(R.string.family_device_register_online)
                                                        } else {
                                                            status.value = localized.getString(R.string.firebase_config_unavailable)
                                                        }
                                                    }
                                                },
                                                pendingFamilyInvite = familyInvite,
                                                timeFormatMode = preferences.timeFormatMode,
                                                onConsumeFamilyInvite = { pendingFamilyInvite.value = null },
                                            )
                                        }
                                        Page.REMINDERS -> Unit
                                    }
                                }
                                if (destination in listOf(Page.SETTINGS, Page.PROFILE, Page.FAMILY)) {
                                    FloatingSpeakOverlay(
                                        x = speakX,
                                        y = speakY,
                                        onPositionChanged = { x, y -> speakX = x; speakY = y },
                                        onClick = {
                                            speakOrigin = destination
                                            if (!speakActive) speakTapOwner = owner
                                            page.value = Page.SPEAK
                                        },
                                        active = speakActive,
                                        onStop = { backend?.speak?.requestStop() },
                                    )
                                }
                                }
                            }
                        }
                        if (destination != Page.SPEAK) {
                            if (speakShift != null) {
                                com.pingmee.app.ui.speak.SpeakConfirmDialog(speakShift)
                            } else if (backend != null && preferences.speakEnabled && preferences.voiceConsentGranted &&
                                !guestExpired && !needsGuestChoice && destination in listOf(Page.REMINDERS, Page.SETTINGS, Page.PROFILE, Page.FAMILY)) {
                                com.pingmee.app.ui.speak.GlobalSpeakResultHost(
                                    backend.speak, owner, app.reminders,
                                    onViewResult = { speakTapOwner = null; speakOrigin = destination; page.value = Page.SPEAK },
                                )
                            }
                        }
                    }
                    message?.let {
                        AlertDialog(
                            onDismissRequest = { status.value = null },
                            text = { Text(it) },
                            confirmButton = { TextButton(onClick = { status.value = null }) { Text(stringResource(R.string.ok)) } },
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        route(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("page", page.value.name)
        super.onSaveInstanceState(outState)
    }

    @Composable
    private fun ReminderRepository.rememberGuestReminders() =
        remember(this) { reminders(GUEST_OWNER) }

    private fun route(intent: Intent) {
        if (intent.action != Intent.ACTION_VIEW) {
            intent.getStringExtra(LINKED_REMINDER)
                ?.takeIf { runCatching { java.util.UUID.fromString(it).toString().equals(it, ignoreCase = true) }.getOrDefault(false) }
                ?.let {
                    notesTarget.value = it
                    page.value = Page.REMINDERS
                }
        }
        val callback = intent.data ?: return
        if (intent.action != Intent.ACTION_VIEW) return
        if (isFamilyInviteUri(callback)) {
            if (app.backend == null) {
                pendingFamilyInvite.value = null
                status.value = localizedString(R.string.family_needs_account)
                return
            }
            extractFamilyInvite(callback)?.let { invite ->
                pendingFamilyInvite.value = invite
                if (page.value != Page.FAMILY) page.value = Page.REMINDERS
            }
            return
        }
        if (callback.scheme != packageName) return
        val backend = app.backend ?: return
        handleAuthCallback(backend, callback)
    }

    private fun handleAuthCallback(backend: PingMeeApp.Backend, callback: Uri) {
        val auth = backend.auth
        if (busy.value) {
            pendingAuthCallback.value = callback
            return
        }
        accountAction(localizedString(R.string.error_account_verification)) {
            when (val result = auth.completeAuthCallback(callback)) {
                AuthManager.CallbackResult.SIGNED_IN -> loadAccount(auth, recordSignIn = true)
                AuthManager.CallbackResult.PASSWORD_RECOVERY -> page.value = Page.RECOVERY
                is AuthManager.CallbackResult.Reauthenticated -> {
                    val verified = verifyActiveAccount(auth)
                    check(result.owner == verified.authUserId)
                    val requested = backend.rpc.requestAccountDeletion(verified, result.choices)
                    auth.rememberDeletionRequest(verified.authUserId, requested.requestId)
                    profile.value = requireNotNull(auth.readProfile())
                    profileEmail.value = auth.accountEmail()
                    deletionRefresh.value++
                    page.value = Page.PROFILE
                }
                AuthManager.CallbackResult.IGNORED -> Unit
            }
        }
    }

    private fun isFamilyInviteUri(uri: Uri): Boolean =
        (uri.scheme == "com.pingmee.app" && uri.host == "join") ||
            (uri.scheme == "https" && (uri.host == "www.pingmeeapp.in" || uri.host == "pingmeeapp.in") &&
                (uri.path == "/family" || uri.path?.startsWith("/family/") == true))

    private fun extractFamilyInvite(uri: Uri): String? {
        uri.getQueryParameter("token")?.trim()?.uppercase(java.util.Locale.ROOT)
            ?.takeIf { it.matches(FAMILY_INVITE_REGEX) }?.let { return "token:$it" }
        return uri.getQueryParameter("code")?.trim()?.uppercase(java.util.Locale.ROOT)
            ?.takeIf { it.matches(FAMILY_INVITE_REGEX) }?.let { "code:$it" }
    }

    private fun startGoogleSignIn() {
        val auth = app.backend?.auth ?: return
        accountAction(localizedString(R.string.error_open_google_sign_in)) {
            startActivity(Intent(Intent.ACTION_VIEW, auth.beginGoogleSignIn()))
        }
    }

    private fun prepareAccount() {
        val auth = app.backend?.auth ?: return
        accountAction(localizedString(R.string.error_load_account)) { loadAccount(auth, recordSignIn = true) }
    }

    private fun openAccount() {
        val auth = app.backend?.auth ?: return
        accountAction(localizedString(R.string.error_open_account)) {
            when {
                auth.hasStoredAccount() -> loadAccount(auth)
                auth.hasPasswordRecovery() -> page.value = Page.RECOVERY
                else -> page.value = Page.ACCOUNT
            }
        }
    }

    private fun openProfile() {
        val auth = app.backend?.auth ?: return
        accountAction(localizedString(R.string.error_load_profile)) {
            readAccountProfileAndOpen(auth, Page.PROFILE)
        }
    }

    private suspend fun readAccountProfileAndOpen(
        auth: AuthManager,
        target: Page,
    ) {
        verifyActiveAccount(auth)
        profile.value = requireNotNull(auth.readProfile())
        profileEmail.value = auth.accountEmail()
        page.value = target
    }

    private fun startGoogleDeletionConfirmation(plan: Map<String, String>) {
        val auth = app.backend?.auth ?: return
        accountAction(localizedString(R.string.error_start_google_verification)) {
            val owner = requireNotNull(app.prefs.settings.first().activeAuthId)
            startActivity(Intent(Intent.ACTION_VIEW, auth.beginGoogleReauthentication(owner, plan)))
        }
    }

    private suspend fun verifyActiveAccount(auth: AuthManager): AuthManager.VerifiedSession {
        val session = requireNotNull(auth.verifiedSession())
        check(session.authUserId == app.prefs.settings.first().activeAuthId)
        return session
    }

    private suspend fun loadAccount(auth: AuthManager, recordSignIn: Boolean = false) {
        val session = requireNotNull(auth.verifiedSession())
        if (recordSignIn) app.backend?.rpc?.let { rpc ->
            com.pingmee.app.data.launchSilentSignInLog(lifecycleScope) {
                val languageTag = app.prefs.settings.first().languageTag
                rpc.recordAndroidSignIn(session, languageTag)
            }
        }
        val loadedProfile = requireNotNull(auth.readProfile())
        check(auth.isCurrentVerifiedSession(session))
        account.value = Account(session, loadedProfile)
        val wasGuest = app.prefs.settings.first().activeAuthId == null
        guestUtilities.value = if (wasGuest) withContext(UtilitiesIo.dispatcher) { guestUtilityCounts(app) } else emptyMap()
        val hasGuestData = wasGuest &&
            (app.reminders.reminders(GUEST_OWNER).first().isNotEmpty() || app.notes.observeAll(GUEST_OWNER).first().isNotEmpty() || guestUtilities.value.isNotEmpty())
        if (hasGuestData) page.value = Page.IMPORT
        else finishAccount(emptySet(), emptySet())
    }

    private fun activateAccount(importIds: Set<String>, noteIds: Set<String>, utilities: Set<String>) {
        accountAction(localizedString(R.string.error_switch_accounts)) { finishAccount(importIds, noteIds, utilities) }
    }

    private suspend fun finishAccount(importIds: Set<String>, noteIds: Set<String>, utilities: Set<String> = emptySet()) {
        val pending = requireNotNull(account.value)
        check(app.backend?.auth?.isCurrentVerifiedSession(pending.session) == true)
        app.backend?.speak?.stop()
        speakTapOwner = null
        if (app.prefs.settings.first().activeAuthId == null) {
            FocusTimerStore.cancelForSignOut(app, GUEST_OWNER)
            check(app.backend?.auth?.isCurrentVerifiedSession(pending.session) == true)
            importGuestUtilities(app, pending.session.authUserId, utilities, importIds)
        } else {
            check(utilities.isEmpty())
        }
        app.reminders.switchOwner(pending.session.authUserId, pending.profile.userId, importIds, pending.profile.displayName, noteIds)
        app.queueFamilySync(pending.session.authUserId)
        account.value = null
        page.value = Page.REMINDERS
    }

    private fun openFamily() {
        val backend = app.backend ?: return
        accountAction(localizedString(R.string.error_connect_family)) {
            val owner = app.prefs.settings.first().activeAuthId
            familySession.value = backend.auth.verifiedSession()?.takeIf { it.authUserId == owner }
            page.value = Page.FAMILY
            familySession.value?.let { app.queueFamilySync(it.authUserId) }
        }
    }

    private fun signOut() {
        val backend = app.backend ?: return
        accountAction(localizedString(R.string.error_sign_out)) {
            var deviceUnregistered = true
            val owner = requireNotNull(app.prefs.settings.first().activeAuthId)
            val revoked = backend.auth.signOut(owner) { session ->
                FocusTimerStore.cancelForSignOut(app, owner)
                speakTapOwner = null
                val installation = FamilyPush.disable(app, owner)
                FamilySyncWorker.cancel(app, owner)
                PersonalSyncWorker.cancel(app, owner)
                backend.sync.clearForSignOut(owner)
                backend.speak.stop()
                familySession.value = null
                account.value = null
                profile.value = null
                profileEmail.value = null
                app.reminders.switchOwner(null, null)
                if (installation != null && session != null) {
                    try {
                        backend.rpc.unregisterFamilyPush(session, installation)
                        FamilyPush.unbound(app, owner, installation)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        AppLog.w("MainActivity", "unregisterPush", failure)
                        deviceUnregistered = false
                    }
                }
            }
            page.value = Page.REMINDERS
            if (!revoked || !deviceUnregistered) {
                status.value = localizedString(R.string.signed_out_remote_unconfirmed)
            }
        }
    }

    private fun accountAction(failureMessage: String, block: suspend () -> Unit) {
        if (!busy.compareAndSet(expect = false, update = true)) return
        lifecycleScope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                AppLog.w("MainActivity", "accountAction", failure)
                status.value = failureMessage
            } finally {
                busy.value = false
                val deferred = pendingAuthCallback.value
                val backend = app.backend
                if (deferred != null && backend != null && pendingAuthCallback.compareAndSet(deferred, null)) {
                    handleAuthCallback(backend, deferred)
                }
            }
        }
    }

    override fun onStop() {
        speakTapOwner = null
        if (!isChangingConfigurations) {
            app.backend?.speak?.requestStop()
        }
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        permissionsChanged.value++
        checkDeletionCompletion()
        lifecycleScope.launch {
            val prefs = app.prefs.settings.first()
            if (prefs.voiceConsentGranted && prefs.speakEnabled) {
                app.backend?.speak?.warmConnection()
            }
            prefs.activeAuthId?.let {
                PersonalSyncWorker.enqueue(app, it)
                if (FamilyPush.pendingUnbinds(app, it).isNotEmpty()) app.queueFamilySync(it)
            }
        }
        val visible = NotificationHelper.allowed(this)
        val exact = Build.VERSION.SDK_INT < 31 || runCatching {
            getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() == true
        }.getOrDefault(false)
        if (visible && (!alertsAvailable || exact != exactAvailable)) {
            lifecycleScope.launch {
                app.restoreAlarms()
                app.prefs.settings.first().activeAuthId?.let { app.queueFamilySync(it) }
            }
        }
        alertsAvailable = visible
        exactAvailable = exact
    }

    private fun checkDeletionCompletion() {
        val backend = app.backend ?: return
        if (deletionCheck?.isActive == true) return
        deletionCheck = lifecycleScope.launch {
            try {
                for (receipt in backend.auth.deletionReceipts()) {
                    if (!backend.rpc.isAccountPurgeComplete(receipt.requestId)) continue
                    if (!busy.compareAndSet(expect = false, update = true)) return@launch
                    try {
                        val wasActive = app.prefs.settings.first().activeAuthId == receipt.owner
                        FamilyPush.disable(app, receipt.owner)
                        FamilyPush.pendingUnbinds(app, receipt.owner).forEach { FamilyPush.unbound(app, receipt.owner, it) }
                        FamilySyncWorker.cancel(app, receipt.owner)
                        PersonalSyncWorker.cancel(app, receipt.owner)
                        backend.sync.clearDeletedAccount(receipt.owner)
                        clearUtilitiesForOwner(app, receipt.owner)
                        app.reminders.eraseDeletedOwner(receipt.owner)
                        backend.auth.clearDeletedAccount(receipt)
                        if (wasActive && app.prefs.settings.first().activeAuthId == null) {
                            speakTapOwner = null
                            backend.speak.stop()
                            familySession.value = null
                            profile.value = null
                            profileEmail.value = null
                            account.value = null
                            page.value = Page.REMINDERS
                            status.value = localizedString(R.string.account_deletion_confirmed)
                        }
                    } finally {
                        busy.value = false
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                AppLog.w("MainActivity", "confirmPurge", failure)
                // Keep the receipt and retry when the app returns to the foreground.
            }
        }
    }

    private fun localizedString(@StringRes id: Int): String =
        alarmLanguage(activeLanguageTag.orEmpty()).getString(id)

    private fun openSettingsSafely(intent: Intent) {
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            runCatching {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            }
        }
    }

    private fun enableAlerts() {
        if (Build.VERSION.SDK_INT >= 33 && setupAccess(Manifest.permission.POST_NOTIFICATIONS) == SetupAccess.REQUEST) {
            requestPermission(Manifest.permission.POST_NOTIFICATIONS, notificationPermission)
        } else {
            openSettingsSafely(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, packageName),
            )
        }
    }

    private fun setupAccess(permission: String): SetupAccess = when {
        checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED -> SetupAccess.AVAILABLE
        !getPreferences(MODE_PRIVATE).getBoolean(permission, false) ||
            shouldShowRequestPermissionRationale(permission) -> SetupAccess.REQUEST
        else -> SetupAccess.SETTINGS
    }

    private fun notificationSetupAccess(): SetupAccess =
        if (NotificationHelper.allowed(this)) SetupAccess.AVAILABLE
        else if (Build.VERSION.SDK_INT >= 33 && setupAccess(Manifest.permission.POST_NOTIFICATIONS) == SetupAccess.REQUEST) {
            SetupAccess.REQUEST
        } else SetupAccess.SETTINGS

    private fun requestPermission(permission: String, launcher: ActivityResultLauncher<String>) {
        when (setupAccess(permission)) {
            SetupAccess.REQUEST -> {
                getPreferences(MODE_PRIVATE).edit().putBoolean(permission, true).apply()
                launcher.launch(permission)
            }
            SetupAccess.SETTINGS -> openSettingsSafely(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")),
            )
            SetupAccess.AVAILABLE -> Unit
        }
    }

    private fun enableExactAlarms() {
        if (Build.VERSION.SDK_INT >= 31) {
            openSettingsSafely(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
        }
    }

    private fun enableFullScreen() {
        if (Build.VERSION.SDK_INT >= 34) {
            openSettingsSafely(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$packageName")))
        }
    }

    private fun requestMicPermission() {
        if (setupAccess(Manifest.permission.RECORD_AUDIO) == SetupAccess.AVAILABLE) {
            openSettingsSafely(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        } else {
            requestPermission(Manifest.permission.RECORD_AUDIO, micPermission)
        }
    }

    private fun scheduleTestReminder(): Boolean {
        if (!NotificationHelper.allowed(this)) return false
        app.scheduleTestNotification(5_000L, activeLanguageTag.orEmpty())
        return true
    }

    private fun openBatterySettings() {
        openSettingsSafely(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
    }

    companion object {
        private const val LINKED_REMINDER = "linked_reminder"
        private val FAMILY_INVITE_REGEX = Regex("[23456789ABCDEFGHJKLMNPQRSTUVWXYZ]{8}")
        private val RESTORABLE_PAGES = setOf(
            Page.ACCOUNT.name,
            Page.RECOVERY.name,
            Page.SETTINGS.name,
            Page.PROFILE.name,
            Page.FAMILY.name,
            Page.IMPORT.name,
        )

        fun linkedNotesIntent(context: Context, id: String) =
            Intent(context, MainActivity::class.java).putExtra(LINKED_REMINDER, id)
    }
}
