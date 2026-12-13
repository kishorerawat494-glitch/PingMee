package com.pingmee.app.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.os.Build

enum class AlarmScheduleReceipt {
    ALARM_CLOCK, EXACT, INEXACT, BLOCKED, FAILED
}

class AlarmScheduler(private val alarms: AlarmManager) {
    // A separate intent leaves the next calendar occurrence intact.
    fun repeatAlert(delivery: PendingIntent) =
        schedule(System.currentTimeMillis() + 60_000L, delivery, alertsAllowed = true)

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
                    } catch (_: SecurityException) {
                        // Permission can change between the capability check and scheduling.
                    }
                }
                try {
                    alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, dueAtMillis, delivery)
                    return AlarmScheduleReceipt.EXACT
                } catch (_: SecurityException) {
                    // Fall back to the inexact path if exact scheduling is denied.
                }
            }
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, dueAtMillis, delivery)
            AlarmScheduleReceipt.INEXACT
        } catch (_: RuntimeException) {
            AlarmScheduleReceipt.FAILED
        }
    }

    fun cancel(delivery: PendingIntent) {
        alarms.cancel(delivery)
        delivery.cancel()
    }
}
