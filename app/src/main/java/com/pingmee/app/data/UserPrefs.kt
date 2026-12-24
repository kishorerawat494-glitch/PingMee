package com.pingmee.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.pingmee.app.BuildConfig
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

private val Context.pingMeePreferences by preferencesDataStore("pingmee_user_preferences")

class UserPrefs internal constructor(private val store: DataStore<Preferences>) {
    constructor(context: Context) : this(context.applicationContext.pingMeePreferences)
    data class Settings(
        val languageTag: String,
        val speakEnabled: Boolean,
        val spokenAlertsEnabled: Boolean,
        val privateOnLockScreen: Boolean,
        val activeUserId: Long?,
        val activeAuthId: String?,
        val setupComplete: Boolean,
        val displayName: String?,
        val guestTrialEndsAt: Long? = null,
        val darkMode: Boolean = false,
        val termsAccepted: Boolean = false,
        val termsAcceptedAt: Long? = null,
        val ageConfirmed18Plus: Boolean = false,
        val voiceConsentGranted: Boolean = false,
        val voiceConsentAt: Long? = null,
        val notificationsReviewed: Boolean = false,
        val exactAlarmsReviewed: Boolean = false,
        val onboardingVersion: Int = 0,
        val consentSyncPending: Boolean = false,
        val pendingWithdrawals: Set<String> = emptySet(),
        val timeFormatMode: String = "12h",
        val termsNoticeVersion: Int = CURRENT_NOTICE_VERSION,
        val voiceNoticeVersion: Int = CURRENT_NOTICE_VERSION,
        val speakVoice: String = "Auto",
    )

    private val languageTag = stringPreferencesKey("language_tag")
    private val speakEnabled = booleanPreferencesKey("speak_enabled")
    private val speakVoice = stringPreferencesKey("speak_voice")
    private val spokenAlertsEnabled = booleanPreferencesKey("spoken_alerts_enabled")
    private val privateOnLockScreen = booleanPreferencesKey("private_on_lock_screen")
    private val activeUserId = longPreferencesKey("active_profile_user_id")
    private val activeAuthId = stringPreferencesKey("active_auth_id")
    private val setupComplete = booleanPreferencesKey("setup_complete")
    private val displayName = stringPreferencesKey("active_display_name")
    private val guestTrialEndsAt = longPreferencesKey("guest_trial_ends_at")
    private val guestVoiceSaves = stringSetPreferencesKey("guest_voice_saves")
    private val guestVoicePending = stringPreferencesKey("guest_voice_pending")
    private val darkMode = booleanPreferencesKey("appearance_dark")
    private val termsAccepted = booleanPreferencesKey("terms_accepted")
    private val termsAcceptedAt = longPreferencesKey("terms_accepted_at")
    private val termsVersion = intPreferencesKey("terms_version")
    private val ageConfirmed18Plus = booleanPreferencesKey("age_confirmed_18_plus")
    private val voiceConsentGranted = booleanPreferencesKey("voice_consent_granted")
    private val voiceConsentAt = longPreferencesKey("voice_consent_at")
    private val voiceConsentVersion = intPreferencesKey("voice_consent_version")
    private val withdrawalHistory = stringSetPreferencesKey("voice_withdrawals")
    private val withdrawalQueue = stringSetPreferencesKey("pending_voice_withdrawals")
    private val notificationsReviewed = booleanPreferencesKey("notifications_reviewed")
    private val exactAlarmsReviewed = booleanPreferencesKey("exact_alarms_reviewed")
    private val onboardingVersion = intPreferencesKey("onboarding_version")
    private val consentSyncPending = booleanPreferencesKey("consent_sync_pending")
    private val timeFormatMode = stringPreferencesKey("time_format_mode")

