package com.pingmee.app.ui.data

import com.pingmee.app.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class CardIconSelectionTest {
    @Test fun commonReminderKindsUseDistinctArtwork() {
        assertEquals(R.drawable.pm_card_capsule, cardIconFor("medicine", "", "Health"))
        assertEquals(R.drawable.pm_card_groceries, cardIconFor("groceries", "", "Personal"))
        assertEquals(R.drawable.pm_card_call, cardIconFor("call", "", "Personal"))
        assertEquals(R.drawable.pm_card_plant, cardIconFor("gardening", "", "Personal"))
        assertNotEquals(cardIconFor("work", "", "Work"), cardIconFor("study", "", "Study"))
    }

    @Test fun occasionKindOverridesTitleBasedArt() {
        assertEquals(R.drawable.pm_summary_birthdays, cardIconFor("medicine", "Birthday", "Health"))
        assertEquals(R.drawable.pm_events_rings, cardIconFor("call", "Anniversary", "Personal"))
        assertEquals(R.drawable.pm_nav_event_ticket, cardIconFor("shopping", "Event", "Personal"))
        assertEquals(R.drawable.pm_events_other, cardIconFor("shopping", "Other", "Personal"))
    }

    @Test fun unknownKeyUsesAnOfflineDefault() {
        assertEquals(R.drawable.pm_home_profile, cardIconFor("other-key", "", "Personal"))
        assertEquals(R.drawable.pm_home_bell, cardIconFor("other-key", "", "Other"))
    }
}
