package com.pingmee.app.data

import org.junit.Assert.*
import org.junit.Test

class VoiceWithdrawalTest {
    private fun withdrawal(owner: String?, at: Long) =
        requireNotNull(VoiceWithdrawal.transition(true, false, owner, at, 3, 124))

    @Test fun onlyFallingEdgeCreatesAnEvent() {
        for (before in listOf(false, true)) for (after in listOf(false, true)) {
            assertEquals(before && !after, VoiceWithdrawal.transition(before, after, null, 100, 3, 124) != null)
        }
    }

    @Test fun guestAndOtherAccountsStayIsolated() {
        val pending = setOf(withdrawal(null, 1).encode(), withdrawal("a", 2).encode())
        assertNull(VoiceWithdrawal.next(pending, "b"))
        assertNull(VoiceWithdrawal.next(pending, ""))
    }

    @Test fun retriesPreserveIdentityAndAcknowledgementLeavesLaterWithdrawals() {
        val first = withdrawal("a", 100)
        val second = withdrawal("a", 200)
        val pending = setOf(second.encode(), first.encode())
        assertEquals(first, VoiceWithdrawal.next(pending, "a"))
        assertEquals(first, VoiceWithdrawal.next(pending.toSet(), "a"))
        assertEquals(second, VoiceWithdrawal.next(pending - first.encode(), "a"))
    }

    @Test fun distinctTransitionsInSameMillisecondSurvive() {
        assertNotEquals(withdrawal("a", 10).encode(), withdrawal("a", 10).encode())
    }

    @Test fun malformedEntriesAreSkippedWithoutWedgingValidWithdrawal() {
        val valid = withdrawal("a", 500)
        val pending = setOf(
            "VOICE_AI_WITHDRAWN|not-a-uuid|a|100|3|124",
            "VOICE_AI_WITHDRAWN|${valid.id}|a|bad-long|3|124",
            "VOICE_AI_WITHDRAWN|${valid.id}|a|100|bad-int|124",
            "VOICE_AI_WITHDRAWN|${valid.id}|a|100|3|bad-build",
            valid.encode(),
        )
        assertEquals(valid, VoiceWithdrawal.next(pending, "a"))
    }
}
