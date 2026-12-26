package com.pingmee.app.alarm

import com.pingmee.app.data.GUEST_OWNER
import com.pingmee.app.data.GuestAccess

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Deterministic unit tests for repeating alert lifecycle:
 * - Initial overdue detection (ALERT_WINDOW_MS) is separate from active repeatAlert(id, revision).
 * - Unanswered due reminders continue alerting until Snooze or Done.
 * - Done/Snooze/Edit/Delete cancel stale alarms, notifications, and TTS.
 * - Reboot recovers unanswered active alerts.
 */
class RepeatingAlertLogicTest {
    private data class ReminderState(
        val id: String,
        val revision: Long,
        val dueAt: Long,
        val repeatIntervalMs: Long = 0L,
        val notified: Boolean = false,
        val done: Boolean = false,
        val missed: Boolean = false,
    ) {
        fun nextAfter(at: Long): Long = if (repeatIntervalMs > 0L) dueAt + repeatIntervalMs else -1L
    }

    private class FakeHarness(var now: Long = 1_000_000L, var notificationsAllowed: Boolean = true) {
        val store = linkedMapOf<String, ReminderState>()
        val scheduledFires = mutableListOf<Triple<String, Long, Long>>() // id, rev, at
        val scheduledRepeats = mutableListOf<Pair<String, Long>>() // id, rev
        val shownNotifications = mutableListOf<Pair<String, Long>>() // id, rev
        val dismissedNotifications = mutableListOf<String>()
        val ttsEnqueued = mutableListOf<Pair<String, Long>>()
        val ttsCancelled = mutableListOf<Pair<String, Long>>()

        private fun clear(r: ReminderState) {
            scheduledRepeats.removeAll { it.first == r.id && it.second == r.revision }
            scheduledFires.removeAll { it.first == r.id && it.second == r.revision }
            dismissedNotifications.add(r.id)
            ttsCancelled.add(r.id to r.revision)
        }

        fun fire(id: String, revision: Long) {
            var r = store[id]?.takeIf { !it.done && !it.missed && it.revision == revision } ?: return
            if (r.notified) {
                val nextDue = r.nextAfter(r.dueAt)
                if (nextDue <= 0) return
                if (now < nextDue) return
                val next = r.copy(dueAt = nextDue, revision = r.revision + 1, notified = false)
                store[id] = next
                clear(r)
                r = next
            }
            if (now < r.dueAt) {
                scheduledFires.add(Triple(r.id, r.revision, r.dueAt))
                return
            }
            if (now - r.dueAt >= 60_000L) {
                store[id] = r.copy(missed = true)
                return
            }
            if (!notificationsAllowed) return
            shownNotifications.add(r.id to r.revision)
            val delivered = r.copy(notified = true)
            store[id] = delivered
            scheduledRepeats.add(delivered.id to delivered.revision)
            ttsEnqueued.add(delivered.id to delivered.revision)
        }

        fun repeatAlert(id: String, revision: Long) {
            val r = store[id]?.takeIf { it.revision == revision && it.notified && !it.done && !it.missed } ?: return
            val successor = r.nextAfter(r.dueAt)
            if (now < r.dueAt || (successor > 0 && now >= successor)) return
            if (!notificationsAllowed) return
            shownNotifications.add(r.id to r.revision)
            scheduledRepeats.add(r.id to r.revision)
            ttsEnqueued.add(r.id to r.revision)
        }

        fun finish(id: String, revision: Long, snooze: Boolean): Boolean {
            val r = store[id]?.takeIf { !it.done && it.revision == revision } ?: return false
            val nextAt = if (snooze) now + 600_000L else r.nextAfter(maxOf(r.dueAt, now))
            val next = r.copy(
                dueAt = if (nextAt > 0) nextAt else r.dueAt,
                revision = r.revision + 1,
                done = nextAt <= 0,
                notified = false,
                missed = false,
            )
            store[id] = next
            clear(r)
            if (!next.done) scheduledFires.add(Triple(next.id, next.revision, next.dueAt))
            return true
        }

        fun edit(id: String, newDueAt: Long) {
            val r = store[id] ?: return
            val next = r.copy(dueAt = newDueAt, revision = r.revision + 1, notified = false, missed = false)
            store[id] = next
            clear(r)
            scheduledFires.add(Triple(next.id, next.revision, next.dueAt))
        }

        fun delete(id: String) {
            val r = store.remove(id) ?: return
            clear(r)
        }

