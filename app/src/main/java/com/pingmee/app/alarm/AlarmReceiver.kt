package com.pingmee.app.alarm

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.pingmee.app.PingMeeApp
import com.pingmee.app.data.FamilyAlarm
import com.pingmee.app.data.Reminder
import com.pingmee.app.util.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val repeatAlert = intent.action == REPEAT_ALERT
        if (intent.action != FIRE && intent.action != EVENT_DAY && !repeatAlert) return
        val target = intent.data ?: return
        if (intent.action == EVENT_DAY) {
            val id = target.pathSegments.singleOrNull()?.takeIf { target.host == "event-day" } ?: return
            val pending = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    (context.applicationContext as PingMeeApp).reminders.fireEventDay(id)
                } catch (failure: CancellationException) {
                    throw failure
                } catch (failure: Exception) {
                    AppLog.w("AlarmReceiver", "fireEventDay", failure)
                    // Prevent unhandled background broadcast crash.
                } finally {
                    pending.finish()
                }
            }
            return
        }
        val family = FamilyOccurrence.parse(target)
        val personal = target.pathSegments
        if (family == null && (target.host != "reminder" || personal.size != 2)) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val app = context.applicationContext as PingMeeApp
                if (family == null) {
                    val revision = personal[1].toLongOrNull() ?: return@launch
                    if (repeatAlert) app.reminders.repeatAlert(personal[0], revision)
                    else app.reminders.fire(personal[0], revision)
                } else {
                    val settings = app.prefs.settings.first()
                    var delivered: FamilyAlarm? = null
                    app.familyAlarms.fire(family.owner, family.id, family.revision, family.fireAt, repeatAlert) { alarm ->
                        NotificationHelper.showFamily(context, alarm, settings.privateOnLockScreen, settings.languageTag).also {
                            if (it) {
                                app.scheduler.repeatAlert(familyIntent(context, alarm, REPEAT_ALERT))
                                delivered = alarm
                            }
                        }
                    }
                    if (settings.spokenAlertsEnabled) delivered?.let {
                        TtsEngine.enqueueFamily(context, it, settings.languageTag)
                    }
                }
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                AppLog.w("AlarmReceiver", "fire", failure)
                // Prevent unhandled background broadcast crash.
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val FIRE = "com.pingmee.app.FIRE"
        internal const val REPEAT_ALERT = "com.pingmee.app.REPEAT_ALERT"
        private const val EVENT_DAY = "com.pingmee.app.EVENT_DAY"

        fun eventDayIntent(context: Context, id: String): PendingIntent =
            broadcast(context, Uri.parse("pingmee://event-day/$id"), EVENT_DAY)

        fun intent(context: Context, reminder: Reminder, action: String): PendingIntent {
            return broadcast(context, Uri.parse("pingmee://reminder/${reminder.id}/${reminder.revision}"), action)
        }

        internal fun familyIntent(context: Context, alarm: FamilyAlarm, action: String): PendingIntent =
            broadcast(context, FamilyOccurrence.of(alarm).uri(), action)

        private fun broadcast(context: Context, target: Uri, action: String): PendingIntent {
            val receiver = when (action) {
                FIRE, EVENT_DAY, REPEAT_ALERT -> AlarmReceiver::class.java
                else -> AlarmActionReceiver::class.java
            }
            val intent = Intent(context, receiver)
                .setAction(action)
                .setData(target)
            return PendingIntent.getBroadcast(
                context,
                0,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }
    }
}

internal data class FamilyOccurrence(val owner: String, val id: String, val revision: Long, val fireAt: Long) {
    val tag get() = "family:$owner:$id"

    fun uri(): Uri = Uri.parse("pingmee://family/$owner/$id/$revision/$fireAt")

    companion object {
        fun of(alarm: FamilyAlarm) = FamilyOccurrence(alarm.owner, alarm.id, alarm.revision, alarm.fireAt)

        fun parse(uri: Uri?): FamilyOccurrence? {
            if (uri?.scheme != "pingmee" || uri.host != "family") return null
            val path = uri.pathSegments
            if (path.size != 4) return null
            val revision = path[2].toLongOrNull() ?: return null
            val fireAt = path[3].toLongOrNull() ?: return null
            return FamilyOccurrence(path[0], path[1], revision, fireAt)
        }
    }
}
