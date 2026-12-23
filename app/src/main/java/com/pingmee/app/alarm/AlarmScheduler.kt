package com.pingmee.app.alarm

import com.pingmee.app.MainActivity
import com.pingmee.app.util.AppLog

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build

enum class AlarmScheduleReceipt {
    ALARM_CLOCK, EXACT, INEXACT, BLOCKED, FAILED
}

class AlarmScheduler(private val alarms: AlarmManager) {
    // A separate intent leaves the next calendar occurrence intact.
    fun repeatAlert(
        delivery: PendingIntent,
        alertsAllowed: Boolean,
        showAlarm: PendingIntent? = null,
    ) = schedule(System.currentTimeMillis() + 60_000L, delivery, alertsAllowed = alertsAllowed, showAlarm = showAlarm)

    fun schedule(
        dueAtMillis: Long,
        delivery: PendingIntent,
        alertsAllowed: Boolean,
        showAlarm: PendingIntent? = null,
    ): AlarmScheduleReceipt {
        if (!alertsAllowed || dueAtMillis <= System.currentTimeMillis()) {
            cancel(delivery)
            return if (!alertsAllowed) AlarmScheduleReceipt.BLOCKED else AlarmScheduleReceipt.FAILED
        }
        return try {
            if (Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()) {
                if (showAlarm != null) {
                    try {
                        alarms.setAlarmClock(AlarmManager.AlarmClockInfo(dueAtMillis, showAlarm), delivery)
                        return AlarmScheduleReceipt.ALARM_CLOCK
                    } catch (failure: SecurityException) {
                        AppLog.w("AlarmScheduler", "scheduleAlarmClock", failure)
                        // Permission can change between the capability check and scheduling.
                    }
                }
                try {
                    alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, dueAtMillis, delivery)
                    return AlarmScheduleReceipt.EXACT
                } catch (failure: SecurityException) {
                    AppLog.w("AlarmScheduler", "scheduleExact", failure)
                    // Fall back to the inexact path if exact scheduling is denied.
                }
            }
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, dueAtMillis, delivery)
            AlarmScheduleReceipt.INEXACT
        } catch (failure: RuntimeException) {
            AppLog.w("AlarmScheduler", "scheduleReminder", failure)
            AlarmScheduleReceipt.FAILED
        }
    }

    internal fun scheduleFamilySender(context: Context, check: FamilySenderCheck) {
        val now = System.currentTimeMillis()
        val windowStart = familySenderWindowStart(check.dueAt, now) ?: return
        val delivery = familySenderIntent(context, check, PendingIntent.FLAG_UPDATE_CURRENT) ?: return
        try {
            // Target the 15-minute window ending 15 minutes before due. Android can defer it.
            alarms.setWindow(AlarmManager.RTC_WAKEUP, windowStart, 15 * 60_000L, delivery)
        } catch (failure: RuntimeException) {
            AppLog.w("AlarmScheduler", "scheduleSenderCheck", failure)
            delivery.cancel()
        }
    }

    internal fun cancelFamilySender(context: Context, check: FamilySenderCheck) {
        familySenderIntent(context, check, PendingIntent.FLAG_NO_CREATE)?.let(::cancel)
    }

    private fun familySenderIntent(context: Context, check: FamilySenderCheck, flag: Int): PendingIntent? =
        PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, FamilySenderCheckReceiver::class.java).setAction(FamilySenderCheckReceiver.ACTION)
                .setData(check.uri()),
            PendingIntent.FLAG_IMMUTABLE or flag,
        )

    fun cancel(delivery: PendingIntent) {
        alarms.cancel(delivery)
        delivery.cancel()
    }

    companion object {
        internal const val SENDER_CHECK_LEAD_MS = 30 * 60_000L

        internal fun familySenderWindowStart(dueAt: Long, now: Long): Long? =
            (dueAt - SENDER_CHECK_LEAD_MS).takeIf { it > now }

        internal fun showAlarmIntent(context: Context, target: Uri): PendingIntent =
            PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java).setData(target),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
    }
}