        fun rebootRestore() {
            scheduledFires.clear()
            scheduledRepeats.clear()
            store.values.filter { !it.done && !it.missed && it.notified }.forEach {
                scheduledRepeats.add(it.id to it.revision)
            }
            store.values.filter { !it.done && !it.missed && !it.notified && it.dueAt > now }.forEach {
                scheduledFires.add(Triple(it.id, it.revision, it.dueAt))
            }
        }
    }

    @Test fun guestExpiryBlocksCreationWhileExistingAlertSurvivesReboot() {
        val end = GuestAccess.deadline(1_000L)
        val h = FakeHarness(now = end - 1)
        val item = ReminderState("guest", 1L, dueAt = end + 60_000L)
        h.store[item.id] = item
        h.rebootRestore()
        val scheduled = h.scheduledFires.toList()
        h.now = end
        assertFalse(GuestAccess.canCreate(GUEST_OWNER, end, h.now))
        assertEquals(item, h.store[item.id])
        assertEquals(listOf(Triple(item.id, item.revision, item.dueAt)), scheduled)
        assertEquals(scheduled, h.scheduledFires)
        h.rebootRestore()
        assertEquals(scheduled, h.scheduledFires)
        h.now = item.dueAt
        h.fire(item.id, item.revision)
        assertEquals(listOf(item.id to item.revision), h.shownNotifications)
    }

    @Test fun spokenChannelAndFallbackRespectControls() {
        assertTrue(NotificationHelper.canUseSpokenChannel(true, true, true, true))
        assertFalse(NotificationHelper.canUseSpokenChannel(false, true, true, true))
        assertFalse(NotificationHelper.canUseSpokenChannel(true, false, true, true))
        assertFalse(NotificationHelper.canUseSpokenChannel(true, true, false, true))
        assertFalse(NotificationHelper.canUseSpokenChannel(true, true, true, false))
        assertTrue(NotificationHelper.shouldFallback(true, true, true))
        assertFalse(NotificationHelper.shouldFallback(false, true, true))
        assertFalse(NotificationHelper.shouldFallback(true, false, true))
        assertFalse(NotificationHelper.shouldFallback(true, true, false))
    }

    @Test fun lockedPrivateSpeechUsesOnlyLocalizedGenericText() {
        val generic = "रिमाइंडर का समय हो गया है"
        val details = "Example: take medicine"
        assertEquals(generic, TtsEngine.resolveAlarmSpeechText(TtsEngine.privateAlarmSpeech(true, true), details, generic))
        assertEquals(details, TtsEngine.resolveAlarmSpeechText(TtsEngine.privateAlarmSpeech(true, false), details, generic))
        assertEquals(details, TtsEngine.resolveAlarmSpeechText(TtsEngine.privateAlarmSpeech(false, true), details, generic))
    }

    @Test fun parsesAnnouncementToneAndPausesWithoutRawBrackets() {
        assertEquals(AnnouncementScript("urgent", listOf("Call now", "Then send email")),
            parseAnnouncement("  [URGENT] Call now [pause] [pause] Then send email [ignored]"))
        assertEquals(AnnouncementScript(null, listOf("Take medicine")),
            parseAnnouncement("[unknown] Take medicine [malformed"))
        assertEquals(AnnouncementScript(null, emptyList()), parseAnnouncement("[unknown] [pause] [firm"))
        assertEquals("Call now", stripSpeechTags("[calm] Call now [pause]"))
        assertEquals("Call Mom now", stripSpeechTags("Call [firm]  Mom\t[unknown]    now"))
        assertEquals("Call [firm]  Mom\t[unknown]    now",
            announcementForEditorSave("Call [firm]  Mom\t[unknown]    now", "Call", "Call Mom now", "Call"))
        assertEquals("[calm] Call now [pause]", announcementForEditorSave("[calm] Call now [pause]", "Call", "Call now", "New title"))
        assertEquals("Call later", announcementForEditorSave("[calm] Call now", "Call", "Call later", "Call"))
        assertEquals("New title", announcementForEditorSave("Old title", "Old title", "", "New title"))
    }

    @Test fun announcementProfilesApplyToneBeforePriorityAndCategory() {
        assertEquals(AnnouncementProfile(0.85f, 0.96f, 1), announcementProfile("calm", "Work", "High", false))
        assertEquals(AnnouncementProfile(0.93f, 1.03f, 2), announcementProfile("urgent", null, null, false))
        assertEquals(AnnouncementProfile(0.90f, 1.05f, 1), announcementProfile("happy", null, null, false))
        assertEquals(AnnouncementProfile(0.90f, 0.98f, 1), announcementProfile("firm", null, null, false))
        assertEquals(AnnouncementProfile(0.92f, 1.02f, 2), announcementProfile(null, "Health", "High", false))
        assertEquals(AnnouncementProfile(0.85f, 0.97f, 1), announcementProfile(null, "Health", null, false))
        assertEquals(AnnouncementProfile(0.93f, 1.04f, 1), announcementProfile(null, "Fitness", "Normal", false))
        assertEquals(AnnouncementProfile(0.86f, 1.03f, 1), announcementProfile(null, "Birthday", "Normal", false))
        assertEquals(AnnouncementProfile(0.90f, 0.98f, 1), announcementProfile(null, "Bills", "Normal", false))
        assertEquals(AnnouncementProfile(0.88f, 0.98f, 1), announcementProfile("urgent", "Health", "High", true))
        assertEquals(AnnouncementProfile(0.88f, 0.98f, 1), announcementProfile(null, null, null, false))
    }

