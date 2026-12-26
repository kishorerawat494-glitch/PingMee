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
    internal const val CHANNEL = "reminder-alerts-v1"
    internal const val QUIET = "reminder-visual-v2"
    private const val EVENT_DAY = "event-day-v1"
    private const val FOCUS_COMPLETION = "focus-completion-v1"
    private const val FAMILY_SENDER = "family-sender-status-v1"
    private const val OCCURRENCE = "com.pingmee.app.SPOKEN_OCCURRENCE"
    internal const val ALERT_TITLE = "com.pingmee.app.ALERT_TITLE"
    private val cancellations = MutableSharedFlow<String>(extraBufferCapacity = 64)
    internal val dismissed = cancellations.asSharedFlow()

    fun createChannel(context: Context) {
        val nm = manager(context)
        nm.createNotificationChannel(
            NotificationChannel(FAMILY_SENDER, context.getString(R.string.fam_sender_status), NotificationManager.IMPORTANCE_LOW)
                .apply {
                    setSound(null, null)
                    enableVibration(false)
                    lockscreenVisibility = Notification.VISIBILITY_PRIVATE
                },
        )
        nm.createNotificationChannel(
            NotificationChannel(EVENT_DAY, context.getString(R.string.event_day_notifications), NotificationManager.IMPORTANCE_LOW)
                .apply { setSound(null, null); enableVibration(false) },
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.reminder_alerts), NotificationManager.IMPORTANCE_HIGH)
                .apply {
                    lockscreenVisibility = Notification.VISIBILITY_PRIVATE
                    val audio = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
                    val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                        ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                        ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                    setSound(soundUri, audio)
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

    internal fun isAlarmInterruptionAllowed(filter: Int): Boolean =
        filter != NotificationManager.INTERRUPTION_FILTER_NONE

    internal fun audioAllowed(context: Context): Boolean =
        isAlarmInterruptionAllowed(manager(context).currentInterruptionFilter)

    internal fun ttsAudioAllowed(context: Context): Boolean {
        val audio = context.getSystemService(AudioManager::class.java) ?: return false
        return audio.mode == AudioManager.MODE_NORMAL && audioAllowed(context)
    }

    internal fun canUseSpokenChannel(enabled: Boolean, audioAllowed: Boolean, quietSilent: Boolean, alarmAudible: Boolean): Boolean =
        enabled && audioAllowed && quietSilent && alarmAudible

    internal fun shouldSpeak(context: Context, enabled: Boolean): Boolean {
        val nm = manager(context)
        val quiet = nm.getNotificationChannel(QUIET)
        val alarm = nm.getNotificationChannel(CHANNEL)
        return canUseSpokenChannel(enabled, ttsAudioAllowed(context),
            quiet != null && quiet.importance > NotificationManager.IMPORTANCE_NONE && quiet.sound == null,
            alarm != null && alarm.importance > NotificationManager.IMPORTANCE_NONE && alarm.sound != null)
    }

    internal fun shouldFallback(spokenPending: Boolean, stillActive: Boolean, audioAllowed: Boolean): Boolean =
        spokenPending && stillActive && audioAllowed

    internal fun isSpokenPending(context: Context, tag: String, occurrence: String): Boolean =
        manager(context).activeNotifications.firstOrNull { it.tag == tag && it.id == 1 }?.notification?.let {
            it.channelId == QUIET && it.extras.getString(OCCURRENCE) == occurrence
        } == true

    internal fun fallbackSpoken(context: Context, tag: String, occurrence: String, privateOnLockScreen: Boolean, language: String) {
        val nm = manager(context)
        if (!audioAllowed(context) || !nm.areNotificationsEnabled() ||
            nm.getNotificationChannel(CHANNEL)?.let { it.importance > NotificationManager.IMPORTANCE_NONE && it.sound != null } != true) return
        val existing = nm.activeNotifications.firstOrNull { it.tag == tag && it.id == 1 }?.notification ?: return
        if (!shouldFallback(existing.channelId == QUIET && existing.extras.getString(OCCURRENCE) == occurrence, true, audioAllowed(context))) return
        val localized = context.alarmLanguage(language)
        val builder = Notification.Builder.recoverBuilder(localized, existing)
            .setChannelId(CHANNEL).setOnlyAlertOnce(false)
            .setFullScreenIntent(null, false) // do not launch a second full-screen activity
        if (privateOnLockScreen) {
            builder.setVisibility(Notification.VISIBILITY_PRIVATE)
                .setPublicVersion(notification(localized, channel = CHANNEL).setContentTitle(localized.getString(R.string.reminder_due)).build())
            if (context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked != false) {
                builder.setContentTitle(localized.getString(R.string.reminder_due)).setContentText(null)
            }
        }
        // Notification channels cannot reliably be reassigned on an in-place
        // update. Replace the same occurrence/tag atomically from app perspective;
        // do not emit dismissal, schedule another alarm, or add another active ID.
        try {
            nm.cancel(tag, 1)
            nm.notify(tag, 1, builder.build())
        } catch (_: SecurityException) { }
    }

    internal fun pickAlertChannel(quiet: Boolean, quietEnabled: Boolean, alarmEnabled: Boolean): String = when {
        quiet && quietEnabled -> QUIET
        quiet && alarmEnabled -> CHANNEL
        !quiet && alarmEnabled -> CHANNEL
        !quiet && quietEnabled -> QUIET
        quiet -> QUIET
        else -> CHANNEL
    }

    fun allowed(context: Context): Boolean = manager(context).run {
        areNotificationsEnabled() &&
            (getNotificationChannel(CHANNEL)?.importance ?: NotificationManager.IMPORTANCE_NONE) >
            NotificationManager.IMPORTANCE_NONE
    }

    fun show(context: Context, reminder: Reminder, hasLinkedNotes: Boolean, privateOnLockScreen: Boolean, spoken: Boolean = false): Boolean {
        val localized = context.alarmLanguage(reminder.languageTag)
        val alertUri = Uri.Builder()
            .scheme("pingmee")
            .authority("alarm")
            .appendPath(reminder.id)
            .appendPath(reminder.revision.toString())
            .build()
        val alert = alarmNotification(localized, reminder.title, privateOnLockScreen, alertUri, spoken, "${reminder.id}:${reminder.revision}") { action ->
            AlarmReceiver.intent(context, reminder, action)
        }
        if (hasLinkedNotes) {
            val notesUri = Uri.Builder()
                .scheme("pingmee")
                .authority("notes")
                .appendPath(reminder.id)
                .build()
            val intent = MainActivity.linkedNotesIntent(context, reminder.id).setData(notesUri)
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

    internal fun resolveFamilyNotificationLanguage(appLanguage: String, reminderLanguage: String?): String =
        appLanguage.ifBlank { reminderLanguage.orEmpty() }

    fun showFamily(
        context: Context,
        reminder: FamilyAlarm,
        privateOnLockScreen: Boolean,
        language: String = "",
        spoken: Boolean = false,
    ): Boolean {
        val resolvedLanguage = resolveFamilyNotificationLanguage(language, reminder.announcementLanguage)
        val localized = if (resolvedLanguage.isNotBlank()) context.alarmLanguage(resolvedLanguage) else context
        val target = FamilyOccurrence.of(reminder)
        val alert = alarmNotification(localized, reminder.title, privateOnLockScreen, target.uri(), spoken, target.uri().toString()) { action ->
            AlarmReceiver.familyIntent(context, reminder, action)
        }
        return post(context, target.tag, alert.build())
    }

    private fun alarmNotification(
        context: Context,
        title: String,
        privateOnLockScreen: Boolean,
        target: Uri,
        spoken: Boolean,
        occurrence: String,
        actionIntent: (String) -> PendingIntent,
    ): Notification.Builder {
        val done = Notification.Action.Builder(
            Icon.createWithResource(context, android.R.drawable.checkbox_on_background),
            context.getString(R.string.done),
            actionIntent(AlarmActionReceiver.DONE),
        ).build()
        val snooze = Notification.Action.Builder(
            Icon.createWithResource(context, R.drawable.ic_stat_pingmee),
            context.getString(R.string.snooze),
            actionIntent(AlarmActionReceiver.SNOOZE),
        ).build()
        val hidden = privateOnLockScreen && context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked != false
        val alert = notification(context, quiet = spoken || !audioAllowed(context))
            .addExtras(android.os.Bundle().apply { if (spoken) putString(OCCURRENCE, occurrence) })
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
        val builder = notification(localized, channel = EVENT_DAY)
            .setContentTitle(heading)
            .setContentText(if (hidden) null else reminder.title)
            .setVisibility(if (privateOnLockScreen) Notification.VISIBILITY_PRIVATE else Notification.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
        if (privateOnLockScreen) {
            builder.setPublicVersion(
                notification(localized, channel = EVENT_DAY)
                    .setContentTitle(heading)
                    .build(),
            )
        }
        return post(context, "event-day:${reminder.id}", builder.build())
    }

    internal fun showFamilySenderStatus(
        context: Context,
        check: FamilySenderCheck,
        language: String,
        status: FamilySenderStatus,
    ) {
        val nm = manager(context)
        if (!nm.areNotificationsEnabled() ||
            (nm.getNotificationChannel(FAMILY_SENDER)?.importance ?: NotificationManager.IMPORTANCE_NONE) ==
            NotificationManager.IMPORTANCE_NONE
        ) return
        val remaining = check.dueAt - System.currentTimeMillis()
        if (remaining <= 0) return
        val localized = context.alarmLanguage(language)
        val message = when (status) {
            FamilySenderStatus.ACCEPTANCE_PENDING -> R.string.fam_sender_acceptance_pending
            FamilySenderStatus.LEGACY_DELIVERY_PENDING -> R.string.fam_sender_pending
            FamilySenderStatus.UNAVAILABLE -> R.string.fam_sender_unavailable
            FamilySenderStatus.CLEAR -> return
        }
        val notice = notification(localized, channel = FAMILY_SENDER)
            .setSmallIcon(R.drawable.ic_stat_pingmee)
            .setCategory(Notification.CATEGORY_STATUS)
            .setContentTitle(localized.getString(R.string.fam_sender_status))
            .setContentText(localized.getString(message))
            .setTimeoutAfter(remaining)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .build()
        try {
            nm.notify(check.tag, 1, notice)
        } catch (_: SecurityException) {
            // Notification permission can change after the capability check.
        }
    }

    internal fun dismissFamilySenderStatus(context: Context, check: FamilySenderCheck) {
        manager(context).cancel(check.tag, 1)
    }

    fun dismiss(context: Context, id: String) {
        manager(context).cancel(id, 1)
        cancellations.tryEmit(id)
    }

    private fun mainActivityIntent(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun resolveAlertChannel(context: Context, quiet: Boolean): String {
        val nm = manager(context)
        val quietEnabled = (nm.getNotificationChannel(QUIET)?.importance ?: NotificationManager.IMPORTANCE_NONE) >
            NotificationManager.IMPORTANCE_NONE
        val alarmEnabled = (nm.getNotificationChannel(CHANNEL)?.importance ?: NotificationManager.IMPORTANCE_NONE) >
            NotificationManager.IMPORTANCE_NONE
        return pickAlertChannel(quiet, quietEnabled, alarmEnabled)
    }

    private fun notification(
        context: Context,
        quiet: Boolean = !audioAllowed(context),
        channel: String = resolveAlertChannel(context, quiet),
    ): Notification.Builder =
        Notification.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_pingmee)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setContentIntent(mainActivityIntent(context))

    private fun post(context: Context, tag: String, notification: Notification): Boolean {
        val nm = manager(context)
        if (!nm.areNotificationsEnabled()) return false
        val channelId = notification.channelId ?: return false
        if ((nm.getNotificationChannel(channelId)?.importance ?: NotificationManager.IMPORTANCE_NONE) ==
            NotificationManager.IMPORTANCE_NONE
        ) return false
        return try {
            nm.notify(tag, 1, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    internal fun showFocusCompletion(context: Context, owner: String, language: String): Boolean = runCatching {
        val nm = manager(context)
        val localized = context.alarmLanguage(language)
        val channel = NotificationChannel(
            FOCUS_COMPLETION, localized.getString(R.string.focus_completion_title), NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        }
        nm.createNotificationChannel(channel)
        if (!nm.areNotificationsEnabled() || nm.getNotificationChannel(FOCUS_COMPLETION)?.importance ==
            NotificationManager.IMPORTANCE_NONE) return@runCatching false
        val notification = Notification.Builder(localized, FOCUS_COMPLETION)
            .setSmallIcon(R.drawable.ic_stat_pingmee)
            .setContentTitle(localized.getString(R.string.focus_completion_title))
            .setContentText(localized.getString(R.string.focus_completion_body))
            .setContentIntent(mainActivityIntent(localized))
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .setTimeoutAfter(15 * 60_000L)
            .build()
        nm.notify("focus-completion:$owner", 1, notification)
        true
    }.getOrDefault(false)

    internal fun cancelFocusCompletion(context: Context, owner: String) {
        runCatching { manager(context).cancel("focus-completion:$owner", 1) }
    }

    fun showTestNotification(context: Context, language: String = ""): Boolean {
        val localized = context.alarmLanguage(language)
        createChannel(localized)
        val notification = notification(localized, quiet = true)
            .setContentTitle(localized.getString(R.string.app_name))
            .setContentText(localized.getString(R.string.setup_check_notif_ok))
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
