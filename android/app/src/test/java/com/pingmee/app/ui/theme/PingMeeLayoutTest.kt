package com.pingmee.app.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PingMeeLayoutTest {
    @Test fun compactPhoneDoesNotGetOversizedArt() {
        val small = PingMeeLayout.forWidth(320f)
        assertEquals(374f, small.bottomBarMax, 0f)
        assertTrue(small.reminderArtwork in 66f..70f)
        assertTrue(small.reminderMinHeight >= 158f)
    }

    @Test fun portraitPhoneGrowsProportionallyWithoutChangingBarWidth() {
        val small = PingMeeLayout.forWidth(320f)
        val normal = PingMeeLayout.forWidth(390f)
        assertTrue(normal.reminderMinHeight > small.reminderMinHeight)
        assertTrue(normal.reminderArtwork > small.reminderArtwork)
        assertEquals(small.bottomBarMax, normal.bottomBarMax, 0f)
    }

    @Test fun gridKeepsTwoColumnsAndSizesCardsFromTheirWidth() {
        val small = PingMeeLayout.forWidth(320f)
        val medium = PingMeeLayout.forWidth(390f)
        val wide = PingMeeLayout.forWidth(800f)
        assertEquals(listOf(2, 2, 2), listOf(small.summaryColumns, medium.summaryColumns, wide.summaryColumns))
        assertTrue(wide.summaryMinHeight > medium.summaryMinHeight)
        assertTrue(wide.shortcutMinHeight > small.shortcutMinHeight)
        assertTrue(wide.eventCardMinHeight > small.eventCardMinHeight)
    }

    @Test fun typographyTracksCardsAndStaysInReadableRange() {
        val small = PingMeeLayout.forWidth(320f)
        val medium = PingMeeLayout.forWidth(390f)
        val wide = PingMeeLayout.forWidth(800f)
        assertTrue(small.summaryTextScale < medium.summaryTextScale)
        assertTrue(medium.summaryTextScale < wide.summaryTextScale)
        assertTrue(small.heroTextScale >= .94f && wide.heroTextScale <= 1.24f)
        assertTrue(wide.shortcutTextScale > small.shortcutTextScale)
        assertTrue(wide.eventCardTextScale > small.eventCardTextScale)
    }

    @Test fun tabletsUseCenteredCappedContent() {
        val tablet = PingMeeLayout.forWidth(600f)
        val wide = PingMeeLayout.forWidth(1200f)
        assertEquals(560f, tablet.contentMax, 0f)
        assertEquals(640f, wide.contentMax, 0f)
        assertEquals(440f, wide.bottomBarMax, 0f)
        assertTrue(wide.reminderMinHeight <= 216f && wide.reminderArtwork <= 104f)
    }
}
