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
    fun keepsIndianDigitGroupingIntactWhileStillSplittingTwoDigitLists() {
        val items = listOf("fees 1,23,456", "rent 12,34,567", "₹1,23,45,678.50", "फीस १,२३,४५६", "12", "34")
        assertEquals(items, splitChecklistItems("fees 1,23,456, rent 12,34,567, ₹1,23,45,678.50, फीस १,२३,४५६, 12,34"))
        assertEquals(listOf("1,234,567", "Milk"), splitChecklistItems("1,234,567, Milk"))
    }

    @Test
    fun preservesItemsBeyondTheEditorLimitSoTheEditorCanRejectWithoutTruncation() {
        val items = (1..101).map { "Item $it" }
        assertEquals(items, splitChecklistItems(items.joinToString(",")))
        assertEquals(emptyList<String>(), splitChecklistItems(" ,\r\n,"))
    }
}
