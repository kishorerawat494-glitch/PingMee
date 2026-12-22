package com.pingmee.app.alarm

import com.pingmee.app.util.AppLog

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.pingmee.app.PingMeeApp
import com.pingmee.app.data.FamilyAssignment
import com.pingmee.app.data.FamilyDirection
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

internal data class FamilySenderCheck(val owner: String, val id: String, val revision: Long, val dueAt: Long) {
    val key get() = "$id/$revision/$dueAt"
    val tag get() = "family-sender:$owner:$key"

    fun uri(): Uri = Uri.parse("pingmee://family-sender/$owner/$key")

    companion object {
        fun parse(uri: Uri?): FamilySenderCheck? {
            if (uri?.scheme != "pingmee" || uri.host != "family-sender") return null
            val parts = uri.pathSegments
            if (parts.size != 4) return null
            val (owner, id, rev, due) = parts
            if (listOf(owner, id).any { value ->
                runCatching { UUID.fromString(value).toString() != value }.getOrDefault(true)
            }) return null
            val revision = rev.toLongOrNull()?.takeIf { it > 0 } ?: return null
            val dueAt = due.toLongOrNull()?.takeIf { it > 0 } ?: return null
            return FamilySenderCheck(owner, id, revision, dueAt)
        }

        fun from(owner: String, task: FamilyAssignment) =
            FamilySenderCheck(owner, task.id, task.revision, task.due.toEpochMilli())
    }
}

internal fun FamilyAssignment.needsSenderAcceptanceCheck(): Boolean =
    direction == FamilyDirection.SENT && status == "active" && bundleId == null &&
        role == com.pingmee.app.data.FamilyRole.ASSIGNEE

/**
 * Device-local sender ledger. Only identities and state are stored, never reminder content.
 * The fired marker is committed before looking up delivery so reboot/retries cannot replay it.
 */
internal object FamilySenderChecks {
    private const val STORE = "pingmee_family_sender_checks_v1"
    private const val PENDING = 1
    private const val FIRED = 2
    private const val RETIRED = 3

    @Synchronized
    fun reconcile(app: PingMeeApp, owner: String, assignments: List<FamilyAssignment>) {
        val now = System.currentTimeMillis()
        val eligible = assignments.asSequence().filter { it.needsSenderAcceptanceCheck() && it.due.toEpochMilli() > now }
            .map { FamilySenderCheck.from(owner, it) }.associateBy { it.key }
        val observed = assignments.associateBy { it.id }
        val rows = read(app, owner)
        val previous = identities(owner, rows)
        for (old in previous) {
            val revision = observed[old.id]?.revision
            // Do not roll back a newer mutation receipt with an older page.
            if (old.dueAt <= now || (old.key !in eligible && (revision == null || revision >= old.revision))) {
                if (old.dueAt <= now) rows.remove(old.key) else rows.put(old.key, RETIRED)
            }
        }
        for ((key, check) in eligible) {
            if (!rows.has(key) && previous.none { it.id == check.id && it.revision > check.revision }) {
                rows.put(key, PENDING)
            }
        }
        if (!write(app, owner, rows)) return
        for (old in previous) if (rows.optInt(old.key) !in setOf(PENDING, FIRED)) retire(app, old)
        for (check in eligible.values) if (rows.optInt(check.key) == PENDING) app.scheduler.scheduleFamilySender(app, check)
    }

    /** Update only this one occurrence after a successful local send/edit/cancel mutation. */
    @Synchronized
    fun mutation(app: PingMeeApp, check: FamilySenderCheck, pending: Boolean) {
        val rows = read(app, check.owner)
        val previous = identities(check.owner, rows).filter { it.id == check.id }
        if (previous.any { it.revision > check.revision }) return
        for (old in previous) if (old.key != check.key || !pending) rows.put(old.key, RETIRED)
        if (!pending) rows.put(check.key, RETIRED)
        else if (!rows.has(check.key) && check.dueAt > System.currentTimeMillis()) rows.put(check.key, PENDING)
        if (!write(app, check.owner, rows)) return
        for (old in previous) if (rows.optInt(old.key) == RETIRED) retire(app, old)
        if (rows.optInt(check.key) == PENDING) app.scheduler.scheduleFamilySender(app, check)
    }

