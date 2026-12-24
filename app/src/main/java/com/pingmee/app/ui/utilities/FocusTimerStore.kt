package com.pingmee.app.ui.utilities

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.CoroutineWorker
import com.pingmee.app.PingMeeApp
import com.pingmee.app.alarm.NotificationHelper
import com.pingmee.app.data.GUEST_OWNER
import com.pingmee.app.util.AppLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.TimeUnit
import org.json.JSONArray
import org.json.JSONObject

internal enum class PomodoroPreset(val label: String, val minutes: Int) {
    FOCUS("Focus", 25),
    SHORT_BREAK("Short break", 5),
    LONG_BREAK("Long break", 15);

    val durationMs: Long get() = minutes * 60_000L
}

internal data class FocusTimerState(
    val preset: PomodoroPreset = PomodoroPreset.FOCUS,
    val sessionLabel: String = "",
    val remainingMs: Long = preset.durationMs,
    val endTimeEpochMs: Long? = null,
    val runId: String? = null,
    val awayStartedAt: Long? = null,
    val awaySeconds: Long = 0L,
    val leaveCount: Int = 0,
) {
    fun remainingAt(nowEpochMs: Long): Long =
        endTimeEpochMs?.let { focusRemainingMillis(it, nowEpochMs).coerceAtMost(preset.durationMs) }
            ?: remainingMs.coerceIn(0L, preset.durationMs)

    fun onAppBackground(nowEpochMs: Long, screenInteractive: Boolean): FocusTimerState {
        val end = endTimeEpochMs ?: return this
        if (nowEpochMs >= end || !screenInteractive || awayStartedAt != null) return this
        return copy(awayStartedAt = nowEpochMs)
    }

    fun onAppForeground(nowEpochMs: Long): FocusTimerState {
        val started = awayStartedAt ?: return this
        // Drop skewed future awayStartedAt timestamps instead of recording phantom leaves.
        if (nowEpochMs < started) return copy(awayStartedAt = null)
        val maxAwayMs = endTimeEpochMs
            ?.let { (it - started).coerceAtLeast(0L) }
            ?.coerceAtMost(preset.durationMs)
            ?: preset.durationMs
        val deltaSec = (nowEpochMs - started).coerceIn(0L, maxAwayMs) / 1000L
        return copy(
            awayStartedAt = null,
            awaySeconds = awaySeconds + deltaSec,
            leaveCount = leaveCount + 1,
        )
    }

    fun settleAwayAt(nowEpochMs: Long): FocusTimerState = onAppForeground(nowEpochMs)

    fun completedRun(run: String, nowEpochMs: Long): FocusTimerState? {
        val end = endTimeEpochMs ?: return null
        if (run.isBlank() || runId != run || end > nowEpochMs) return null
        val settled = settleAwayAt(minOf(nowEpochMs, end))
        return settled.copy(remainingMs = 0L, endTimeEpochMs = null, runId = null)
    }

    fun pause(nowEpochMs: Long): FocusTimerState =
        settleAwayAt(nowEpochMs).copy(remainingMs = remainingAt(nowEpochMs), endTimeEpochMs = null, runId = null)

    fun start(nowEpochMs: Long, id: String = UUID.randomUUID().toString()): FocusTimerState {
        val duration = remainingAt(nowEpochMs).takeIf { it > 0L } ?: preset.durationMs
        return copy(remainingMs = duration, endTimeEpochMs = nowEpochMs + duration, runId = id, awayStartedAt = null)
    }
}

/** A running or partially completed session needs explicit confirmation before losing progress. */
internal fun FocusTimerState.hasUnloggedProgress(nowEpochMs: Long): Boolean =
    endTimeEpochMs != null || remainingAt(nowEpochMs) in 1L until preset.durationMs

/** Confirm only the session originally presented, never a newly started run. */
internal fun FocusTimerState.sameSessionAs(other: FocusTimerState): Boolean =
    preset == other.preset && runId == other.runId &&
        endTimeEpochMs == other.endTimeEpochMs && remainingMs == other.remainingMs

