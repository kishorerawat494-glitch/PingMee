package com.pingmee.app.speak

import com.pingmee.app.data.Reminder
import com.pingmee.app.data.completedSpeakDraftReminderId
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpeakReviewSafetyTest {
    private fun reminder(id: String, title: String, owner: String = "owner", done: Boolean = false) = Reminder(
        id, title, 1L, 1L, "Asia/Kolkata", "Personal", "Normal", "Once", "", title, "en", owner = owner, done = done,
    )

    @Test fun fillerFallbackOnlyMatchesUniqueActiveOwnerRow() {
        val row = reminder("1", "Evening medicine")
        val others = listOf(reminder("2", "Evening medicine", "other"), reminder("3", "Evening medicine", done = true))
        assertEquals(row, matchSpeakTarget(listOf(row) + others, "owner", "my evening medicine reminder").reminder)
        assertEquals(SpeakReviewReason.NOT_FOUND, matchSpeakTarget(others, "owner", "evening medicine").reason)
        assertEquals(SpeakReviewReason.NOT_FOUND, matchSpeakTarget(listOf(row), "owner", "evening my medicine").reason)
    }

    @Test fun duplicateAndAmbiguousFallbackNeverSelectARow() {
        val one = reminder("1", "Walk")
        val two = reminder("2", "Morning Walk")
        assertEquals(SpeakReviewReason.MULTIPLE_MATCHES, matchSpeakTarget(listOf(one, two), "owner", "my walk task").reason)
        val duplicate = two.copy(id = "3", title = "Walk")
        assertEquals(SpeakReviewReason.MULTIPLE_MATCHES, matchSpeakTarget(listOf(one, duplicate), "owner", "Walk").reason)
        assertNull(matchSpeakTarget(listOf(one), "owner", "Wa").reminder)
        assertEquals(one, matchSpeakTarget(listOf(one, two), "owner", "Walk").reminder)
    }

    @Test fun dateReasonsDistinguishPastAndInvalidLocalTime() {
        val now = ZonedDateTime.parse("2026-12-24T14:00:00+05:30[Asia/Kolkata]")
        assertEquals(SpeakReviewReason.PAST_TIME, speakDueReason("+0", LocalTime.of(13, 0), now))
        assertEquals(SpeakReviewReason.INVALID_TIME, speakDueReason("bad date", LocalTime.of(15, 0), now))
        assertNull(speakDueReason("next_occurrence", LocalTime.of(13, 0), now))
        val ny = ZonedDateTime.parse("2026-03-07T10:00:00-05:00[America/New_York]")
        assertEquals(SpeakReviewReason.INVALID_TIME, speakDueReason("2026-03-08", LocalTime.of(2, 30), ny))
    }

    @Test fun completedDraftUsesActualStableOwnerScopedReminderId() {
        val draft = "1234"
        val id = completedSpeakDraftReminderId("owner", draft)
        assertEquals(UUID.nameUUIDFromBytes("speak-draft:owner:1234".toByteArray(Charsets.UTF_8)).toString(), id)
        assertNotEquals(draft, id)
        assertNotEquals(id, completedSpeakDraftReminderId("guest", draft))
    }
}
