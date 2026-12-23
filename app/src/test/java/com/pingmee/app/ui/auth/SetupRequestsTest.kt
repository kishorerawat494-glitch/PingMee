package com.pingmee.app.ui.auth

import android.Manifest.permission.POST_NOTIFICATIONS
import android.Manifest.permission.RECORD_AUDIO
import com.pingmee.app.ui.auth.SetupAccess.AVAILABLE
import com.pingmee.app.ui.auth.SetupAccess.REQUEST
import com.pingmee.app.ui.auth.SetupAccess.SETTINGS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SetupRequestsTest {
    @Test fun voiceOptInIncludesTheMicrophoneAtSetup() {
        assertEquals(listOf(POST_NOTIFICATIONS, RECORD_AUDIO), setupRequests(REQUEST, false, true, REQUEST))
        assertEquals(listOf(POST_NOTIFICATIONS), setupRequests(REQUEST, false, false, REQUEST))
    }

    @Test fun notificationDecisionIsNotRepeatedOnContinue() {
        assertEquals(listOf(RECORD_AUDIO), setupRequests(REQUEST, true, true, REQUEST))
        assertTrue(setupRequests(REQUEST, true, false, REQUEST).isEmpty())
    }

    @Test fun grantedAndSettingsOnlyPermissionsAreExcluded() {
        for (access in listOf(AVAILABLE, SETTINGS)) {
            assertTrue(setupRequests(access, false, true, access).isEmpty())
            assertEquals(listOf(RECORD_AUDIO), setupRequests(access, false, true, REQUEST))
            assertEquals(listOf(POST_NOTIFICATIONS), setupRequests(REQUEST, false, true, access))
        }
    }

    @Test fun sanitizeReminderLineStripsControlCharsAndRespectsCodePoints() {
        val cleaned = com.pingmee.app.ui.tasks.sanitizeReminderLine("Pay\n\u0007 bill 😀😀", 10)
        assertEquals("Pay bill 😀", cleaned)
    }
}
