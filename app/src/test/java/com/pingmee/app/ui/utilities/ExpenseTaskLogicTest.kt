package com.pingmee.app.ui.utilities

import com.pingmee.app.data.Reminder
import com.pingmee.app.data.SupabaseHttpException
import com.pingmee.app.data.SupabaseRpc
import java.io.IOException
import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ExpenseTaskLogicTest {
    @Test fun recognizesRupeesAndGroupedAmountsInTitleOrNotes() {
        assertEquals(1850.0, extractExpenseCandidate(reminder("x", "Pay \u20b91850"))?.amount)
        assertEquals(500.0, extractExpenseCandidate(reminder("x", "Power", notes = "Rs 500"))?.amount)
        assertEquals(1200.0, extractExpenseCandidate(reminder("x", "Budget 1,200"))?.amount)
        assertEquals(123456.50, extractExpenseCandidate(reminder("x", "INR 1,23,456.50"))?.amount)
        assertEquals(500.0, extractExpenseCandidate(reminder("x", "Pay \u20b9\u096b\u0966\u0966"))?.amount)
        assertEquals(49.5, extractExpenseCandidate(reminder("usd1", "Coffee $49.50"), currencyCode = "USD")?.amount)
        assertEquals(120.0, extractExpenseCandidate(reminder("usd2", "Subscription USD 120"), currencyCode = "USD")?.amount)
        assertEquals(75.0, extractExpenseCandidate(reminder("eur1", "Train €75"), currencyCode = "EUR")?.amount)
        assertEquals(30.0, extractExpenseCandidate(reminder("gbp1", "Lunch £30"), currencyCode = "GBP")?.amount)
    }

    @Test fun avoidsGuessingAnAmountFromAnAppointmentOrAnUnpricedBill() {
        assertNull(extractExpenseCandidate(reminder("meeting", "Appointment at 12:30")))
        assertNull(extractExpenseCandidate(reminder("bad", "Pay Rs 0")))
        assertNull(extractExpenseCandidate(reminder("bad", "Pay Rs 1,20")))
        assertNull(extractExpenseCandidate(reminder("birthday", "Birthday 1,200", category = "Birthday")))
        assertNull(extractExpenseCandidate(reminder("read", "Read 1,000 pages")))
        assertNull(extractExpenseCandidate(reminder("walk", "Walk 10,000 steps")))
        assertNull(extractExpenseCandidate(reminder("drive", "Drive 1,500 km")))
        val bill = extractExpenseCandidate(reminder("bill", "Electricity bill due Friday", category = "Bills"))
        assertEquals("Bills", bill?.category)
        assertNull(bill?.amount)
    }

    @Test fun duplicateSourceIsBlockedAcrossMonthsButEditingKeepsIdentity() {
        val original = ExpenseRecord("e1", 20.0, "Electricity", "Bills", "2026-11-08", "linked")
        val stored = listOf(original)
        val newMonthDuplicate = original.copy(id = "e2", dateIso = "2026-12-01")
        assertSame(stored, upsertExpense(stored, newMonthDuplicate))
        val edited = original.copy(amount = 100.0)
        assertEquals(listOf(edited), upsertExpense(stored, edited))
        assertEquals(2, upsertExpense(stored, newMonthDuplicate.copy(sourceReminderId = null)).size)
        val suggestions = unloggedExpenseCandidates(
            listOf(
                reminder("linked", "Refresh bill", category = "Bills"),
                reminder("unlinked", "Groceries", category = "Groceries"),
                reminder("unlinked", "Groceries", category = "Groceries"),
                reminder("other-owner", "Other groceries", category = "Groceries", owner = "beta"),
            ),
            owner = "alpha",
            items = stored,
        )
        assertEquals(listOf("unlinked"), suggestions.map { it.sourceReminderId })
    }

    @Test fun parsesLocalizedDigitsAndDecimalsWithoutSilentlyChangingNegativeValues() {
        assertEquals(1234.50, parseExpenseAmount("1234,50", ','))
        assertEquals(123.45, parseExpenseAmount("\u0661\u0662\u0663\u066b\u0664\u0665", '\u066b'))
        assertNull(parseExpenseAmount("-250", '.'))
        assertNull(parseExpenseAmount("5.555", '.'))
        assertNull(parseExpenseAmount("1,000", '.'))
        assertNull(parseExpenseAmount("0.00", '.'))
        assertNull(parseExpenseAmount("0.004", '.'))
        assertNull(normalizeExpenseAmount(0.004))
        assertNull(normalizeExpenseAmount(Double.NaN))
        assertNull(normalizeExpenseAmount(Double.POSITIVE_INFINITY))
        assertNull(normalizeExpenseAmount(Double.NEGATIVE_INFINITY))
        assertNull(normalizeExpenseAmount(1_000_000_000_000.0))
        assertEquals(12.35, normalizeExpenseAmount(12.345) ?: 0.0, 0.001)
        assertEquals(999_999_999_999.99, normalizeExpenseAmount(999_999_999_999.99) ?: 0.0, 0.001)
    }

    @Test fun boundStoredExpensesCapsToLatest500WithDeterministicTieBreakerAndRetainsDirtyUpserts() {
        val base = LocalDate.of(2025, 1, 1)
        val raw = (0 until 540).map { idx ->
            ExpenseRecord("id-$idx", idx + 1.0, "Item $idx", "Other", base.plusDays(idx.toLong()).toString())
        }
        val bounded = boundStoredExpenses(raw)
        assertEquals(MAX_STORED_EXPENSES, bounded.size)
        assertEquals("id-539", bounded.first().id)
        assertEquals("id-40", bounded.last().id)

        // Same-date tie-breaker orders deterministically by id descending.
        val tied = listOf(
            ExpenseRecord("id-a", 10.0, "A", "Other", "2026-12-20"),
            ExpenseRecord("id-c", 30.0, "C", "Other", "2026-12-20"),
            ExpenseRecord("id-b", 20.0, "B", "Other", "2026-12-20"),
        )
        assertEquals(listOf("id-c", "id-b", "id-a"), boundStoredExpenses(tied).map { it.id })

        // Old dirty record must NOT be evicted past the 500-record cache cap.
        val withDirty = boundStoredExpenses(raw, protectedIds = setOf("id-0"))
        assertEquals(MAX_STORED_EXPENSES, withDirty.size)
        assertTrue(withDirty.any { it.id == "id-0" })

        val cloudRows = raw.takeLast(500).map {
            SupabaseRpc.ExpenseCloudItem(it.id, it.amount, it.note, it.category, "INR", it.dateIso, null)
        }
        val merged = mergeExpensesFromCloud(
            local = listOf(raw.first()),
            cloud = cloudRows,
            pending = PendingExpenseSync(upserts = mapOf("id-0" to "mut-dirty")),
            boundToCacheLimit = true,
        )
        assertTrue(merged.any { it.id == "id-0" })
    }

    @Test fun last30DaysFilterIncludesBoundaryDatesAndExcludesOutOfRangeOrMalformed() {
        val today = LocalDate.of(2026, 12, 21)
        val entries = listOf(
            ExpenseRecord("today", 10.0, "A", "Food", today.toString()),
            ExpenseRecord("day29", 20.0, "B", "Food", today.minusDays(29).toString()),
            ExpenseRecord("day30", 30.0, "C", "Food", today.minusDays(30).toString()),
            ExpenseRecord("future", 40.0, "D", "Food", today.plusDays(1).toString()),
            ExpenseRecord("bad", 50.0, "E", "Food", "not-a-date"),
        )
        assertEquals(listOf("today", "day29"), filterLast30Days(entries, today).map { it.id })
    }

    @Test fun currencyFormattingDefaultsToInrAndHonorsSelectedCurrency() {
        assertEquals("INR", normalizeExpenseCurrency(null))
        assertEquals("INR", normalizeExpenseCurrency("INVALID"))
        assertEquals("USD", normalizeExpenseCurrency("usd"))
        val inr = formatExpenseCurrency(1250.5, "INR", Locale.forLanguageTag("en-IN"))
        val usd = formatExpenseCurrency(1250.5, "USD", Locale.US)
        assertTrue(inr.contains("₹") || inr.contains("INR"))
        assertTrue(usd.contains("$"))
        assertTrue(usd.contains("1,250.5"))
    }

    @Test fun pendingExpenseQueueResolvesUpsertAndDeleteTransitions() {
        val afterUpsert = queueExpenseUpsert(PendingExpenseSync(), "id-1", "mut-1")
        assertEquals(mapOf("id-1" to "mut-1"), afterUpsert.upserts)
        val afterDelete = queueExpenseDelete(afterUpsert, "id-1", "mut-2")
        assertTrue(afterDelete.upserts.isEmpty())
        assertEquals(mapOf("id-1" to "mut-2"), afterDelete.deletes)
        val restored = queueExpenseUpsert(afterDelete, "id-1", "mut-3")
        assertEquals(mapOf("id-1" to "mut-3"), restored.upserts)
        assertTrue(restored.deletes.isEmpty())
    }

    @Test fun mergeExpensesFromCloudKeepsLocalPendingEditsDeletesAndArchiveSeparate() {
        val local = listOf(
            ExpenseRecord("keep-local-edit", 99.0, "Local edit", "Food", "2026-12-20"),
            ExpenseRecord("linked-local", 50.0, "Bill", "Bills", "2026-12-19", sourceReminderId = "rem-1"),
        )
        val cloud = listOf(
            SupabaseRpc.ExpenseCloudItem("keep-local-edit", 10.0, "Stale cloud", "Food", "INR", "2026-12-20", null),
            SupabaseRpc.ExpenseCloudItem("deleted-local", 20.0, "Deleted", "Food", "INR", "2026-12-18", null),
            SupabaseRpc.ExpenseCloudItem("dup-source", 75.0, "Dup", "Bills", "INR", "2026-12-17", "rem-1"),
            SupabaseRpc.ExpenseCloudItem("new-cloud", 30.0, "Cloud item", "Food", "INR", "2026-12-21", null),
        )
        val pending = PendingExpenseSync(
            upserts = mapOf("keep-local-edit" to "m1"),
            deletes = mapOf("deleted-local" to "m2"),
        )
        val merged = mergeExpensesFromCloud(local, cloud, pending)
        assertEquals(listOf("new-cloud", "keep-local-edit", "linked-local"), merged.map { it.id })
        assertEquals(99.0, merged.first { it.id == "keep-local-edit" }.amount, 0.001)
    }

    @Test fun syncExpensesWindowTreats404AndPgrst202AsSilentUnavailableAndPreservesFailedMutations() = runBlocking {
        assertTrue(isExpensesEndpointMissing(SupabaseHttpException(404, null)))
        assertTrue(isExpensesEndpointMissing(SupabaseHttpException(404, "PGRST202")))
        assertTrue(isExpensesEndpointMissing(SupabaseHttpException(400, "PGRST202")))
        assertFalse(isExpensesEndpointMissing(SupabaseHttpException(500, null)))
        assertFalse(isExpensesEndpointMissing(IOException("offline")))

        val item = ExpenseRecord("e-1", 40.0, "Tea", "Food", "2026-12-21")
        val pending = PendingExpenseSync(
            upserts = mapOf("e-1" to "mut-1"),
            deletes = mapOf("e-2" to "mut-2"),
            prefsMutationId = "prefs-1",
        )

        var calls = 0
        val unavailableGateway = object : ExpenseCloudGateway {
            override suspend fun read(fromDateIso: String, toDateIso: String, limit: Int): ExpenseCloudOutcome<SupabaseRpc.ExpenseCloudSnapshot> {
                calls++; return ExpenseCloudOutcome.Unavailable
            }
            override suspend fun upsert(record: ExpenseRecord, currencyCode: String, mutationId: String): ExpenseCloudOutcome<Unit> {
                calls++; return ExpenseCloudOutcome.Unavailable
            }
            override suspend fun delete(id: String, mutationId: String): ExpenseCloudOutcome<Unit> {
                calls++; return ExpenseCloudOutcome.Unavailable
            }
            override suspend fun savePrefs(currencyCode: String, monthlyBudget: Double): ExpenseCloudOutcome<Unit> {
                calls++; return ExpenseCloudOutcome.Unavailable
            }
        }
        val missingRes = syncExpensesWindow(unavailableGateway, listOf(item), "INR", 25000.0, pending, "2026-11-22", "2026-12-21")
        assertTrue(missingRes.cloudUnavailable)
        assertEquals(1, calls) // stops immediately on first 404/PGRST202
        assertEquals(pending, missingRes.remainingPending)

        val partialGateway = object : ExpenseCloudGateway {
            override suspend fun read(fromDateIso: String, toDateIso: String, limit: Int) = ExpenseCloudOutcome.Ok(
                SupabaseRpc.ExpenseCloudSnapshot(
                    currencyCode = "USD",
                    monthlyBudget = 1200.0,
                    items = listOf(SupabaseRpc.ExpenseCloudItem("e-3", 15.0, "Bus", "Transport", "USD", "2026-12-20", null)),
                ),
            )
            override suspend fun upsert(record: ExpenseRecord, currencyCode: String, mutationId: String) = ExpenseCloudOutcome.Ok(Unit)
            override suspend fun delete(id: String, mutationId: String) = ExpenseCloudOutcome.Failed
            override suspend fun savePrefs(currencyCode: String, monthlyBudget: Double) = ExpenseCloudOutcome.Ok(Unit)
        }
        val partialRes = syncExpensesWindow(partialGateway, listOf(item), "USD", 1200.0, pending, "2026-11-22", "2026-12-21")
        assertFalse(partialRes.cloudUnavailable)
        assertFalse(partialRes.remainingPending.prefsDirty)
        assertTrue(partialRes.remainingPending.upserts.isEmpty())
        assertEquals(mapOf("e-2" to "mut-2"), partialRes.remainingPending.deletes)
        assertEquals(listOf("e-3"), partialRes.cloudItems?.map { it.id })
        assertEquals("USD", partialRes.adoptedCurrency)
        assertEquals(1200.0, partialRes.adoptedBudget ?: 0.0, 0.001)
    }

    @Test fun syncExpensesWindowPreservesLocalPrefsWhenCloudHasNoPrefsAndDropsInvalidPendingAmounts() = runBlocking {
        val invalidItem = ExpenseRecord("bad-amt", 0.004, "Tiny", "Other", "2026-12-21")
        val nanItem = ExpenseRecord("nan-amt", Double.NaN, "Bad", "Other", "2026-12-21")
        val pending = PendingExpenseSync(
            upserts = mapOf("bad-amt" to "mut-1", "nan-amt" to "mut-2"),
            prefsMutationId = null,
        )
        var upsertCalls = 0
        val noPrefsGateway = object : ExpenseCloudGateway {
            override suspend fun read(fromDateIso: String, toDateIso: String, limit: Int) = ExpenseCloudOutcome.Ok(
                SupabaseRpc.ExpenseCloudSnapshot(
                    currencyCode = null,
                    monthlyBudget = null,
                    items = emptyList(),
                ),
            )
            override suspend fun upsert(record: ExpenseRecord, currencyCode: String, mutationId: String): ExpenseCloudOutcome<Unit> {
                upsertCalls++
                return ExpenseCloudOutcome.Ok(Unit)
            }
            override suspend fun delete(id: String, mutationId: String) = ExpenseCloudOutcome.Ok(Unit)
            override suspend fun savePrefs(currencyCode: String, monthlyBudget: Double) = ExpenseCloudOutcome.Ok(Unit)
        }
        val res = syncExpensesWindow(noPrefsGateway, listOf(invalidItem, nanItem), "USD", 50000.0, pending, "2026-11-22", "2026-12-21")
        assertEquals(0, upsertCalls)
        assertTrue(res.remainingPending.upserts.isEmpty())
        assertNull(res.adoptedCurrency)
        assertNull(res.adoptedBudget)
    }

    @Test fun prefsMutationIdKeepsNewerBudgetDirtyWhenOlderSaveCompletes() {
        val snapshot = queueExpensePrefs(PendingExpenseSync(), "prefs-5000")
        val current = queueExpensePrefs(snapshot, "prefs-8000")
        val remainingFromOldSave = PendingExpenseSync(prefsMutationId = null)
        val reconciled = reconcilePendingExpenseSync(snapshot, current, remainingFromOldSave)
        assertEquals("prefs-8000", reconciled.prefsMutationId)
        assertTrue(reconciled.prefsDirty)

        // When no newer mutation raced in, the acknowledged mutation clears cleanly.
        val cleared = reconcilePendingExpenseSync(snapshot, snapshot, remainingFromOldSave)
        assertNull(cleared.prefsMutationId)
        assertFalse(cleared.prefsDirty)
    }

    @Test fun syncExpensesWindowDoesNotDropMissingPendingUpsertId() = runBlocking {
        val pending = PendingExpenseSync(upserts = mapOf("evicted-id" to "mut-1"))
        val gateway = object : ExpenseCloudGateway {
            override suspend fun read(fromDateIso: String, toDateIso: String, limit: Int) = ExpenseCloudOutcome.Ok(
                SupabaseRpc.ExpenseCloudSnapshot(null, null, emptyList()),
            )
            override suspend fun upsert(record: ExpenseRecord, currencyCode: String, mutationId: String) =
                ExpenseCloudOutcome.Ok(Unit)
            override suspend fun delete(id: String, mutationId: String) = ExpenseCloudOutcome.Ok(Unit)
            override suspend fun savePrefs(currencyCode: String, monthlyBudget: Double) = ExpenseCloudOutcome.Ok(Unit)
        }
        val res = syncExpensesWindow(gateway, emptyList(), "INR", 25000.0, pending, "2026-11-22", "2026-12-21")
        assertEquals(mapOf("evicted-id" to "mut-1"), res.remainingPending.upserts)
    }

    @Test fun currencySurvivesCloudRoundTripAndDefaultChanges() {
        val expense = ExpenseRecord("id", 10.0, "Coffee", "Food", "2026-12-31", currencyCode = "USD")
        val cloud = expense.toCloudItem("INR")
        assertEquals("USD", cloud.currencyCode)
        assertEquals(expense, cloud.toExpenseRecord())
        assertEquals("USD", extractExpenseCandidate(reminder("usd", "Pay USD 20"), "INR")?.currencyCode)
        assertEquals("INR", extractExpenseCandidate(reminder("inr", "Pay INR 20"), "USD")?.currencyCode)
        val totals = expenseTotalsByCurrency(listOf(
            expense.copy(amount = 0.1), expense.copy(id = "id2", amount = 0.2),
            expense.copy(id = "id3", amount = 100.0, currencyCode = "INR"),
        ))
        assertEquals(0, totals.getValue("USD").compareTo(java.math.BigDecimal("0.3")))
        assertEquals(0, totals.getValue("INR").compareTo(java.math.BigDecimal("100")))
    }

    @Test fun syncWindowIncludesFirstDayOf31DayMonth() {
        assertEquals(LocalDate.of(2026, 12, 1), expenseSyncWindowStart(LocalDate.of(2026, 12, 31)))
        assertEquals(LocalDate.of(2026, 11, 5), expenseSyncWindowStart(LocalDate.of(2026, 12, 5)))
    }

    private fun reminder(
        id: String,
        title: String,
        category: String = "Other",
        notes: String = "",
        owner: String = "alpha",
    ) = Reminder(
        id = id, title = title, dueAt = 1L, anchorAt = 1L, zone = "UTC",
        category = category, priority = "Normal", repeatRule = "Once", notes = notes,
        announcementText = "", languageTag = "en", owner = owner,
    )
}