internal enum class FocusRestoreAction { NONE, RESCHEDULE, DELIVER_OVERDUE }

internal fun classifyFocusRestore(state: FocusTimerState, nowEpochMs: Long): FocusRestoreAction {
    val end = state.endTimeEpochMs ?: return FocusRestoreAction.NONE
    if (state.runId == null) return FocusRestoreAction.NONE
    return if (end > nowEpochMs) FocusRestoreAction.RESCHEDULE else FocusRestoreAction.DELIVER_OVERDUE
}

internal fun focusRemainingMillis(endTimeEpochMs: Long, nowEpochMs: Long): Long =
    if (endTimeEpochMs <= nowEpochMs) 0L else endTimeEpochMs - nowEpochMs

internal fun focusDisplayedSeconds(remainingMs: Long): Int =
    (remainingMs.coerceAtLeast(0L) / 1000L + if (remainingMs % 1000L > 0) 1 else 0).toInt()

internal object FocusTimerStore {
    private const val PREF_NAME = "pingmee_p2_utilities"
    internal const val OWNER = "owner"
    internal const val RUN_ID = "run_id"
    internal const val ACTION_COMPLETE = "com.pingmee.app.FOCUS_TIMER_COMPLETE"

    private fun scope(owner: String) = owner.ifBlank { "guest" }
    private fun timerKey(owner: String) = "focus_active_${scope(owner)}"
    private fun logKey(owner: String) = "focus_logs_${scope(owner)}"
    private fun workName(owner: String) = "focus-timer-${scope(owner)}"

    private fun prefs(context: Context) = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun load(context: Context, owner: String): FocusTimerState {
        val raw = prefs(context).getString(timerKey(owner), null) ?: return FocusTimerState()
        return runCatching {
            val json = JSONObject(raw)
            val preset = PomodoroPreset.valueOf(json.getString("preset"))
            val end = json.optLong("endTimeEpochMs").takeIf { it > 0 }
            val run = json.optString("runId").takeIf { it.isNotBlank() }
            val awayStart = json.optLong("awayStartedAt").takeIf { it > 0 && end != null && run != null }
            FocusTimerState(
                preset = preset,
                sessionLabel = json.optString("sessionLabel").take(60),
                remainingMs = json.optLong("remainingMs", preset.durationMs),
                endTimeEpochMs = end.takeIf { run != null },
                runId = run.takeIf { end != null },
                awayStartedAt = awayStart,
                awaySeconds = json.optLong("awaySeconds", 0L).coerceAtLeast(0L),
                leaveCount = json.optInt("leaveCount", 0).coerceAtLeast(0),
            )
        }.getOrDefault(FocusTimerState())
    }

