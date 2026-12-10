package com.pingmee.app.ui.data

import org.junit.Assert.assertEquals
import org.junit.Test

class EventDefaultsTest {
    @Test fun birthdaysDefaultToYearlyAndOtherEventsToOnce() {
        assertEquals("Yearly", EventDefaults.repeatFor("Birthday"))
        assertEquals("Once", EventDefaults.repeatFor("Other"))
        assertEquals("Once", EventDefaults.repeatFor("Anniversary"))
    }

    @Test fun changingOccasionOnNewDraftUsesNewCategoryDefault() {
        assertEquals("Once", EventDefaults.repeatAfterKindChange("Other", "Yearly", false))
        assertEquals("Yearly", EventDefaults.repeatAfterKindChange("Birthday", "Once", false))
    }

    @Test fun changingOccasionOnExistingTaskPreservesExplicitChoice() {
        assertEquals("Yearly", EventDefaults.repeatAfterKindChange("Other", "Yearly", true))
        assertEquals("Once", EventDefaults.repeatAfterKindChange("Birthday", "Once", true))
    }
}
