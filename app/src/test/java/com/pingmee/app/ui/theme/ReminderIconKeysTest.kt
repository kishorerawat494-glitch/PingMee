package com.pingmee.app.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderIconKeysTest {
    @Test fun allApprovedKeysAreAddressable() {
        assertEquals(100, ReminderIconKeys.keys.size)
        for (key in ReminderIconKeys.keys) {
            assertEquals("category:$key", ReminderIconKeys.resolve(key))
        }
    }

    @Test fun specificWholePhraseWinsOverGenericWord() {
        assertEquals("category:water_bill", ReminderIconKeys.resolve("Bills", title = "Pay water bill"))
        assertEquals("category:school_pickup", ReminderIconKeys.resolve("Personal", title = "School pick-up"))
        assertEquals("category:video_call", ReminderIconKeys.resolve("Work", title = "Video call with team"))
        assertEquals("category:medicine", ReminderIconKeys.resolve("Health", title = "Take medicine"))
        assertEquals("category:task", ReminderIconKeys.resolve("Personal", title = "Review card"))
    }

    @Test fun titleIsLocalAndDoesNotOverrideExplicitOccasion() {
        assertEquals("category:birthday", ReminderIconKeys.resolve("Birthday", title = "Birthday dinner meeting"))
        assertEquals("category:work_anniversary", ReminderIconKeys.resolve("Anniversary", "Work", "Party"))
        assertEquals("category:wedding_anniversary", ReminderIconKeys.resolve("Anniversary", "Personal"))
        assertEquals("category:medicine", ReminderIconKeys.resolve("Personal", title = "पापा की दवाई"))
        assertEquals("category:train", ReminderIconKeys.resolve("Personal", title = "ट्रेन पकड़ना"))
        assertEquals("category:payment", ReminderIconKeys.resolve("Bills", title = "账单"))
        assertTrue(ReminderIconKeys.resolve("unknown").startsWith(ReminderIconKeys.PREFIX))
    }
}
