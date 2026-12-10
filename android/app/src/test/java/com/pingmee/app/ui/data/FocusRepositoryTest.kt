package com.pingmee.app.ui.data

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class FocusRepositoryTest {
    private val clock = FocusClock("17", 65_100, 999_000)
    private val legacyHistory = """{"id":"old","category":"Study","durationMs":45000,"finishedAt":123456,"extra":"keep"}"""
    private val legacyActive = """{"id":"new","category":"Work","durationMs":60000,"remainingMs":60000,"deadline":0,"status":"running","clock":{"boot":"17","elapsed":100}}"""
    private val legacy = """{"active":$legacyActive,"history":[$legacyHistory]}"""

    @Test fun migratedSessionCompletesOnceAndKeepsOriginalHistory() {
        var raw = legacy
        var commits = 0
        val repository = FocusRepository({ raw }, { expected, next ->
            assertEquals(raw, expected)
            raw = next
            commits++
        })
        val next = repository.reconcile(clock)
        assertEquals(listOf("old", "new"), next.history.map { it.id })
        assertEquals(123456L, next.history[0].finishedAt)
        assertEquals("keep", JSONObject(raw).getJSONArray("history").getJSONObject(0).getString("extra"))
        assertNull(next.active)
        assertEquals(next, repository.reconcile(clock))
        assertEquals(1, commits)
    }

    @Test fun malformedHistoryIsNotPartiallyConsumedOrOverwritten() {
        val repository = FocusRepository({
            """{"active":null,"history":[$legacyHistory,{"id":"broken","finishedAt":3}]}"""
        }, { _, _ -> fail("A malformed snapshot must never be rewritten") })
        assertError(UtilityError.INVALID) { repository.reconcile(clock) }
    }

    @Test fun rejectsRevokedLeaseAndCompareAndSetFailureWithoutReturningSavedResult() {
        for (error in listOf(UtilityError.ACCOUNT, UtilityError.CONFLICT)) {
            val repository = FocusRepository({ legacy }, { _, _ -> throw UtilityException(error) })
            assertError(error) { repository.reconcile(clock) }
        }
    }

    @Test fun staleActionCannotResetAnotherSession() {
        val repository = FocusRepository({ legacy }, { _, _ -> fail("No write allowed") })
        assertError(UtilityError.CONFLICT) { repository.change(null, FocusAction.RESET, clock, 25, "Work") }
    }

    private fun assertError(kind: UtilityError, block: () -> Unit) {
        try {
            block()
            fail("Expected " + kind)
        } catch (e: UtilityException) {
            assertEquals(kind, e.kind)
        }
    }
}
