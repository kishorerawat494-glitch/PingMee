package com.pingmee.app.ui.utilities

import android.content.Context
import kotlinx.coroutines.withContext

/** Exact keys only: never match an arbitrary owner suffix or clear the whole store. */
internal fun utilityKeysForOwner(owner: String): Set<String> {
    require(owner.isNotBlank())
    return setOf(
        "expenses_${owner}",
        "expense_budget_${owner}",
        "expense_currency_${owner}",
        "expense_sync_pending_${owner}",
        "habits_${owner}",
        "focus_logs_${owner}",
        "focus_active_${owner}",
        "family_transfers_${owner}",
    )
}

internal suspend fun clearUtilitiesForOwner(context: Context, owner: String) =
    withContext(UtilitiesIo.dispatcher) { FocusTimerStore.clearOwner(context, owner) }
