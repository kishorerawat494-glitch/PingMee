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