    val settings: Flow<Settings> = store.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { values ->
            Settings(
                languageTag = values[languageTag] ?: "en",
                speakEnabled = values[speakEnabled] ?: true,
                spokenAlertsEnabled = values[spokenAlertsEnabled] ?: true,
                privateOnLockScreen = values[privateOnLockScreen] ?: true,
                activeUserId = values[activeUserId],
                activeAuthId = values[activeAuthId],
                setupComplete = values[setupComplete] ?: false,
                displayName = values[displayName],
                guestTrialEndsAt = values[guestTrialEndsAt],
                darkMode = values[darkMode] ?: false,
                termsAccepted = values[termsAccepted] ?: false,
                termsAcceptedAt = values[termsAcceptedAt],
                ageConfirmed18Plus = values[ageConfirmed18Plus] ?: false,
                voiceConsentGranted = values[voiceConsentGranted] ?: false,
                voiceConsentAt = values[voiceConsentAt],
                notificationsReviewed = values[notificationsReviewed] ?: false,
                exactAlarmsReviewed = values[exactAlarmsReviewed] ?: false,
                onboardingVersion = values[onboardingVersion] ?: 0,
                consentSyncPending = values[activeAuthId] != null && values[consentSyncPending] == true,
                pendingWithdrawals = values[activeAuthId]?.let { owner ->
                    values[withdrawalQueue].orEmpty().filterTo(mutableSetOf()) {
                        it.split('|', limit = 4).getOrNull(2) == owner
                    }
                }.orEmpty(),
                timeFormatMode = values[timeFormatMode] ?: "12h",
                termsNoticeVersion = values[termsVersion] ?: CURRENT_NOTICE_VERSION,
                voiceNoticeVersion = values[voiceConsentVersion] ?: CURRENT_NOTICE_VERSION,
                speakVoice = values[speakVoice]?.takeIf { it in SPEAK_VOICES } ?: "Auto",
            )
        }

    fun suggestedLanguage(supportedTags: Collection<String>, system: Locale = Locale.getDefault()): String =
        supportedTags.firstOrNull { it.equals(system.toLanguageTag(), ignoreCase = true) }
            ?: supportedTags.firstOrNull { Locale.forLanguageTag(it).language == system.language }
            ?: "en"

    suspend fun setLanguage(tag: String, supportedTags: Collection<String>) {
        require(tag in supportedTags && Locale.forLanguageTag(tag).language.isNotEmpty())
        store.edit { it[languageTag] = tag }
    }

    private fun MutablePreferences.queueConsentSync() {
        if (this[activeAuthId] != null) this[consentSyncPending] = true
    }

    suspend fun completeSetup(tag: String, supportedTags: Collection<String>) {
        require(tag in supportedTags)
        store.edit {
            it[languageTag] = tag
            it[setupComplete] = true
            it[onboardingVersion] = CURRENT_ONBOARDING_VERSION
            it.queueConsentSync()
        }
    }

    suspend fun markNotificationsReviewed() {
        store.edit {
            it[notificationsReviewed] = true
            it.queueConsentSync()
        }
    }

    suspend fun markExactAlarmsReviewed() {
        store.edit {
            it[exactAlarmsReviewed] = true
            it.queueConsentSync()
        }
    }

    suspend fun recordSetupConsent(enableVoice: Boolean, version: Int = ITEMISED_NOTICE_VERSION) {
        store.edit {
            val at = System.currentTimeMillis()
            it[termsAccepted] = true
            it[termsAcceptedAt] = at
            it[termsVersion] = version
            it[ageConfirmed18Plus] = true
            updateVoiceConsent(it, enableVoice, version, at)
        }
    }

    suspend fun setVoiceConsent(granted: Boolean, version: Int = CURRENT_NOTICE_VERSION) {
        store.edit { updateVoiceConsent(it, granted, version, System.currentTimeMillis()) }
    }

    private fun updateVoiceConsent(it: MutablePreferences, granted: Boolean, version: Int, at: Long) {
        val event = VoiceWithdrawal.transition(
            it[voiceConsentGranted] == true, granted, it[activeAuthId], at, version, BuildConfig.VERSION_CODE,
        )
        if (event != null) {
            val record = event.encode()
            it[withdrawalHistory] = it[withdrawalHistory].orEmpty() + record
            if (event.owner != null) it[withdrawalQueue] = it[withdrawalQueue].orEmpty() + record
        }
        it[voiceConsentGranted] = granted
        it[voiceConsentAt] = at
        it[voiceConsentVersion] = version
        it[speakEnabled] = granted
        it.queueConsentSync()
    }

    internal suspend fun acknowledgeWithdrawal(event: VoiceWithdrawal) {
        store.edit { it[withdrawalQueue] = it[withdrawalQueue].orEmpty() - event.encode() }
    }