    @Test fun announcementQueueCompletesOnlyOnFinalSegment() {
        val steps = planAlarmSpeechSteps("attempt", listOf("First", "Second"), 2)
        assertEquals(listOf(350L, 400L, 1200L, 400L), steps.filter { it.text == null }.map { it.silenceMs })
        assertEquals(listOf("First", "Second", "First", "Second"), steps.mapNotNull { it.text })
        assertEquals("attempt", steps.last().id)
        assertEquals(1, steps.count { it.id == "attempt" })
        assertEquals(steps.size, steps.map { it.id }.distinct().size)
        assertTrue(planAlarmSpeechSteps("attempt", emptyList(), 2).isEmpty())
    }

    @Test fun privateSpeechAndVoiceRanking() {
        val hi = java.util.Locale.forLanguageTag("hi-IN")
        val english = java.util.Locale.forLanguageTag("en-IN")
        assertTrue(TtsEngine.privateAlarmSpeech(true, true))
        assertFalse(TtsEngine.privateAlarmSpeech(true, false))
        assertFalse(TtsEngine.privateAlarmSpeech(false, true))
        assertTrue(TtsEngine.voiceEligible(hi, hi, false, false, true))
        assertFalse(TtsEngine.voiceEligible(hi, hi, false, true, true))
        assertTrue(TtsEngine.voiceEligible(hi, hi, true, true, true))
        assertFalse(TtsEngine.voiceEligible(hi, english, true, true, true))
        assertFalse(TtsEngine.voiceEligible(hi, hi, true, true, false))
        assertTrue(TtsEngine.compareVoiceRank(hi, true, hi, false, 200, 100,
            java.util.Locale.forLanguageTag("hi"), true, 400, 10) > 0)
        assertTrue(TtsEngine.compareVoiceRank(hi, true, hi, true, 200, 100, hi, false, 400, 10) > 0)
        assertTrue(TtsEngine.compareVoiceRank(hi, false, hi, false, 400, 100, hi, false, 200, 10) > 0)
        assertTrue(TtsEngine.compareVoiceRank(hi, false, hi, false, 400, 10, hi, false, 400, 100) > 0)
    }

    @Test fun initialDelivery() {
        val h = FakeHarness(now = 1_000_000L)
        h.store["r1"] = ReminderState("r1", 1L, dueAt = 1_000_000L)
        h.fire("r1", 1L)
        assertTrue(h.store["r1"]!!.notified)
        assertEquals(listOf("r1" to 1L), h.shownNotifications)
        assertEquals(listOf("r1" to 1L), h.scheduledRepeats)
        assertEquals(listOf("r1" to 1L), h.ttsEnqueued)
    }

    @Test fun repeatAfter60s() {
        val h = FakeHarness(now = 1_000_000L)
        h.store["r1"] = ReminderState("r1", 1L, dueAt = 1_000_000L)
        h.fire("r1", 1L)
        h.now += 60_000L
        h.repeatAlert("r1", 1L)
        assertFalse(h.store["r1"]!!.missed)
        assertEquals(2, h.shownNotifications.size)
        assertEquals(2, h.scheduledRepeats.size)
        assertEquals(2, h.ttsEnqueued.size)
    }

    @Test fun repeatAfter120s() {
        val h = FakeHarness(now = 1_000_000L)
        h.store["r1"] = ReminderState("r1", 1L, dueAt = 1_000_000L)
        h.fire("r1", 1L)
        h.now += 60_000L
        h.repeatAlert("r1", 1L)
        h.now += 60_000L
        h.repeatAlert("r1", 1L)
        assertFalse(h.store["r1"]!!.missed)
        assertEquals(3, h.shownNotifications.size)
    }

    @Test fun delayedRepeat() {
        val h = FakeHarness(now = 1_000_000L)
        h.store["r1"] = ReminderState("r1", 1L, dueAt = 1_000_000L)
        h.fire("r1", 1L)
        h.now += 150_000L
        h.repeatAlert("r1", 1L)
        assertFalse(h.store["r1"]!!.missed)
        assertEquals(2, h.shownNotifications.size)
    }

