package com.pingmee.app.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringSetPreferencesKey
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class GuestAccessTest {
    private class Store : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
            transform(data.value).also { data.value = it }
    }

    private fun id() = UUID.randomUUID().toString()

    @Test fun manualSetupWritesOneVersionedConsentWithoutEnablingMicOrFinishingSetup() = runBlocking {
        val store = Store()
        val prefs = UserPrefs(store)
        val before = prefs.settings.first()
        assertFalse(before.termsAccepted)
        assertFalse(before.ageConfirmed18Plus)
        assertFalse(before.voiceConsentGranted)
        prefs.recordSetupConsent(enableVoice = false)
        val after = prefs.settings.first()
        assertTrue(after.termsAccepted)
        assertTrue(after.ageConfirmed18Plus)
        assertFalse(after.voiceConsentGranted)
        assertFalse(after.speakEnabled)
        assertFalse(after.setupComplete)
        assertFalse(after.notificationsReviewed)
        assertFalse(after.exactAlarmsReviewed)
        assertNotNull(after.termsAcceptedAt)
        assertEquals(after.termsAcceptedAt, after.voiceConsentAt)
        assertEquals(UserPrefs.ITEMISED_NOTICE_VERSION, after.termsNoticeVersion)
        assertEquals(UserPrefs.ITEMISED_NOTICE_VERSION, after.voiceNoticeVersion)
        assertTrue(after.pendingWithdrawals.isEmpty())
    }

    @Test fun defaultTimeFormatIs12hAndVoiceOptInPersistsItemisedNoticeVersion() = runBlocking {
        val prefs = UserPrefs(Store())
        val initial = prefs.settings.first()
        assertEquals("12h", initial.timeFormatMode)
        prefs.setVoiceConsent(true, UserPrefs.ITEMISED_NOTICE_VERSION)
        val updated = prefs.settings.first()
        assertTrue(updated.voiceConsentGranted)
        assertEquals(UserPrefs.ITEMISED_NOTICE_VERSION, updated.voiceNoticeVersion)
    }


    @Test fun dailyCapAtLocalMidnightSurvivesReopeningPreferences() = runBlocking {
        val store = Store()
        val prefs = UserPrefs(store)
        val before = Instant.parse("2026-12-20T18:29:59Z").atZone(ZoneId.of("Asia/Kolkata"))
        val day = before.toLocalDate()
        repeat(5) {
            val pending = prefs.guestLedger().reserve(id(), day)
            prefs.writeGuestLedger(pending.reconcile { true })
        }
        val ledger = UserPrefs(store).guestLedger()
        assertTrue(ledger.full(day))
        assertThrows(GuestVoiceLimit::class.java) { ledger.reserve(id(), day) }
        val tomorrow = before.plusSeconds(1).toLocalDate()
        assertFalse(ledger.full(tomorrow))
        assertTrue(ledger.reserve(id(), tomorrow).reconcile { true }.full(day))
    }

    @Test fun recoverOnlyCommittedRoomRowsAndBlockDeletedMutationReplay() = runBlocking {
        val store = Store()
        val day = LocalDate.of(2026, 12, 20)
        val item = id()
        UserPrefs(store).writeGuestLedger(GuestVoiceLedger(emptySet()).reserve(item, day))
        val pending = UserPrefs(store).guestLedger()
        assertTrue(pending.reconcile { false }.saved.isEmpty())
        val recovered = pending.reconcile { it == item }
        assertEquals(1, recovered.saved.size)
        assertEquals(recovered, recovered.reconcile { error("already settled") })
        assertThrows(IllegalStateException::class.java) { recovered.reserve(item, day.plusDays(1)) }
        Unit
    }

    @Test fun elapsedDeadlineAcrossTimeZonesAndDaylightSaving() {
        val activation = Instant.parse("2026-03-07T16:00:00Z")
        val end = GuestAccess.deadline(activation.toEpochMilli())
        for (zone in listOf("America/New_York", "Asia/Kolkata", "Pacific/Auckland")) {
            val at = activation.atZone(ZoneId.of(zone)).plusHours(72).toInstant().toEpochMilli()
            assertEquals(end, at)
            assertTrue(GuestAccess.canCreate(GUEST_OWNER, end, at - 1))
            assertFalse(GuestAccess.canCreate(GUEST_OWNER, end, at))
            assertTrue(GuestAccess.expired(end, at + 1))
            assertTrue(GuestAccess.canCreate("account", end, at))
        }
    }

    @Test fun signOutPreservesGuestHistoryAndOriginalDeadline() = runBlocking {
        val store = Store()
        val prefs = UserPrefs(store)
        val history = stringSetPreferencesKey("voice_withdrawals")
        prefs.completeSetup("en", listOf("en"))
        prefs.startGuestTrialIfNeeded()
        val end = prefs.settings.first().guestTrialEndsAt
        prefs.setVoiceConsent(true)
        prefs.setVoiceConsent(false)
        val guestRecords = store.data.value[history]
        assertEquals(1, guestRecords?.size)
        prefs.setActiveProfile(1, id())
        prefs.setVoiceConsent(true)
        prefs.setVoiceConsent(false)
        assertEquals(1, prefs.settings.first().pendingWithdrawals.size)
        assertEquals(2, store.data.value[history]?.size)
        prefs.setActiveProfile(null, null)
        prefs.startGuestTrialIfNeeded()
        assertEquals(end, prefs.settings.first().guestTrialEndsAt)
        // Normal sign-out preserves both Guest history and the departed owner's unacknowledged withdrawal audit.
        assertEquals(2, store.data.value[history]?.size)
        assertTrue(store.data.value[history].orEmpty().containsAll(guestRecords.orEmpty()))
        assertTrue(prefs.settings.first().pendingWithdrawals.isEmpty())
        assertFalse(prefs.settings.first().consentSyncPending)
        prefs.setActiveProfile(2, id())
        assertTrue(prefs.settings.first().pendingWithdrawals.isEmpty())
    }

    @Test fun deletionAndLateAcknowledgementCannotClearAnotherOwnersFlag() = runBlocking {
        val prefs = UserPrefs(Store())
        val current = id()
        val deleted = id()
        prefs.setActiveProfile(1, current)
        prefs.setVoiceConsent(true)
        prefs.setVoiceConsent(false)
        prefs.eraseAudit(deleted)
        prefs.markConsentSynced(deleted)
        assertTrue(prefs.settings.first().consentSyncPending)
        assertEquals(1, prefs.settings.first().pendingWithdrawals.size)
        prefs.eraseAudit(current)
        assertTrue(prefs.settings.first().pendingWithdrawals.isEmpty())
        assertFalse(prefs.settings.first().consentSyncPending)
    }

    @Test fun voiceChoiceIsValidatedPersistedAndDoesNotGrantConsent() = runBlocking {
        val store = Store()
        val prefs = UserPrefs(store)
        assertEquals("Auto", prefs.settings.first().speakVoice)
        UserPrefs.SPEAK_VOICES.forEach { style ->
            prefs.setSpeakVoice(style)
            assertEquals(style, UserPrefs(store).settings.first().speakVoice)
        }
        val bad = runCatching { prefs.setSpeakVoice("unknown") }
        assertTrue(bad.isFailure)
        assertEquals("Charon", prefs.settings.first().speakVoice)
        assertFalse(prefs.settings.first().voiceConsentGranted)
    }
}
