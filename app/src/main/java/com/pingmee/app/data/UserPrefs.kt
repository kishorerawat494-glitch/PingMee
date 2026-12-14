package com.pingmee.app.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

private val Context.pingMeePreferences by preferencesDataStore("pingmee_user_preferences")

class UserPrefs(context: Context) {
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
    )

    private val store = context.applicationContext.pingMeePreferences
    private val languageTag = stringPreferencesKey("language_tag")
    private val speakEnabled = booleanPreferencesKey("speak_enabled")
    private val spokenAlertsEnabled = booleanPreferencesKey("spoken_alerts_enabled")
    private val privateOnLockScreen = booleanPreferencesKey("private_on_lock_screen")
    private val activeUserId = longPreferencesKey("active_profile_user_id")
    private val activeAuthId = stringPreferencesKey("active_auth_id")
    private val setupComplete = booleanPreferencesKey("setup_complete")
    private val displayName = stringPreferencesKey("active_display_name")
    private val guestTrialEndsAt = longPreferencesKey("guest_trial_ends_at")
    private val darkMode = booleanPreferencesKey("appearance_dark")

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

    suspend fun completeSetup(tag: String, supportedTags: Collection<String>) {
        require(tag in supportedTags)
        store.edit {
            it[languageTag] = tag
            it[setupComplete] = true
            if (it[activeAuthId] == null && it[guestTrialEndsAt] == null) {
                it[guestTrialEndsAt] = System.currentTimeMillis() + GUEST_TRIAL_MS
            }
        }
    }

    suspend fun startGuestTrialIfNeeded() {
        store.edit {
            if (it[activeAuthId] == null && it[setupComplete] == true && it[guestTrialEndsAt] == null) {
                it[guestTrialEndsAt] = System.currentTimeMillis() + GUEST_TRIAL_MS
            }
        }
    }

    suspend fun applyGuestTrialDeadline(deadline: Long) {
        store.edit { it[guestTrialEndsAt] = minOf(it[guestTrialEndsAt] ?: deadline, deadline) }
    }

    companion object {
        const val GUEST_TRIAL_MS = 3 * 24 * 60 * 60 * 1000L
    }

    suspend fun setDarkMode(enabled: Boolean) {
        store.edit { it[darkMode] = enabled }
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
