package com.pingmee.app.data

import java.time.LocalDate
import java.util.UUID

internal object GuestAccess {
    const val TRIAL_MS = 72L * 60 * 60 * 1000
    const val DAILY_LIMIT = 5

    fun deadline(activatedAt: Long) = activatedAt + TRIAL_MS
    fun expired(deadline: Long?, now: Long) = deadline != null && now >= deadline

    // Expiry changes admission only. Existing rows, alarm actions and boot recovery keep their owner.
    fun canCreate(owner: String, deadline: Long?, now: Long) =
        owner != GUEST_OWNER || (deadline != null && !expired(deadline, now))
}

internal class GuestVoiceLimit : IllegalStateException()

// Reminder IDs are stable mutation IDs. Keep previous local dates during the trial so
// returning to an earlier timezone cannot replenish an already spent allowance.
internal data class GuestVoiceLedger(val saved: Set<String>, val pending: String? = null) {
    fun full(day: LocalDate) = saved.count { it.startsWith("$day|") } >= GuestAccess.DAILY_LIMIT

    fun reserve(id: String, day: LocalDate): GuestVoiceLedger {
        check(pending == null)
        require(UUID.fromString(id).toString() == id)
        check(saved.none { it.endsWith("|$id") }) // A deleted reminder must not be recreated on replay.
        if (full(day)) throw GuestVoiceLimit()
        return copy(pending = "$day|$id")
    }

    // Resolve an interrupted write against Room before admitting another item.
    suspend fun reconcile(exists: suspend (String) -> Boolean): GuestVoiceLedger {
        val entry = pending ?: return this
        return GuestVoiceLedger(if (exists(entry.substringAfter('|'))) saved + entry else saved)
    }
}
