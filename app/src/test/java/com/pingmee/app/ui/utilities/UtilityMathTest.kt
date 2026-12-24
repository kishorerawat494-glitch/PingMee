package com.pingmee.app.ui.utilities

import java.math.BigDecimal
import java.util.Locale
import org.junit.Assert.assertNull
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

    @Test fun arithmeticPreservesDecimalPrecisionAndChaining() {
        assertEquals("1000000000000001", evaluate("9 9 9 9 9 9 9 9 9 9 9 9 9 9 9 + 2 ="))
        assertEquals("0.02", evaluate("0 . 1 × 0 . 2 ="))
        assertEquals("0.3", evaluate("0 . 1 + 0 . 2 ="))
        assertEquals("0.1", evaluate("0 . 3 − 0 . 2 ="))
        assertEquals("Error", evaluate("4 ÷ 0 ="))
        assertEquals(BigDecimal("0.02"), multiplyExactCurrency(BigDecimal("0.1"), BigDecimal("0.2")))
        assertEquals("1000000000000000.1", displayExactDecimal(BigDecimal("1000000000000000.1")))
        assertNull(multiplyExactCurrency(BigDecimal("1E+308"), BigDecimal.TEN))
        assertNull(parseExactDecimal("1e2147483647"))
    }

    @Test fun normalizedPastesPreserveGroupingAndDecimalDigits() {
        assertEquals("1200.50", normalizeDecimalInput("1,200.50", Locale.US))
        assertEquals("1200.50", normalizeDecimalInput("1.200,50", Locale.GERMANY))
        assertEquals("120000.50", normalizeDecimalInput("1,20,000.50", Locale.US))
        assertEquals("1200.50", normalizeDecimalInput("1\u202f200,50", Locale.FRANCE))
        assertEquals("1.2", normalizeDecimalInput("1,2", Locale.GERMANY))
        assertEquals("1200", normalizeDecimalInput("1,200", Locale.US))
        assertEquals("-1.25", normalizeDecimalInput("−١٫٢٥", Locale.forLanguageTag("ar")))
        assertEquals("1200.50", normalizeDecimalInput("١٬٢٠٠٫٥٠", Locale.forLanguageTag("ar")))
        assertNull(parseExactDecimal(normalizeDecimalInput("1,2,3.4", Locale.US)))
        assertNull(parseExactDecimal(normalizeDecimalInput("1 2", Locale.FRANCE)))
        assertNull(parseExactDecimal(normalizeDecimalInput("1".repeat(129), Locale.US)))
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