    @Test fun snoozeDuringActiveAlert() {
        val h = FakeHarness(now = 1_000_000L)
        h.store["r1"] = ReminderState("r1", 1L, dueAt = 1_000_000L)
        h.fire("r1", 1L)
        h.now += 30_000L
        assertTrue(h.finish("r1", 1L, snooze = true))
        val updated = h.store["r1"]!!
        assertFalse(updated.notified)
        assertEquals(2L, updated.revision)
        assertEquals(1_030_000L + 600_000L, updated.dueAt)
        assertTrue(h.scheduledRepeats.isEmpty())
        assertTrue(h.ttsCancelled.contains("r1" to 1L))
        assertEquals(listOf(Triple("r1", 2L, 1_630_000L)), h.scheduledFires)
    }

    @Test fun doneDuringActiveAlert() {
        val h = FakeHarness(now = 1_000_000L)
        h.store["r1"] = ReminderState("r1", 1L, dueAt = 1_000_000L)
        h.fire("r1", 1L)
        assertTrue(h.finish("r1", 1L, snooze = false))
        assertTrue(h.store["r1"]!!.done)
        assertTrue(h.scheduledRepeats.isEmpty())
        assertTrue(h.scheduledFires.isEmpty())
        assertTrue(h.ttsCancelled.contains("r1" to 1L))
    }

    @Test fun rebootDuringActiveAlert() {
        val h = FakeHarness(now = 1_000_000L)
        h.store["r1"] = ReminderState("r1", 1L, dueAt = 1_000_000L)
        h.fire("r1", 1L)
        h.now += 90_000L
        h.rebootRestore()
        assertEquals(listOf("r1" to 1L), h.scheduledRepeats)
    }

    @Test fun editingRingingReminder() {
        val h = FakeHarness(now = 1_000_000L)
        h.store["r1"] = ReminderState("r1", 1L, dueAt = 1_000_000L)
        h.fire("r1", 1L)
        h.edit("r1", newDueAt = 2_000_000L)
        assertTrue(h.scheduledRepeats.isEmpty())
        assertTrue(h.ttsCancelled.contains("r1" to 1L))
        assertEquals(listOf(Triple("r1", 2L, 2_000_000L)), h.scheduledFires)
    }

    @Test fun deletingRingingReminder() {
        val h = FakeHarness(now = 1_000_000L)
        h.store["r1"] = ReminderState("r1", 1L, dueAt = 1_000_000L)
        h.fire("r1", 1L)
        h.delete("r1")
        assertFalse(h.store.containsKey("r1"))
        assertTrue(h.scheduledRepeats.isEmpty())
        assertTrue(h.ttsCancelled.contains("r1" to 1L))
    }

    @Test fun upcomingRecurringOccurrence() {
        val h = FakeHarness(now = 1_000_000L)
        h.store["r1"] = ReminderState("r1", 1L, dueAt = 1_000_000L, repeatIntervalMs = 3_600_000L)
        h.fire("r1", 1L)
        h.now += 3_600_000L
        h.repeatAlert("r1", 1L)
        assertEquals(1, h.shownNotifications.size) // old occurrence stops repeating
        h.fire("r1", 1L)
        assertEquals(2L, h.store["r1"]!!.revision)
        assertEquals(2, h.shownNotifications.size)
    }

    @Test fun simultaneousReminders() {
        val h = FakeHarness(now = 1_000_000L)
        h.store["r1"] = ReminderState("r1", 1L, dueAt = 1_000_000L)
        h.store["r2"] = ReminderState("r2", 1L, dueAt = 1_000_000L)
        h.fire("r1", 1L)
        h.fire("r2", 1L)
        h.finish("r1", 1L, snooze = false)
        h.now += 60_000L
        h.repeatAlert("r1", 1L)
        h.repeatAlert("r2", 1L)
        assertEquals(listOf("r1" to 1L, "r2" to 1L, "r2" to 1L), h.shownNotifications)
    }

    @Test fun notificationPermissionDenial() {
        val h = FakeHarness(now = 1_000_000L, notificationsAllowed = false)
        h.store["r1"] = ReminderState("r1", 1L, dueAt = 1_000_000L)
        h.fire("r1", 1L)
        assertFalse(h.store["r1"]!!.notified)
        assertTrue(h.shownNotifications.isEmpty())
        assertTrue(h.scheduledRepeats.isEmpty())
        assertTrue(h.ttsEnqueued.isEmpty())
    }
}
