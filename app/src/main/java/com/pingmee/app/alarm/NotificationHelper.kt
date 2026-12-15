package com.pingmee.app.alarm

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import com.pingmee.app.MainActivity
import com.pingmee.app.R
import com.pingmee.app.data.FamilyAlarm
import com.pingmee.app.data.Reminder
import java.util.Locale
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

internal fun Context.alarmLanguage(language: String): Context =
    if (language.isBlank()) this else createConfigurationContext(
        Configuration(resources.configuration).apply {
            setLocale(Locale.forLanguageTag(language))
        },
    )

object NotificationHelper {
    private const val CHANNEL = "reminder-alerts-v1"
    private const val QUIET = "reminder-visual-v2"
    private const val EVENT_DAY = "event-day-v1"
    internal const val ALERT_TITLE = "com.pingmee.app.ALERT_TITLE"
    private val cancellations = MutableSharedFlow<String>(extraBufferCapacity = 64)
    internal val dismissed = cancellations.asSharedFlow()

    fun createChannel(context: Context) {
        val nm = manager(context)
        nm.createNotificationChannel(
            NotificationChannel(EVENT_DAY, context.getString(R.string.event_day_notifications), NotificationManager.IMPORTANCE_LOW)
                .apply { setSound(null, null); enableVibration(false) },
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.reminder_alerts), NotificationManager.IMPORTANCE_HIGH)
                .apply {
                    lockscreenVisibility = Notification.VISIBILITY_PRIVATE
                    val audio = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
                    setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM), audio)
                },
        )
        nm.createNotificationChannel(
            NotificationChannel(QUIET, context.getString(R.string.visual_reminders), NotificationManager.IMPORTANCE_HIGH)
                .apply {
                    setSound(null, null)
                    enableVibration(true)
                },
        )
    }

    internal fun audioAllowed(context: Context): Boolean {
        val audio = context.getSystemService(AudioManager::class.java) ?: return false
        return audio.mode == AudioManager.MODE_NORMAL &&
            audio.ringerMode == AudioManager.RINGER_MODE_NORMAL &&
            manager(context).currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL
    }

    fun allowed(context: Context): Boolean = manager(context).run {
        areNotificationsEnabled() &&
            (getNotificationChannel(CHANNEL)?.importance ?: NotificationManager.IMPORTANCE_NONE) >
            NotificationManager.IMPORTANCE_NONE
    }

    fun show(context: Context, reminder: Reminder, hasLinkedNotes: Boolean, privateOnLockScreen: Boolean): Boolean {
        val localized = context.alarmLanguage(reminder.languageTag)
        val alert = alarmNotification(
            localized, reminder.title, privateOnLockScreen,
            Uri.parse("pingmee://alarm/${reminder.id}/${reminder.revision}"),
        ) { action -> AlarmReceiver.intent(context, reminder, action) }
        if (hasLinkedNotes) {
            val intent = MainActivity.linkedNotesIntent(context, reminder.id)
                .setData(Uri.parse("pingmee://notes/${reminder.id}"))
            val open = PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE)
            val action = Notification.Action.Builder(
                Icon.createWithResource(context, android.R.drawable.ic_menu_view),
                localized.getString(R.string.view_notes),
                open,
            )
            if (Build.VERSION.SDK_INT >= 31) action.setAuthenticationRequired(true)
            alert.addAction(action.build())
        }
        return post(context, reminder.id, alert.build())
    }

    fun showFamily(context: Context, reminder: FamilyAlarm, privateOnLockScreen: Boolean): Boolean {
        val target = FamilyOccurrence.of(reminder)
        val alert = alarmNotification(context, reminder.title, privateOnLockScreen, target.uri()) { action ->
            AlarmReceiver.familyIntent(context, reminder, action)
        }
        return post(context, target.tag, alert.build())
    }

    private fun alarmNotification(
        context: Context,
        title: String,
        privateOnLockScreen: Boolean,
        target: Uri,
        actionIntent: (String) -> PendingIntent,
    ): Notification.Builder {
        val done = Notification.Action.Builder(
            Icon.createWithResource(context, android.R.drawable.checkbox_on_background),
            context.getString(R.string.done),
            actionIntent(AlarmActionReceiver.DONE),
        ).build()
        val snooze = Notification.Action.Builder(
            Icon.createWithResource(context, android.R.drawable.ic_lock_idle_alarm),
            context.getString(R.string.snooze),
            actionIntent(AlarmActionReceiver.SNOOZE),
        ).build()
        val hidden = privateOnLockScreen && context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked != false
        val alert = notification(context)
            .setContentTitle(if (hidden) context.getString(R.string.reminder_due) else title)
            .setVisibility(if (privateOnLockScreen) Notification.VISIBILITY_PRIVATE else Notification.VISIBILITY_PUBLIC)
            .setCategory(Notification.CATEGORY_ALARM)
            .setOngoing(true)
            .addAction(done)
            .addAction(snooze)
        if (privateOnLockScreen) {
            alert.setPublicVersion(notification(context).setContentTitle(context.getString(R.string.reminder_due)).build())
        }
        if (Build.VERSION.SDK_INT < 34 || manager(context).canUseFullScreenIntent()) {
            val intent = Intent(context, AlarmAlertActivity::class.java).setData(target)
            if (!privateOnLockScreen) intent.putExtra(ALERT_TITLE, title)
            alert.setFullScreenIntent(
                PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
                true,
            )
        }
        return alert
    }

    fun showMissed(context: Context, count: Int, language: String = ""): Boolean {
        val localized = context.alarmLanguage(language)
        return post(
            context,
            "missed",
            notification(localized, quiet = true)
                .setContentTitle(localized.getString(R.string.missed_reminders))
                .setContentText(localized.resources.getQuantityString(R.plurals.missed_count, count, count))
                .setAutoCancel(true)
                .build(),
        )
    }

    fun eventDayAllowed(context: Context): Boolean = manager(context).run {
        areNotificationsEnabled() &&
            (getNotificationChannel(EVENT_DAY)?.importance ?: NotificationManager.IMPORTANCE_NONE) >
            NotificationManager.IMPORTANCE_NONE
    }

    fun showEventDay(context: Context, reminder: Reminder, language: String, privateOnLockScreen: Boolean): Boolean {
        val localized = context.alarmLanguage(language)
        val heading = localized.getString(R.string.event_today)
        val hidden = privateOnLockScreen && context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked != false
        val notice = notification(localized, channel = EVENT_DAY)
            .setContentTitle(heading)
            .setContentText(if (hidden) null else reminder.title)
            .setVisibility(if (privateOnLockScreen) Notification.VISIBILITY_PRIVATE else Notification.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .build()
        return post(context, "event-day:${reminder.id}", notice)
    }

    fun dismiss(context: Context, id: String) {
        manager(context).cancel(id, 1)
        cancellations.tryEmit(id)
    }

    private fun notification(
        context: Context,
        quiet: Boolean = !audioAllowed(context),
        channel: String = if (quiet) QUIET else CHANNEL,
    ): Notification.Builder =
        Notification.Builder(context, channel)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setContentIntent(
                PendingIntent.getActivity(
                    context,
                    0,
                    Intent(context, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )

    private fun post(context: Context, tag: String, notification: Notification): Boolean {
        if ((if (notification.channelId == EVENT_DAY) !eventDayAllowed(context) else !allowed(context)) ||
            manager(context).getNotificationChannel(notification.channelId)?.importance ==
            NotificationManager.IMPORTANCE_NONE
        ) return false
        return try {
            manager(context).notify(tag, 1, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    fun showTestNotification(context: Context): Boolean {
        createChannel(context)
        val notification = Notification.Builder(context, QUIET)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText(context.getString(R.string.setup_check_notif_ok))
            .setAutoCancel(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .build()
        return post(context, "setup-test", notification)
    }

    fun cancelTestNotification(context: Context) {
        manager(context).cancel("setup-test", 1)
    }

    private fun manager(context: Context) = requireNotNull(context.getSystemService(NotificationManager::class.java))
}
