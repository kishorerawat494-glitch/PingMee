package com.pingmee.app.ui.data

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import java.util.UUID
import org.json.JSONException
import org.json.JSONObject

internal fun focusClock(context: Context): FocusClock {
    val boot = try {
        Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
    } catch (_: SecurityException) {
        -1 // Refuse to start without a verified monotonic clock epoch.
    }
    return FocusClock(boot.takeIf { it >= 0 }?.toString(), SystemClock.elapsedRealtime(), System.currentTimeMillis())
}

internal enum class FocusAction { START, PAUSE, RESUME, RESET }

internal class FocusRepository(
    private val read: () -> String,
    private val write: (expected: String, next: String) -> Unit
) {
    constructor(store: NativeUtilityStore) : this(
        { store.read("focus") }, { expected, next -> store.write("focus", expected, next) }
    )

    fun reconcile(clock: FocusClock): FocusSessionState = update(clock) { _, advanced -> advanced }

    fun change(expected: FocusRun?, action: FocusAction, clock: FocusClock, minutes: Int, category: String) =
        update(clock) { original, state ->
            // Never apply delayed taps to another session or a session already changed by another host.
            if (original.active != expected) throw UtilityException(UtilityError.CONFLICT)
            if (state.active != expected) return@update state // Crossing the deadline wins over Pause/Reset.
            val run = state.active
            if ((action == FocusAction.START || action == FocusAction.RESUME) && clock.boot == null)
                throw UtilityException(UtilityError.STORAGE)
            when (action) {
                FocusAction.START -> {
                    require(run == null && minutes in 1..FocusSessionState.MAX_MINUTES)
                    val duration = minutes * 60_000L
                    state.copy(active = FocusRun(UUID.randomUUID().toString(), category, duration, duration, null, null, null).resume(clock))
                }
                FocusAction.PAUSE -> state.copy(active = requireNotNull(run).pause(clock))
                FocusAction.RESUME -> state.copy(active = requireNotNull(run).resume(clock))
                FocusAction.RESET -> state.copy(active = null)
            }
        }

    private fun update(clock: FocusClock, transform: (FocusSessionState, FocusSessionState) -> FocusSessionState): FocusSessionState {
        val raw = read()
        val document: JSONObject
        val original: FocusSessionState
        try {
            document = JSONObject(raw)
            val active = if (document.isNull("active")) {
                require(document.has("active"))
                null
            } else parseRun(document.getJSONObject("active"))
            val entries = document.getJSONArray("history")
            val history = List(entries.length()) { index ->
                val row = entries.getJSONObject(index)
                FocusResult(row.strictText("id"), row.strictText("category"),
                    row.strictLong("durationMs").also { require(it in 1_000L..86_400_000L) },
                    row.strictLong("finishedAt").also { require(it >= 0L) })
            }
            require(history.distinctBy { it.id }.size == history.size)
            original = FocusSessionState(active, history)
        } catch (_: JSONException) {
            throw UtilityException(UtilityError.INVALID)
        } catch (_: IllegalArgumentException) {
            throw UtilityException(UtilityError.INVALID)
        }
        val next = transform(original, original.advance(clock))
        if (next == original) return next
        val oldActive = document.optJSONObject("active")
        val active = next.active?.let { run ->
            encodeRun(run, oldActive?.takeIf { original.active?.id == run.id } ?: JSONObject())
        }
        document.put("active", active ?: JSONObject.NULL)
        val rows = document.getJSONArray("history")
        for (row in next.history.drop(original.history.size)) {
            rows.put(JSONObject().put("id", row.id).put("category", row.category)
                .put("durationMs", row.durationMs).put("finishedAt", row.finishedAt))
        }
        write(raw, document.toString())
        return next
    }

    private fun parseRun(row: JSONObject): FocusRun {
        val id = row.strictText("id")
        val duration = row.strictLong("durationMs").also { require(it in 1_000L..86_400_000L) }
        val remaining = row.strictLong("remainingMs").also { require(it in 0L..duration) }
        val running = when (row.strictText("status")) {
            "running" -> true
            "paused" -> false
            else -> throw IllegalArgumentException()
        }
        // Early Build 105 checkpoints may lack an anchor; never use their wall deadline as a clock.
        val anchor = if (row.isNull("clock")) null else row.getJSONObject("clock")
        val boot = anchor?.strictText("boot")
        val elapsed = anchor?.strictLong("elapsed")?.also { require(it >= 0) }
        return FocusRun(id, row.strictText("category"), duration, remaining,
            boot.takeIf { running }, elapsed.takeIf { running }, if (running) row.strictLong("deadline") else null)
    }

    private fun JSONObject.strictText(key: String): String =
        (get(key) as? String)?.takeIf { it.isNotBlank() } ?: throw IllegalArgumentException()

    private fun JSONObject.strictLong(key: String): Long {
        val number = get(key) as? Number ?: throw IllegalArgumentException()
        return number.toLong().also { require(number.toDouble() == it.toDouble()) }
    }

    private fun encodeRun(run: FocusRun, row: JSONObject) = row.put("id", run.id).put("category", run.category)
        .put("durationMs", run.durationMs).put("remainingMs", run.remainingMs)
        .put("status", if (run.running) "running" else "paused")
        // Paused Build 105 rows may keep a deadline; it is not used when paused.
        .put("deadline", run.deadlineMs ?: 0)
        .put("clock", if (run.running) JSONObject().put("boot", run.anchorBoot)
            .put("elapsed", run.anchorElapsedMs) else JSONObject.NULL)
}

/** Call on the host's cancellable IO scope; completion is committed once with the account lease. */
internal fun finishFocusIfDue(store: NativeUtilityStore, context: Context) {
    FocusRepository(store).reconcile(focusClock(context))
}
