package com.pingmee.app.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import java.io.IOException
import java.time.ZoneOffset
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreReliabilityTest {
    private class MemoryStore : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
            transform(data.value).also { data.value = it }
    }

    @Test fun signOutPreservesUnacknowledgedWithdrawalAudit() = runBlocking {
        val prefs = UserPrefs(MemoryStore())
        val owner = "11111111-1111-4111-8111-111111111111"
        prefs.setActiveProfile(10L, owner, "Alice")
        prefs.setVoiceConsent(true)
        prefs.setVoiceConsent(false)
        assertTrue(prefs.settings.first().pendingWithdrawals.isNotEmpty())

        prefs.setActiveProfile(null, null)
        assertFalse(prefs.settings.first().consentSyncPending)
        assertTrue(prefs.settings.first().pendingWithdrawals.isEmpty())

        prefs.setActiveProfile(10L, owner, "Alice")
        assertEquals(1, prefs.settings.first().pendingWithdrawals.size)

        prefs.eraseAudit(owner)
        assertTrue(prefs.settings.first().pendingWithdrawals.isEmpty())
    }

    @Test fun transientErrorsDoNotClearVerifiedGate() {
        assertFalse(AuthManager.shouldClearVerifiedGate(IOException("offline")))
        assertFalse(AuthManager.shouldClearVerifiedGate(SupabaseHttpException(503)))
        assertFalse(AuthManager.shouldClearVerifiedGate(SupabaseHttpException(429)))
        assertTrue(AuthManager.shouldClearVerifiedGate(SupabaseHttpException(400)))
        assertTrue(AuthManager.shouldClearVerifiedGate(SupabaseHttpException(401)))
        assertTrue(AuthManager.shouldClearVerifiedGate(SupabaseHttpException(403)))
    }

    @Test fun wallClockCalculatorGuardsBadRepeatAndBoundsAdvance() {
        val anchor = 1_735_689_600_000L // 2025-01-01T00:00:00Z
        assertNull(WallClockCalculator.nextOrNull(anchor, "UnknownRule", ZoneOffset.UTC.id, anchor))
        assertEquals(-1L, WallClockCalculator.next(anchor, "UnknownRule", ZoneOffset.UTC.id, anchor))
        val clamped = WallClockCalculator.eventAlert(anchor, 9999, ZoneOffset.UTC.id, anchor, annual = false)
        val expected = WallClockCalculator.eventAlert(anchor, WallClockCalculator.MAX_ADVANCE_DAYS, ZoneOffset.UTC.id, anchor, annual = false)
        assertEquals(expected, clamped)
    }

    @Test fun truncateCodePointsDoesNotSplitEmojiSurrogatePairs() {
        val emoji = "\uD83D\uDE00" // 😀
        assertEquals(emoji, SupabaseRpc.truncateCodePoints(emoji + emoji, 1))
        assertEquals("a$emoji", SupabaseRpc.truncateCodePoints("a${emoji}b", 2))
        assertEquals("", SupabaseRpc.truncateCodePoints(emoji, 0))
    }

    @Test fun duplicateGuardPreservesDifferentTasksOwnersAndOccurrences() {
        val first = Reminder(
            "first", "Drink  Water", 1_800_000_000_000L, 1_800_000_000_000L,
            "Asia/Kolkata", "Health", "Normal", "Once", "", "Drink water", "en",
            owner = "owner-a",
        )
        val same = first.copy(id = "second", title = "  DRINK WATER ")
        assertTrue(isDuplicateReminder(first, same))
        assertFalse(isDuplicateReminder(first, same.copy(id = first.id)))
        assertFalse(isDuplicateReminder(first, same.copy(owner = "owner-b")))
        assertFalse(isDuplicateReminder(first, same.copy(title = "Take medicine")))
        assertFalse(isDuplicateReminder(first, same.copy(category = "Other")))
        assertFalse(isDuplicateReminder(first, same.copy(dueAt = first.dueAt + 60_000)))
        assertFalse(isDuplicateReminder(first, same.copy(notes = "Different task context")))
        assertFalse(isDuplicateReminder(first, same.copy(priority = "High")))
        assertFalse(isDuplicateReminder(first, same.copy(repeatRule = "Daily")))
        assertFalse(isDuplicateReminder(first.copy(done = true), same))
        assertFalse(isDuplicateReminder(first.copy(notified = true), same))
        assertFalse(isDuplicateReminder(first.copy(missed = true), same))
        val recurring = first.copy(repeatRule = "Daily")
        assertFalse(isDuplicateReminder(recurring, same.copy(repeatRule = "Daily", anchorAt = first.anchorAt - 86_400_000)))
    }

    @Test fun sanitizeAnnouncementTextAndLanguageTag() {
        assertEquals("Drink water", sanitizeAnnouncementText("Drink\u0000 water\n"))
        assertEquals(240, sanitizeAnnouncementText("a".repeat(300)).length)
        assertEquals("en", sanitizeLanguageTag("invalid language tag!", "en"))
        assertEquals("hi-IN", sanitizeLanguageTag(" hi-IN ", "en"))
    }
}
