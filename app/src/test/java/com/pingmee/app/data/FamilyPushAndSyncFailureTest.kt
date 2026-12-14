package com.pingmee.app.data

import com.pingmee.app.alarm.AlarmScheduleReceipt
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class FamilyPushAndSyncFailureTest {
    private val ownerA = "11111111-1111-4111-8111-111111111111"
    private val ownerB = "22222222-2222-4222-8222-222222222222"
    private val zone = ZoneId.of("Asia/Kolkata")
    private val taskKey = "a".repeat(64)

    private class FakeFamilyAlarmDao : FamilyAlarmDao {
        private val rows = linkedMapOf<Pair<String, String>, FamilyAlarm>()
        private val stream = MutableStateFlow<List<FamilyAlarm>>(emptyList())

        private fun publish() {
            stream.value = rows.values.sortedWith(compareBy<FamilyAlarm> { it.fireAt }.thenBy { it.id })
        }

        override fun observe(owner: String): Flow<List<FamilyAlarm>> =
            stream.map { list -> list.filter { it.owner == owner } }

        override suspend fun read(owner: String): List<FamilyAlarm> =
            rows.values.filter { it.owner == owner }

        override suspend fun find(owner: String, id: String): FamilyAlarm? =
            rows[owner to id]

        override suspend fun completions(owner: String): List<FamilyAlarm> =
            rows.values.filter { it.owner == owner && it.done }

        override suspend fun save(alarm: FamilyAlarm) {
            rows[alarm.owner to alarm.id] = alarm
            publish()
        }

        override suspend fun remove(owner: String, id: String) {
            rows.remove(owner to id)
            publish()
        }
    }

    private class RecordingCallbacks(
        var nextReceipt: AlarmScheduleReceipt = AlarmScheduleReceipt.EXACT,
    ) : FamilyAlarmCallbacks {
        val scheduled = mutableListOf<Pair<String, Long>>()
        val cancelled = mutableListOf<Pair<String, Long>>()

        override fun schedule(alarm: FamilyAlarm): AlarmScheduleReceipt {
            scheduled += alarm.id to alarm.revision
            return nextReceipt
        }

        override fun cancel(alarm: FamilyAlarm) {
            cancelled += alarm.id to alarm.revision
        }
    }

    private fun assignment(
        id: String,
        revision: Long = 1L,
        due: Instant = Instant.now().plusSeconds(3600),
        status: String = "active",
        delivery: FamilyDelivery = FamilyDelivery.SYNC_PENDING,
        direction: FamilyDirection = FamilyDirection.RECEIVED,
    ) = FamilyAssignment(
        id = id,
        title = "Take medicine",
        notes = "",
        due = due,
        timeZone = zone,
        status = status,
        revision = revision,
        direction = direction,
        delivery = delivery,
        senderName = "Asha",
        senderRelation = "mother",
        taskKey = taskKey,
    )

    @Test
    fun duplicateFcmSyncIsIdempotentAndDoesNotCancelCurrentAlarm() = runBlocking {
        val dao = FakeFamilyAlarmDao()
        val callbacks = RecordingCallbacks(AlarmScheduleReceipt.EXACT)
        val store = RoomFamilyAlarmStore(dao, { ownerA }, callbacks)
        val id = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
        val item = assignment(id, revision = 1L)

        val first = store.reconcile(ownerA, listOf(item))
        val second = store.reconcile(ownerA, listOf(item.copy(delivery = FamilyDelivery.EXACT)))

        assertEquals(listOf(FamilyAlarmResult(id, 1L, FamilyDelivery.EXACT)), first)
        assertEquals(listOf(FamilyAlarmResult(id, 1L, FamilyDelivery.EXACT)), second)
        assertTrue(callbacks.cancelled.isEmpty())
        assertEquals(1, dao.read(ownerA).size)
    }

    @Test
    fun revokedMembershipOrCancelledTaskRemovesAlarmAndCancelsPendingTrigger() = runBlocking {
        val dao = FakeFamilyAlarmDao()
        val callbacks = RecordingCallbacks()
        val store = RoomFamilyAlarmStore(dao, { ownerA }, callbacks)
        val id = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb"
        val rev1 = assignment(id, revision = 1L)
        store.reconcile(ownerA, listOf(rev1))

        // Membership/consent revocation removes the item from list_alarm_tasks (empty snapshot).
        val afterRevoke = store.reconcile(ownerA, emptyList())
        assertTrue(afterRevoke.isEmpty())
        assertNull(dao.find(ownerA, id))
        assertEquals(listOf(id to 1L), callbacks.cancelled)

        // Also verify discardObsolete removes tasks marked cancelled/done/declined or superseded.
        store.reconcile(ownerA, listOf(rev1))
        callbacks.cancelled.clear()
        store.discardObsolete(ownerA, listOf(rev1.copy(revision = 2L, status = "cancelled")))
        assertNull(dao.find(ownerA, id))
        assertEquals(listOf(id to 1L), callbacks.cancelled)
    }

    @Test
    fun staleLowerRevisionNeverOverwritesNewerAlarm() = runBlocking {
        val dao = FakeFamilyAlarmDao()
        val callbacks = RecordingCallbacks()
        val store = RoomFamilyAlarmStore(dao, { ownerA }, callbacks)
        val id = "cccccccc-cccc-4ccc-8ccc-cccccccccccc"
        store.reconcile(ownerA, listOf(assignment(id, revision = 3L)))
        callbacks.scheduled.clear()

        val stale = store.reconcile(ownerA, listOf(assignment(id, revision = 2L)))
        assertTrue(stale.isEmpty())
        assertEquals(3L, dao.find(ownerA, id)?.revision)
        assertTrue(callbacks.scheduled.isEmpty())
    }

    @Test
    fun pastDueAssignmentOnSyncIsMarkedOverdueAndNeverScheduledLate() = runBlocking {
        val dao = FakeFamilyAlarmDao()
        val callbacks = RecordingCallbacks()
        val store = RoomFamilyAlarmStore(dao, { ownerA }, callbacks)
        val id = "dddddddd-dddd-4ddd-8ddd-dddddddddddd"
        val pastDue = assignment(id, due = Instant.now().minusSeconds(300))

        val results = store.reconcile(ownerA, listOf(pastDue))

        assertEquals(listOf(FamilyAlarmResult(id, 1L, FamilyDelivery.OVERDUE)), results)
        assertTrue(callbacks.scheduled.isEmpty())
        assertTrue(dao.find(ownerA, id)?.missed == true)
    }

    @Test
    fun blockedAndInexactPermissionsMapToExplicitDeliveryReceipts() = runBlocking {
        val dao = FakeFamilyAlarmDao()
        val callbacks = RecordingCallbacks(AlarmScheduleReceipt.BLOCKED)
        val store = RoomFamilyAlarmStore(dao, { ownerA }, callbacks)
        val id = "eeeeeeee-eeee-4eee-8eee-eeeeeeeeeeee"

        val blocked = store.reconcile(ownerA, listOf(assignment(id, revision = 1L)))
        assertEquals(listOf(FamilyAlarmResult(id, 1L, FamilyDelivery.ALERTS_OFF)), blocked)

        callbacks.nextReceipt = AlarmScheduleReceipt.INEXACT
        val inexact = store.reconcile(ownerA, listOf(assignment(id, revision = 2L)))
        assertEquals(listOf(FamilyAlarmResult(id, 2L, FamilyDelivery.INEXACT)), inexact)
        assertEquals(listOf(id to 1L), callbacks.cancelled)
    }

    @Test
    fun signOutAndAccountDeletionIsolationCancelAlarmsAndRespectPendingCompletions() = runBlocking {
        val dao = FakeFamilyAlarmDao()
        val callbacks = RecordingCallbacks()
        var currentOwner: String? = ownerA
        val store = RoomFamilyAlarmStore(dao, { currentOwner }, callbacks)
        val activeId = "ffffffff-ffff-4fff-8fff-ffffffffffff"
        val doneId = "99999999-9999-4999-8999-999999999999"

        store.reconcile(ownerA, listOf(assignment(activeId), assignment(doneId)))
        dao.save(dao.find(ownerA, doneId)!!.copy(done = true))

        // Sign-out keeps done=true rows for retryable cloud completion acknowledgment, removes active rows.
        store.clear(ownerA, keepPendingCompletions = true)
        assertNull(dao.find(ownerA, activeId))
        assertEquals(1, store.pendingCompletions(ownerA).size)
        assertEquals(listOf(activeId to 1L), callbacks.cancelled)

        // Switching to ownerB blocks ownerA reconciliation and hides ownerA pending completions.
        currentOwner = ownerB
        assertTrue(store.pendingCompletions(ownerA).isEmpty())
        assertThrows(IllegalStateException::class.java) {
            runBlocking { store.reconcile(ownerA, emptyList()) }
        }

        // Account purge wipes even pending completions.
        store.clear(ownerA, keepPendingCompletions = false)
        assertTrue(dao.read(ownerA).isEmpty())
    }

    @Test
    fun overdueAndWrongOwnerFireRejectsWithoutShowingAlert() = runBlocking {
        val dao = FakeFamilyAlarmDao()
        val callbacks = RecordingCallbacks()
        var currentOwner: String? = ownerA
        val store = RoomFamilyAlarmStore(dao, { currentOwner }, callbacks)
        val id = "12121212-1212-4121-8121-121212121212"
        val now = System.currentTimeMillis()
        dao.save(
            FamilyAlarm(
                owner = ownerA,
                id = id,
                revision = 1L,
                title = "Missed check",
                notes = "",
                dueAt = now - 90_000L,
                zone = zone.id,
                senderName = "Asha",
                senderRelation = "mother",
                fireAt = now - 90_000L,
                taskKey = taskKey,
            ),
        )

        var shown = false
        assertFalse(store.fire(ownerA, id, 1L, now - 90_000L) { shown = true; true })
        assertFalse(shown)
        assertTrue(dao.find(ownerA, id)?.missed == true)

        currentOwner = ownerB
        assertFalse(store.hasActiveAlert(ownerA, id, 1L, now - 90_000L))
    }
}
