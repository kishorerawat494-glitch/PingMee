package com.pingmee.app.alarm

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import com.pingmee.app.PingMeeApp
import com.pingmee.app.data.FamilyAlarm
import com.pingmee.app.data.Reminder
import com.pingmee.app.util.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal const val RECEIVER_TIMEOUT_MS = 8_500L
internal const val RECEIVER_WAKE_LOCK_MS = 8_000L

internal fun acquireBoundedWakeLock(context: Context, tag: String): PowerManager.WakeLock? =
    runCatching {
        context.getSystemService(PowerManager::class.java)
            ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, tag)
            ?.apply {
                setReferenceCounted(false)
                acquire(RECEIVER_WAKE_LOCK_MS)
            }
    }.getOrNull()

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val repeatAlert = intent.action == REPEAT_ALERT
        if (intent.action != FIRE && intent.action != EVENT_DAY && !repeatAlert) return
        val target = intent.data ?: return
        if (target.scheme != "pingmee") return
        if (intent.action == EVENT_DAY) {
            val id = target.pathSegments.singleOrNull()?.takeIf { target.host == "event-day" } ?: return
            val pending = goAsync()
            val wakeLock = acquireBoundedWakeLock(context, "pingmee:event-day")
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val finished = withTimeoutOrNull(RECEIVER_TIMEOUT_MS) {
                        (context.applicationContext as PingMeeApp).reminders.fireEventDay(id)
                    }
                    if (finished == null) AppLog.w("AlarmReceiver", "fireEventDay timed out", java.util.concurrent.TimeoutException())
                } catch (failure: CancellationException) {
                    throw failure
                } catch (failure: Exception) {
                    AppLog.w("AlarmReceiver", "fireEventDay", failure)
                    // Prevent unhandled background broadcast crash.
                } finally {
                    if (wakeLock?.isHeld == true) runCatching { wakeLock.release() }
                    pending.finish()
                }
            }
            return
        }
        val family = FamilyOccurrence.parse(target)
        val personal = target.pathSegments
        if (family == null && (target.host != "reminder" || personal.size != 2)) return
        val pending = goAsync()
        val wakeLock = acquireBoundedWakeLock(context, "pingmee:alarm-fire")
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val finished = withTimeoutOrNull(RECEIVER_TIMEOUT_MS) {
                    val app = context.applicationContext as PingMeeApp
                    if (family == null) {
                        val revision = personal[1].toLongOrNull() ?: return@withTimeoutOrNull
                        if (repeatAlert) app.reminders.repeatAlert(personal[0], revision)
                        else app.reminders.fire(personal[0], revision)
                    } else {
                        val settings = app.prefs.settings.first()
                        val spoken = NotificationHelper.shouldSpeak(context, settings.spokenAlertsEnabled)
                        var delivered: FamilyAlarm? = null
                        app.familyAlarms.fire(family.owner, family.id, family.revision, family.fireAt, repeatAlert) { alarm ->
                            NotificationHelper.showFamily(context, alarm, settings.privateOnLockScreen, settings.languageTag, spoken).also {
                                if (it) {
                                    app.scheduler.repeatAlert(
                                        familyIntent(context, alarm, REPEAT_ALERT),
                                        alertsAllowed = NotificationHelper.allowed(context),
                                        showAlarm = AlarmScheduler.showAlarmIntent(context, FamilyOccurrence.of(alarm).uri()),
                                    )
                                    delivered = alarm
                                }
                            }
                        }
                        if (spoken) delivered?.let {
                            if (!TtsEngine.enqueueFamily(context, it, settings.languageTag)) {
                                val target = FamilyOccurrence.of(it)
                                if (app.familyAlarms.hasActiveAlert(target.owner, target.id, target.revision, target.fireAt)) {
                                    NotificationHelper.fallbackSpoken(context, target.tag, target.uri().toString(), settings.privateOnLockScreen, settings.languageTag)
                                }
                            }
                        }
                    }
                }
                if (finished == null) AppLog.w("AlarmReceiver", "fire timed out", java.util.concurrent.TimeoutException())
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                AppLog.w("AlarmReceiver", "fire", failure)
                // Prevent unhandled background broadcast crash.
            } finally {
                if (wakeLock?.isHeld == true) runCatching { wakeLock.release() }
                pending.finish()
            }
        }
    }

    companion object {
        const val FIRE = "com.pingmee.app.FIRE"
        internal const val REPEAT_ALERT = "com.pingmee.app.REPEAT_ALERT"
        private const val EVENT_DAY = "com.pingmee.app.EVENT_DAY"

        fun reminderUri(id: String, revision: Long): Uri =
            Uri.Builder()
                .scheme("pingmee")
                .authority("reminder")
                .appendPath(id)
                .appendPath(revision.toString())
                .build()

        fun eventDayIntent(context: Context, id: String): PendingIntent =
            broadcast(
                context,
                Uri.Builder().scheme("pingmee").authority("event-day").appendPath(id).build(),
                EVENT_DAY,
            )

        fun intent(context: Context, reminder: Reminder, action: String): PendingIntent {
            return broadcast(context, reminderUri(reminder.id, reminder.revision), action)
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

    fun uri(): Uri = Uri.Builder()
        .scheme("pingmee")
        .authority("family")
        .appendPath(owner)
        .appendPath(id)
        .appendPath(revision.toString())
        .appendPath(fireAt.toString())
        .build()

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