    @Synchronized
    fun restore(app: PingMeeApp, owner: String) {
        val rows = read(app, owner)
        val now = System.currentTimeMillis()
        for (check in identities(owner, rows)) {
            if (check.dueAt <= now) {
                rows.remove(check.key)
                retire(app, check)
            } else if (rows.optInt(check.key) == PENDING) {
                app.scheduler.scheduleFamilySender(app, check)
            }
        }
        write(app, owner, rows)
    }

    @Synchronized
    fun clear(app: PingMeeApp, owner: String) {
        val rows = read(app, owner)
        for (check in identities(owner, rows)) retire(app, check)
        app.getSharedPreferences(STORE, Context.MODE_PRIVATE).edit().remove(owner).commit()
    }

    @Synchronized
    fun claim(app: PingMeeApp, check: FamilySenderCheck): Boolean {
        val now = System.currentTimeMillis()
        if (now < check.dueAt - 30 * 60_000L || now >= check.dueAt) return false
        val rows = read(app, check.owner)
        if (rows.optInt(check.key) != PENDING) return false
        rows.put(check.key, FIRED)
        return write(app, check.owner, rows)
    }

    @Synchronized
    fun postIfCurrent(app: PingMeeApp, check: FamilySenderCheck, language: String, status: FamilySenderStatus) {
        if (System.currentTimeMillis() >= check.dueAt || read(app, check.owner).optInt(check.key) != FIRED) return
        NotificationHelper.showFamilySenderStatus(app, check, language, status)
    }

    private fun identities(owner: String, rows: JSONObject): List<FamilySenderCheck> =
        rows.keys().asSequence().mapNotNull { FamilySenderCheck.parse(Uri.parse("pingmee://family-sender/$owner/$it")) }
            .toList()

    private fun read(app: PingMeeApp, owner: String): JSONObject = runCatching {
        JSONObject(app.getSharedPreferences(STORE, Context.MODE_PRIVATE).getString(owner, "{}") ?: "{}")
    }.getOrElse { JSONObject() }

    private fun write(app: PingMeeApp, owner: String, rows: JSONObject): Boolean =
        app.getSharedPreferences(STORE, Context.MODE_PRIVATE).edit().putString(owner, rows.toString()).commit()

    private fun retire(app: PingMeeApp, check: FamilySenderCheck) {
        app.scheduler.cancelFamilySender(app, check)
        NotificationHelper.dismissFamilySenderStatus(app, check)
    }
}

class FamilySenderCheckReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION) return
        val check = FamilySenderCheck.parse(intent.data) ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val app = context.applicationContext as PingMeeApp
                val settings = app.prefs.settings.first()
                if (settings.activeAuthId != check.owner || !FamilySenderChecks.claim(app, check)) return@launch
                val backend = app.backend ?: return@launch
                // Keep the receiver bounded even if a credential refresh blocks in a network call.
                // This job only reads; it cannot post, even if the transport returns after the deadline.
                val read = CoroutineScope(Dispatchers.IO).async {
                    backend.sync.senderAcceptanceState(check)
                }
                val state = try {
                    withTimeoutOrNull(5_000L) { read.await() } ?: FamilySenderStatus.UNAVAILABLE
                } finally {
                    read.cancel()
                }
                if (state == FamilySenderStatus.CLEAR) return@launch
                val current = app.prefs.settings.first()
                if (current.activeAuthId == check.owner) {
                    FamilySenderChecks.postIfCurrent(app, check, current.languageTag, state)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                AppLog.w("FamilySenderCheckReceiver", "checkSender", failure)
                // A background receiver must never crash or fall back to a due-time alarm.
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        internal const val ACTION = "com.pingmee.app.action.FAMILY_SENDER_CHECK"
    }
}

internal enum class FamilySenderStatus { ACCEPTANCE_PENDING, LEGACY_DELIVERY_PENDING, CLEAR, UNAVAILABLE }
