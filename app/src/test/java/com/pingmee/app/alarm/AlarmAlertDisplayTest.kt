package com.pingmee.app.alarm

import android.app.NotificationManager
import android.media.AudioManager
import com.pingmee.app.R
import com.pingmee.app.ui.auth.timeFormatDisplayRes
import com.pingmee.app.ui.navigation.reminder24HourForMode
import com.pingmee.app.ui.navigation.reminderClockFormatter
import java.time.LocalTime
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmAlertDisplayTest {
    @Test fun privateModeHidesDuplicateEyebrowWhenTitleEqualsGenericDueLabel() {
        val generic = "Reminder due"
        assertFalse(showAlarmEyebrow(alertTitle = generic, genericDueLabel = generic))
        assertTrue(showAlarmEyebrow(alertTitle = "Call dentist", genericDueLabel = generic))
    }

    @Test fun resolveAlarmAlertTitleAndNotesRespectPrivacyAndFallback() {
        assertEquals(
            "Reminder due",
            resolveAlarmAlertTitle("Take medicine", "Room title", privateOnLockScreen = true, genericDueLabel = "Reminder due"),
        )
        assertEquals(
            "Room title",
            resolveAlarmAlertTitle(null, "Room title", privateOnLockScreen = false, genericDueLabel = "Reminder due"),
        )
        assertEquals(
            "Extra title",
            resolveAlarmAlertTitle("Extra title", "Room title", privateOnLockScreen = false, genericDueLabel = "Reminder due"),
        )
        assertFalse(showAlarmNotesAction(privateOnLockScreen = true, isFamily = false, hasLinkedNotes = true))
        assertFalse(showAlarmNotesAction(privateOnLockScreen = false, isFamily = true, hasLinkedNotes = true))
        assertTrue(showAlarmNotesAction(privateOnLockScreen = false, isFamily = false, hasLinkedNotes = true))
    }

    @Test fun notificationAndTtsHelpersHandleDndChannelFallbackFocusAndSenderLead() {
        assertTrue(NotificationHelper.isAlarmInterruptionAllowed(NotificationManager.INTERRUPTION_FILTER_ALL))
        assertTrue(NotificationHelper.isAlarmInterruptionAllowed(NotificationManager.INTERRUPTION_FILTER_ALARMS))
        assertTrue(NotificationHelper.isAlarmInterruptionAllowed(NotificationManager.INTERRUPTION_FILTER_PRIORITY))
        assertFalse(NotificationHelper.isAlarmInterruptionAllowed(NotificationManager.INTERRUPTION_FILTER_NONE))

        assertEquals(NotificationHelper.CHANNEL, NotificationHelper.pickAlertChannel(quiet = true, quietEnabled = false, alarmEnabled = true))
        assertEquals(NotificationHelper.QUIET, NotificationHelper.pickAlertChannel(quiet = false, quietEnabled = true, alarmEnabled = false))
        assertEquals(NotificationHelper.QUIET, NotificationHelper.pickAlertChannel(quiet = true, quietEnabled = true, alarmEnabled = true))

        assertTrue(TtsEngine.shouldStopOnAudioFocus(AudioManager.AUDIOFOCUS_LOSS))
        assertTrue(TtsEngine.shouldStopOnAudioFocus(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT))
        assertFalse(TtsEngine.shouldStopOnAudioFocus(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK))
        assertEquals("ta", TtsEngine.resolveFamilySpeechLanguage("", "ta"))
        assertEquals("hi", TtsEngine.resolveFamilySpeechLanguage("hi", "en"))

        val now = 1_000_000L
        assertNull(AlarmScheduler.familySenderWindowStart(now + 29 * 60_000L, now))
        assertEquals(now + 1_000L, AlarmScheduler.familySenderWindowStart(now + 30 * 60_000L + 1_000L, now))
    }

    @Test fun alarmClockHonorsSavedTimeFormatPreferenceAndLocaleNumerals() {
        val afternoon = LocalTime.of(15, 5)
        assertTrue(reminder24HourForMode("24h") { false })
        assertFalse(reminder24HourForMode("12h") { true })
        assertTrue(reminder24HourForMode("system") { true })
        assertFalse(reminder24HourForMode("system") { false })

        val fmt24 = reminderClockFormatter(Locale.US, use24Hour = true) { _, _ -> "HH:mm" }
        val fmt12 = reminderClockFormatter(Locale.US, use24Hour = false) { _, _ -> "h:mm a" }
        assertEquals("15:05", afternoon.format(fmt24))
        assertEquals("3:05 PM", afternoon.format(fmt12))

        val hi24 = reminderClockFormatter(Locale.forLanguageTag("hi-IN"), use24Hour = true) { _, _ -> "HH:mm" }
        assertTrue(afternoon.format(hi24).contains(':'))
    }

    @Test fun settingsTimeFormatDisplayPreservesSystemDefaultLabel() {
        assertEquals(R.string.settings_time_system, timeFormatDisplayRes("system"))
        assertEquals(R.string.settings_time_12h, timeFormatDisplayRes("12h"))
        assertEquals(R.string.settings_time_24h, timeFormatDisplayRes("24h"))
        assertEquals(R.string.settings_time_system, timeFormatDisplayRes("unexpected"))
    }
}