    suspend fun markConsentSynced(owner: String) {
        store.edit { if (it[activeAuthId] == owner) it.remove(consentSyncPending) }
    }

    private fun clearAudit(values: MutablePreferences, owner: String) {
        for (key in listOf(withdrawalHistory, withdrawalQueue)) {
            val remaining = VoiceWithdrawal.withoutOwner(values[key].orEmpty(), owner)
            if (remaining.isEmpty()) values.remove(key) else values[key] = remaining
        }
        if (values[activeAuthId] == owner) values.remove(consentSyncPending)
    }

    internal suspend fun eraseAudit(owner: String) {
        store.edit { clearAudit(it, owner) }
    }

    private fun Preferences.voiceLedger() = GuestVoiceLedger(this[guestVoiceSaves].orEmpty(), this[guestVoicePending])

    internal suspend fun guestLedger(): GuestVoiceLedger = store.data.first().voiceLedger()

    // The repository reconciles this journal against committed Room rows under its write lock.
    internal suspend fun reserveGuestVoice(id: String) {
        store.edit { values ->
            check(values[activeAuthId] == null)
            check(GuestAccess.canCreate(GUEST_OWNER, values[guestTrialEndsAt], System.currentTimeMillis()))
            val ledger = values.voiceLedger()
            values[guestVoicePending] = requireNotNull(ledger.reserve(id, java.time.LocalDate.now()).pending)
        }
    }

    internal suspend fun writeGuestLedger(ledger: GuestVoiceLedger) {
        store.edit {
            it[guestVoiceSaves] = ledger.saved
            if (ledger.pending == null) it.remove(guestVoicePending) else it[guestVoicePending] = ledger.pending
        }
    }

    suspend fun startGuestTrialIfNeeded() {
        store.edit {
            if (it[activeAuthId] == null && it[setupComplete] == true && it[guestTrialEndsAt] == null) {
                it[guestTrialEndsAt] = GuestAccess.deadline(System.currentTimeMillis())
            }
        }
    }

    internal suspend fun isActiveGuest(deadline: Long): Boolean {
        val values = store.data.first()
        return values[activeAuthId] == null && values[guestTrialEndsAt] == deadline &&
            !GuestAccess.expired(deadline, System.currentTimeMillis())
    }

    companion object {
        const val GUEST_TRIAL_MS = GuestAccess.TRIAL_MS
        const val CURRENT_ONBOARDING_VERSION = 2
        const val CURRENT_NOTICE_VERSION = 1
        const val ITEMISED_NOTICE_VERSION = 2
        val SPEAK_VOICES = listOf("Auto", "Kore", "Zephyr", "Leda", "Aoede", "Puck", "Charon")
    }

    suspend fun setDarkMode(enabled: Boolean) {
        store.edit { it[darkMode] = enabled }
    }

    suspend fun setTimeFormatMode(mode: String) {
        require(mode in setOf("system", "12h", "24h"))
        store.edit { it[timeFormatMode] = mode }
    }

    suspend fun setSpeakVoice(style: String) {
        require(style in SPEAK_VOICES)
        store.edit { it[speakVoice] = style }
    }

    suspend fun setSpeakEnabled(enabled: Boolean) {
        store.edit { it[speakEnabled] = enabled }
    }

    suspend fun setAlertPreferences(spokenEnabled: Boolean, privateWhenLocked: Boolean) {
        store.edit {
            it[spokenAlertsEnabled] = spokenEnabled
            it[privateOnLockScreen] = privateWhenLocked
        }
    }

    suspend fun updateDisplayName(owner: String, name: String) {
        store.edit { if (it[activeAuthId] == owner) it[displayName] = name.trim() }
    }

    suspend fun setActiveProfile(userId: Long?, authId: String?, name: String? = null) {
        require((userId == null) == (authId == null) && (userId == null || userId > 0))
        if (authId != null) java.util.UUID.fromString(authId)
        store.edit {
            val previous = it[activeAuthId]
            if (previous != authId) {
                it.remove(consentSyncPending)
            }
            if (authId == null || name.isNullOrBlank()) it.remove(displayName) else it[displayName] = name.trim()
            if (userId == null || authId == null) {
                it.remove(activeUserId)
                it.remove(activeAuthId)
            } else {
                it[activeUserId] = userId
                it[activeAuthId] = authId
            }
        }
    }
}
