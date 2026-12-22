package com.pingmee.app.alarm

import com.pingmee.app.R
import com.pingmee.app.ui.auth.timeFormatDisplayRes
import com.pingmee.app.ui.navigation.reminder24HourForMode
import com.pingmee.app.ui.navigation.reminderClockFormatter
import java.time.LocalTime
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmAlertDisplayTest {
    @Test fun privateModeHidesDuplicateEyebrowWhenTitleEqualsGenericDueLabel() {
        val generic = "Reminder due"
        assertFalse(showAlarmEyebrow(alertTitle = generic, genericDueLabel = generic))
        assertTrue(showAlarmEyebrow(alertTitle = "Call dentist", genericDueLabel = generic))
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
