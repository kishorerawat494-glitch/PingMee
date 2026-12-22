package com.pingmee.app.ui.utilities

import org.junit.Assert.assertEquals
import org.junit.Test

class ChecklistTextTest {
    @Test
    fun splitsCommaSeparatedAndMultilineGroceries() {
        assertEquals(
            listOf("Milk", "Bread", "Eggs", "Rice", "दही"),
            splitChecklistItems(" Milk, Bread\r\n\r\nEggs,,Rice， दही "),
        )
    }

    @Test
    fun keepsGroupedNumbersAndCanConvertTwiceWithoutChanges() {
        val items = listOf("Paid ₹1,200", "mangoes", "12", "34", "दही १,२०० ग्राम")
        assertEquals(items, splitChecklistItems("Paid ₹1,200, mangoes, 12,34, दही १,२०० ग्राम"))
        assertEquals(items, splitChecklistItems(items.joinToString("\n")))
    }

    @Test
    fun preservesItemsBeyondTheEditorLimitSoTheEditorCanRejectWithoutTruncation() {
        val items = (1..101).map { "Item $it" }
        assertEquals(items, splitChecklistItems(items.joinToString(",")))
        assertEquals(emptyList<String>(), splitChecklistItems(" ,\r\n,"))
    }
}
