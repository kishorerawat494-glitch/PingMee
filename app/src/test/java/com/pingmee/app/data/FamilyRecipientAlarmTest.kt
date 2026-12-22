package com.pingmee.app.data

import com.pingmee.app.alarm.AlarmScheduleReceipt
import com.pingmee.app.alarm.NotificationHelper
import com.pingmee.app.ui.family.applyOptimisticFamilyAction
import com.pingmee.app.ui.family.isFamilyErrorStatus
import com.pingmee.app.ui.family.parseFamilyInviteRoute
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FamilyRecipientAlarmTest {
    private val owner = "ec4055f5-bad6-454b-966d-fbce7416ffc2"
    private val taskId = "1f80f2ac-3c85-45cd-a196-19f273d1de1e"
    private val task = FamilyAssignment(
        id = taskId, title = "Reminder", notes = "", due = Instant.now().plusSeconds(3_600),
        timeZone = ZoneOffset.UTC, status = "active", revision = 1,
        direction = FamilyDirection.RECEIVED, delivery = FamilyDelivery.SYNC_PENDING,
        senderName = null, senderRelation = null, taskKey = "unused-in-fake",
    )

    private class Dao : FamilyAlarmDao {
        private val values = mutableMapOf<Pair<String, String>, FamilyAlarm>()
        override fun observe(owner: String) = flowOf(emptyList<FamilyAlarm>())
        override suspend fun read(owner: String) = values.values.filter { it.owner == owner }
        override suspend fun find(owner: String, id: String) = values[owner to id]
        override suspend fun completions(owner: String) = read(owner).filter { it.done }
        override suspend fun save(alarm: FamilyAlarm) { values[alarm.owner to alarm.id] = alarm }
        override suspend fun remove(owner: String, id: String) { values.remove(owner to id) }
    }

    private class Recorder : FamilyAlarmCallbacks {
        val scheduled = mutableListOf<FamilyAlarm>()
        val cancelled = mutableListOf<FamilyAlarm>()
        override fun schedule(alarm: FamilyAlarm): AlarmScheduleReceipt {
            scheduled += alarm
            return AlarmScheduleReceipt.EXACT
        }
        override fun cancel(alarm: FamilyAlarm) { cancelled += alarm }
    }

    private val dao = Dao()
    private val recorder = Recorder()
    private val store = RoomFamilyAlarmStore(dao, { owner }, recorder)

    @Test fun pendingWithholdsAlarmAndDeliveryReceipt() = runBlocking {
        val pending = task.copy(recipientAcceptance = FamilyAcceptance.PENDING)
        assertTrue(store.reconcile(owner, listOf(pending)).isEmpty())
        store.restore { _, _ -> true }
        assertTrue(recorder.scheduled.isEmpty())
        assertNull(dao.find(owner, taskId))
    }

    @Test fun acceptedSchedulesNormalDueTimeAndKeepsOtherAssignments() = runBlocking {
        val other = task.copy(id = "661dc13f-9dd6-4589-88fb-d74102799530")
        store.reconcile(owner, listOf(other, task.copy(recipientAcceptance = FamilyAcceptance.PENDING)))
        val accepted = task.copy(recipientAcceptance = FamilyAcceptance.ACCEPTED)
        store.applyRecipientReply(owner, accepted)
        assertEquals(task.due.toEpochMilli(), recorder.scheduled.last().fireAt)
        assertEquals(taskId, recorder.scheduled.last().id)
        assertEquals(2, dao.read(owner).size)
        val receipt = store.reconcile(owner, listOf(other, accepted)).single { it.id == taskId }
        assertEquals(FamilyDelivery.EXACT, receipt.delivery)
    }

    @Test fun rejectedCancelsStoredOccurrenceAndIsNotRestored() = runBlocking {
        store.reconcile(owner, listOf(task))
        val rejected = task.copy(recipientAcceptance = FamilyAcceptance.REJECTED)
        store.applyRecipientReply(owner, rejected)
        val before = recorder.scheduled.size
        assertTrue(store.reconcile(owner, listOf(rejected)).isEmpty())
        store.restore { _, _ -> true }
        assertEquals(taskId, recorder.cancelled.single().id)
        assertEquals(before, recorder.scheduled.size)
        assertNull(dao.find(owner, taskId))
    }

    @Test fun missingEndpointAndLegacyNullRetainExistingBehavior() = runBlocking {
        for (read in listOf(FamilyAcceptanceRead.MissingEndpoint, FamilyAcceptanceRead.NoCurrentAssignment)) {
            val legacy = task.copy(recipientAcceptance = read.forRecipient(task))
            assertNull(legacy.recipientAcceptance)
            assertEquals(FamilyDelivery.EXACT, store.reconcile(owner, listOf(legacy)).single().delivery)
        }
        assertEquals(2, recorder.scheduled.size)
    }

    @Test fun unknownDoesNotCreateAlarmOrDropAnIdenticalAlreadyStoredOccurrence() = runBlocking {
        val unknown = task.copy(recipientAcceptance = FamilyAcceptance.UNVERIFIED)
        assertTrue(store.reconcile(owner, listOf(unknown)).isEmpty())
        assertTrue(recorder.scheduled.isEmpty())
        store.reconcile(owner, listOf(task.copy(recipientAcceptance = FamilyAcceptance.ACCEPTED)))
        assertTrue(store.reconcile(owner, listOf(unknown)).isEmpty())
        assertTrue(recorder.cancelled.isEmpty())
        val changed = unknown.copy(revision = 2)
        assertTrue(store.reconcile(owner, listOf(changed)).isEmpty())
        assertEquals(1, recorder.cancelled.size)
        assertNull(dao.find(owner, taskId))
    }

    @Test fun staleDueDoesNotReuseAcceptedStatusAndIneligibleRowsSkipGate() {
        val stale = FamilyAcceptanceRead.Confirmed(task.due.plusSeconds(60), FamilyAcceptance.ACCEPTED)
        assertEquals(FamilyAcceptance.UNVERIFIED, stale.forRecipient(task))
        assertTrue(task.usesRecipientAcceptance(Instant.now()))
        assertFalse(task.copy(role = FamilyRole.NOTIFY).usesRecipientAcceptance(Instant.now()))
        assertFalse(task.copy(bundleId = taskId).usesRecipientAcceptance(Instant.now()))
        assertFalse(task.copy(direction = FamilyDirection.SENT).usesRecipientAcceptance(Instant.now()))
        assertFalse(task.usesRecipientAcceptance(task.due))
    }

    @Test fun olderRejectionDoesNotCancelNewerRevision() = runBlocking {
        val newest = task.copy(revision = 2, recipientAcceptance = FamilyAcceptance.ACCEPTED)
        store.reconcile(owner, listOf(newest))
        store.applyRecipientReply(owner, task.copy(recipientAcceptance = FamilyAcceptance.REJECTED))
        assertTrue(recorder.cancelled.isEmpty())
        assertEquals(2L, dao.find(owner, taskId)?.revision)
    }

    @Test fun familyLanguageFallbackErrorStatusBundleCancelAndInviteRouteWork() {
        assertEquals("hi", NotificationHelper.resolveFamilyNotificationLanguage("hi", "en"))
        assertEquals("ta", NotificationHelper.resolveFamilyNotificationLanguage("", "ta"))
        assertEquals("", NotificationHelper.resolveFamilyNotificationLanguage("", null))

        assertTrue(isFamilyErrorStatus("declined"))
        assertTrue(isFamilyErrorStatus("rejected"))
        assertFalse(isFamilyErrorStatus("done"))
        assertFalse(isFamilyErrorStatus("cancelled"))

        val s1 = task.copy(id = "a1", direction = FamilyDirection.SENT, revision = 2L, bundleId = "b1")
        val s2 = task.copy(id = "a2", direction = FamilyDirection.SENT, revision = 5L, bundleId = "b1")
        val other = task.copy(id = "a3", direction = FamilyDirection.SENT, revision = 1L, bundleId = "b2")
        val updated = applyOptimisticFamilyAction(listOf(s1, s2, other), setOf("a1", "a2"), "cancelled")
        assertEquals("cancelled", updated[0].status)
        assertEquals(3L, updated[0].revision)
        assertEquals("cancelled", updated[1].status)
        assertEquals(6L, updated[1].revision)
        assertEquals("active", updated[2].status)
        assertEquals(1L, updated[2].revision)

        val inviteRoute = parseFamilyInviteRoute("token:ab23 cd45")
        assertTrue(inviteRoute.isInvite)
        assertEquals("AB23CD45", inviteRoute.value)
        val codeRoute = parseFamilyInviteRoute("code:ef67-gh89")
        assertFalse(codeRoute.isInvite)
        assertEquals("EF67GH89", codeRoute.value)
    }
}
