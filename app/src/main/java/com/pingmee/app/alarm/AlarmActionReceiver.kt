package com.pingmee.app.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.pingmee.app.PingMeeApp
import com.pingmee.app.util.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class AlarmActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != DONE && intent.action != SNOOZE) return
        val target = intent.data ?: return
        if (target.scheme != "pingmee") return
        val family = FamilyOccurrence.parse(target)
        val personal = target.pathSegments
        if (family == null && (target.host != "reminder" || personal.size != 2)) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val completed = withTimeoutOrNull(RECEIVER_TIMEOUT_MS) {
                    val app = context.applicationContext as PingMeeApp
                    val snooze = intent.action == SNOOZE
                    if (family == null) {
                        val revision = personal[1].toLongOrNull() ?: return@withTimeoutOrNull
                        val applied = app.reminders.finish(personal[0], revision, snooze)
                        if (applied) TtsEngine.cancel(personal[0], revision)
                    } else {
                        val applied = app.familyAlarms.finish(family.owner, family.id, family.revision, family.fireAt, snooze)
                        if (applied) {
                            TtsEngine.cancelFamily(family)
                            if (!snooze) app.queueFamilySync(family.owner)
                        }
                    }
                }
                if (completed == null) AppLog.w("AlarmActionReceiver", "finish timed out", java.util.concurrent.TimeoutException())
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                AppLog.w("AlarmActionReceiver", "finish", failure)
                // Prevent unhandled background broadcast crash.
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val DONE = "com.pingmee.app.DONE"
        const val SNOOZE = "com.pingmee.app.SNOOZE"
    }
}