    @Synchronized
    fun loadLogs(context: Context, owner: String): List<FocusSessionLog> {
        val raw = prefs(context).getString(logKey(owner), null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    val json = array.optJSONObject(index) ?: continue
                    add(
                        FocusSessionLog(
                            id = json.optString("id", UUID.randomUUID().toString()),
                            label = json.optString("label", "Focus"),
                            minutes = json.optInt("minutes", 25),
                            dateIso = json.optString("dateIso", LocalDate.now().toString()),
                            preset = json.optString("preset").takeIf { it.isNotBlank() },
                            awaySeconds = json.optLong("awaySeconds", 0L).coerceAtLeast(0L),
                            leaveCount = json.optInt("leaveCount", 0).coerceAtLeast(0),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun encode(state: FocusTimerState) = JSONObject()
        .put("preset", state.preset.name)
        .put("sessionLabel", state.sessionLabel)
        .put("remainingMs", state.remainingMs)
        .put("endTimeEpochMs", state.endTimeEpochMs)
        .put("runId", state.runId)
        .put("awayStartedAt", state.awayStartedAt)
        .put("awaySeconds", state.awaySeconds)
        .put("leaveCount", state.leaveCount)
        .toString()

    private fun encodeLogs(logs: List<FocusSessionLog>) = JSONArray().apply {
        logs.take(120).forEach { entry ->
            put(
                JSONObject()
                    .put("id", entry.id)
                    .put("label", entry.label)
                    .put("minutes", entry.minutes)
                    .put("dateIso", entry.dateIso)
                    .put("preset", entry.preset)
                    .put("awaySeconds", entry.awaySeconds)
                    .put("leaveCount", entry.leaveCount),
            )
        }
    }.toString()

    private fun persistTimer(editor: SharedPreferences.Editor, owner: String, state: FocusTimerState) =
        editor.putString(timerKey(owner), encode(state))

    private fun persistLogs(editor: SharedPreferences.Editor, owner: String, logs: List<FocusSessionLog>) =
        editor.putString(logKey(owner), encodeLogs(logs))

    @Synchronized
    fun update(context: Context, owner: String, transform: (FocusTimerState) -> FocusTimerState): FocusTimerState {
        val before = load(context, owner)
        val after = transform(before)
        if (before == after) return before
        val deliveryChanged = before.runId != after.runId || before.endTimeEpochMs != after.endTimeEpochMs
        val edit = persistTimer(prefs(context).edit(), owner, after)
        if (deliveryChanged) {
            if (!edit.commit()) return before
            cancelDelivery(context, owner)
            scheduleDelivery(context, owner, after)
        } else {
            edit.apply()
        }
        return after
    }

    @Synchronized
    fun finishIfDue(context: Context, owner: String, runId: String, nowEpochMs: Long): Boolean {
        val state = load(context, owner)
        val end = state.endTimeEpochMs ?: return false
        val completed = state.completedRun(runId, nowEpochMs) ?: return false
        val logs = loadLogs(context, owner)
        val updated = if (logs.none { it.id == runId }) {
            listOf(logFor(completed, runId, state.preset.minutes, end)) + logs
        } else logs
        val edit = persistTimer(prefs(context).edit(), owner, completed)
        if (!persistLogs(edit, owner, updated).commit()) return false
        // A racing delivery sees the cleared run ID and does nothing.
        return true
    }

    @Synchronized
    fun logAndReset(context: Context, owner: String, nowEpochMs: Long) {
        val state = load(context, owner)
        val remaining = state.remainingAt(nowEpochMs)
        if (remaining >= state.preset.durationMs || (remaining == 0L && state.endTimeEpochMs == null)) return
        val elapsed = (state.preset.durationMs - remaining) / 60_000L
        val minutes = elapsed.toInt().coerceAtLeast(1)
        val settled = state.settleAwayAt(nowEpochMs)
        val entry = logFor(settled, state.runId ?: UUID.randomUUID().toString(), minutes, nowEpochMs)
        val nextState = FocusTimerState(preset = state.preset, sessionLabel = state.sessionLabel)
        val edit = persistTimer(prefs(context).edit(), owner, nextState)
        if (persistLogs(edit, owner, listOf(entry) + loadLogs(context, owner)).commit()) {
            cancelDelivery(context, owner)
        }
    }

    @Synchronized
    fun onAppBackground(context: Context, owner: String, nowEpochMs: Long, screenInteractive: Boolean) {
        update(context, owner) { it.onAppBackground(nowEpochMs, screenInteractive) }
    }

    @Synchronized
    fun onAppForeground(context: Context, owner: String, nowEpochMs: Long) {
        update(context, owner) { it.onAppForeground(nowEpochMs) }
    }

    @Synchronized
    fun deleteLog(context: Context, owner: String, id: String) {
        persistLogs(prefs(context).edit(), owner, loadLogs(context, owner).filterNot { it.id == id }).apply()
    }

    @Synchronized
    fun cancelForSignOut(context: Context, owner: String) {
        require(owner.isNotBlank())
        val state = load(context, owner)
        if (state.runId != null) {
            // Invalidate the delivery identity before cancelling platform work or switching accounts.
            val paused = state.pause(System.currentTimeMillis())
            val saved = persistTimer(prefs(context).edit(), owner, paused).commit()
            cancelDelivery(context, owner)
            NotificationHelper.cancelFocusCompletion(context, owner)
            check(saved) { "Could not persist paused Focus timer" }
        } else {
            cancelDelivery(context, owner)
            NotificationHelper.cancelFocusCompletion(context, owner)
        }
    }

    @Synchronized
    fun clearOwner(context: Context, owner: String) {
        val edit = prefs(context).edit()
        utilityKeysForOwner(owner).forEach { edit.remove(it) }
        val saved = edit.commit()
        cancelDelivery(context, owner)
        NotificationHelper.cancelFocusCompletion(context, owner)
        check(saved) { "Could not clear local utilities" }
    }

    suspend fun restoreActive(context: Context) {
        val settings = (context.applicationContext as? PingMeeApp)?.prefs?.settings?.first() ?: return
        val owner = settings.activeAuthId ?: GUEST_OWNER
        val overdueRunId = synchronized(this) {
            val now = System.currentTimeMillis()
            if (owner == GUEST_OWNER && settings.guestTrialEndsAt?.let { it <= now } == true) return
            val state = load(context, owner)
            when (classifyFocusRestore(state, now)) {
                FocusRestoreAction.NONE -> null
                FocusRestoreAction.RESCHEDULE -> {
                    cancelDelivery(context, owner)
                    scheduleDelivery(context, owner, state)
                    null
                }
                FocusRestoreAction.DELIVER_OVERDUE -> state.runId
            }
        }
        if (overdueRunId != null) {
            val delivery = deliverWithSettings(
                context, owner, overdueRunId, settings.activeAuthId,
                settings.guestTrialEndsAt, settings.languageTag,
            )
            if (delivery == FocusDelivery.CHIME) delay(350L)
            // A temporary persistence failure during boot must retain a durable retry.
            if (delivery == FocusDelivery.RETRY) synchronized(this) {
                val current = load(context, owner)
                if (current.runId == overdueRunId) {
                    cancelDelivery(context, owner)
                    scheduleDelivery(context, owner, current)
                }
            }
        }
    }

    suspend fun deliver(
        context: Context,
        owner: String,
        runId: String,
        inForeground: Boolean = false,
    ): FocusDelivery {
        val settings = (context.applicationContext as? PingMeeApp)?.prefs?.settings?.first()
            ?: return FocusDelivery.DISCARDED
        return deliverWithSettings(
            context, owner, runId, settings.activeAuthId,
            settings.guestTrialEndsAt, settings.languageTag, inForeground,
        )
    }

    private fun deliverWithSettings(
        context: Context,
        owner: String,
        runId: String,
        activeAuthId: String?,
        guestTrialEndsAt: Long?,
        languageTag: String,
        inForeground: Boolean = false,
    ): FocusDelivery = synchronized(this) {
        val now = System.currentTimeMillis()
        if (!focusOwnerCanDeliver(owner, activeAuthId, guestTrialEndsAt, now)) {
            return@synchronized FocusDelivery.DISCARDED
        }
        if (!finishIfDue(context, owner, runId, now)) {
            return@synchronized if (load(context, owner).runId == runId) FocusDelivery.RETRY else FocusDelivery.DISCARDED
        }
        val posted = NotificationHelper.showFocusCompletion(context, owner, languageTag)
        if ((posted || inForeground) && focusChimeAllowed(context) && playFocusCompletionChime() > 0L) {
            FocusDelivery.CHIME
        } else FocusDelivery.FINISHED
    }

    private fun logFor(state: FocusTimerState, id: String, minutes: Int, completedAt: Long) =
        FocusSessionLog(
            id = id,
            label = state.sessionLabel.trim(),
            minutes = minutes,
            dateIso = Instant.ofEpochMilli(completedAt).atZone(ZoneId.systemDefault()).toLocalDate().toString(),
            preset = state.preset.name,
            awaySeconds = state.awaySeconds,
            leaveCount = state.leaveCount,
        )

    private fun intent(context: Context, owner: String): Intent =
        Intent(context, FocusTimerReceiver::class.java)
            .setAction(ACTION_COMPLETE)
            .setData(Uri.Builder().scheme("pingmee").authority("focus-timer").appendPath(scope(owner)).build())

    internal fun cancelDelivery(context: Context, owner: String) {
        val pending = PendingIntent.getBroadcast(
            context, 0, intent(context, owner), PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )
        if (pending != null) {
            context.getSystemService(AlarmManager::class.java)?.cancel(pending)
            pending.cancel()
        }
        runCatching { WorkManager.getInstance(context).cancelUniqueWork(workName(owner)) }
    }

    private fun scheduleDelivery(context: Context, owner: String, state: FocusTimerState) {
        val end = state.endTimeEpochMs ?: return
        val runId = state.runId ?: return
        // Keep a durable backup for reboot or later exact-alarm permission changes.
        val alarm = context.getSystemService(AlarmManager::class.java)
        val scheduled = if (alarm != null) {
            val pending = PendingIntent.getBroadcast(
                context, 0, intent(context, owner).putExtra(OWNER, owner).putExtra(RUN_ID, runId),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val exact = runCatching {
                if (Build.VERSION.SDK_INT >= 31 && !alarm.canScheduleExactAlarms()) false
                else {
                    alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, end, pending)
                    true
                }
            }.getOrDefault(false)
            if (exact) true else runCatching {
                alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, end, pending)
                true
            }.getOrDefault(false)
        } else false
        runCatching {
            val work = OneTimeWorkRequestBuilder<FocusTimerWorker>()
                .setInputData(workDataOf(OWNER to owner, RUN_ID to runId))
                .setInitialDelay(
                    focusRemainingMillis(end, System.currentTimeMillis()) + if (scheduled) 2_000L else 0L,
                    TimeUnit.MILLISECONDS,
                )
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(workName(owner), ExistingWorkPolicy.REPLACE, work)
        }
    }
}

internal fun focusChimeAllowed(context: Context): Boolean {
    val audio = context.getSystemService(AudioManager::class.java) ?: return false
    return audio.ringerMode == AudioManager.RINGER_MODE_NORMAL && NotificationHelper.ttsAudioAllowed(context)
}

internal fun playFocusCompletionChime(): Long {
    return runCatching {
        val tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 65)
        if (runCatching { tone.startTone(ToneGenerator.TONE_PROP_ACK, 230) }.getOrDefault(false)) {
            val releaseMs = 350L
            Handler(Looper.getMainLooper()).postDelayed({ tone.release() }, releaseMs)
            releaseMs
        } else {
            tone.release()
            0L
        }
    }.getOrDefault(0L)
}

internal enum class FocusDelivery { DISCARDED, FINISHED, CHIME, RETRY }

internal fun focusOwnerCanDeliver(owner: String, activeAuthId: String?, guestEndsAt: Long?, now: Long): Boolean =
    owner.isNotBlank() && owner == (activeAuthId ?: GUEST_OWNER) &&
        (owner != GUEST_OWNER || guestEndsAt == null || now < guestEndsAt)

/** Explicit, non-exported receiver for one locally scheduled occurrence. */
class FocusTimerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != FocusTimerStore.ACTION_COMPLETE) return
        val owner = intent.getStringExtra(FocusTimerStore.OWNER) ?: return
        val id = intent.getStringExtra(FocusTimerStore.RUN_ID) ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (FocusTimerStore.deliver(context, owner, id) == FocusDelivery.CHIME) delay(350L)
            } catch (failure: kotlinx.coroutines.CancellationException) {
                throw failure
            } catch (failure: Exception) {
                AppLog.w("FocusTimerStore", "deliver", failure)
                // WorkManager is the durable fallback when preferences or delivery are temporarily unavailable.
            } finally {
                pending.finish()
            }
        }
    }
}

class FocusTimerWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val owner = inputData.getString(FocusTimerStore.OWNER) ?: return Result.failure()
        val id = inputData.getString(FocusTimerStore.RUN_ID) ?: return Result.failure()
        return when (FocusTimerStore.deliver(applicationContext, owner, id)) {
            FocusDelivery.RETRY -> Result.retry()
            FocusDelivery.CHIME -> {
                delay(350L)
                Result.success()
            }
            else -> Result.success()
        }
    }
}
