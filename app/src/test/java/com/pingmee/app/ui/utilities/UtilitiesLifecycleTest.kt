package com.pingmee.app.ui.utilities

import com.pingmee.app.data.GUEST_OWNER
import org.junit.Assert.*
import org.junit.Test

class UtilitiesLifecycleTest {
    @Test fun purgeRemovesExactKeysAndPreservesOtherOwnersAndGuest() {
        val target = utilityKeysForOwner("account-a")
        val other = utilityKeysForOwner("other_account-a") + utilityKeysForOwner(GUEST_OWNER)
        val store = (target + other + "unrelated_account-a").associateWith { it }.toMutableMap()
        target.forEach { store.remove(it) }
        assertEquals(8, target.size)
        assertEquals(other + "unrelated_account-a", store.keys)
    }

    @Test fun cancelledStaleAndCompletedOccurrencesCannotDeliverAgain() {
        val running = FocusTimerState().start(100L, "run-a")
        val due = requireNotNull(running.endTimeEpochMs)
        assertNull(running.completedRun("run-a", due - 1))
        assertNull(running.completedRun("stale", due))
        assertNull(running.pause(due - 1).completedRun("run-a", due))
        val completed = requireNotNull(running.completedRun("run-a", due))
        assertNull(completed.completedRun("run-a", due))
        assertEquals(0L, completed.remainingAt(due))
    }

    @Test fun deliveryRequiresCurrentOwnerAndUnexpiredGuest() {
        assertTrue(focusOwnerCanDeliver("a", "a", null, 10))
        assertFalse(focusOwnerCanDeliver("a", "b", null, 10))
        assertFalse(focusOwnerCanDeliver("a", null, null, 10))
        assertFalse(focusOwnerCanDeliver(GUEST_OWNER, "a", null, 10))
        assertFalse(focusOwnerCanDeliver(GUEST_OWNER, null, 10, 10))
        assertTrue(focusOwnerCanDeliver(GUEST_OWNER, null, 11, 10))
    }
}
