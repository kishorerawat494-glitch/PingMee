package com.pingmee.app.ui.utilities

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UtilityMathTest {
    private fun evaluate(keys: String): String =
        keys.split(" ").fold(Calculation()) { state, key -> state.press(key) }.display

    @Test fun keypadSupportsChainingAndRecovery() {
        assertEquals("10", evaluate("2 + 4 = ="))
        assertEquals("15", evaluate("2 + 3 × 3 ="))
        assertEquals("6", evaluate("2 + × 3 ="))
        assertEquals("0.3", evaluate("0 . 1 + 0 . 2 ="))
        assertEquals("-0.12", evaluate("1 2 3 DEL ± %"))
        assertEquals("Error", evaluate("4 ÷ 0 ="))
        assertEquals("7", evaluate("4 ÷ 0 = 7"))
        assertEquals("0", evaluate("2 + 3 AC"))
    }

    @Test fun conversionsRespectUnitsAndBounds() {
        assertEquals(1.0, convertUnit(2.54, "Length", "cm", "in"), 1e-9)
        assertEquals(1.024, convertUnit(1.0, "Data", "KiB", "KB"), 1e-9)
        assertEquals(0.0, convertUnit(32.0, "Temperature", "°F", "°C"), 1e-9)
        assertTrue(convertUnit(-274.0, "Temperature", "°C", "K").isNaN())
        assertTrue(convertUnit(-1.0, "Time", "s", "min").isNaN())
        assertTrue(convertUnit(Double.POSITIVE_INFINITY, "Area", "m²", "ft²").isNaN())
        for ((category, units) in converterUnits) {
            for (a in units.keys) for (b in units.keys) {
                val value = convertUnit(42.5, category, a, b)
                assertEquals(42.5, convertUnit(value, category, b, a), 1e-8)
            }
        }
    }

    @Test fun reorderPreservesChecksByTextAndOccurrence() {
        assertEquals("1,3", reorderedChecks("Coffee\r\nMilk\r\nCoffee", setOf(1, 2), "Coffee\nMilk\nBread\nCoffee"))
        assertEquals("0", reorderedChecks("A\nB\nC", setOf(1), "B\nC\nA"))
        assertEquals("", reorderedChecks("Milk", setOf(0), "Water"))
    }
}
