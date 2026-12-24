package com.pingmee.app.ui.utilities

import java.math.BigDecimal
import java.math.MathContext
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs

internal val converterUnits = linkedMapOf(
    "Length" to mapOf("mm" to 0.001, "cm" to 0.01, "m" to 1.0, "km" to 1000.0,
        "in" to 0.0254, "ft" to 0.3048, "yd" to 0.9144, "mi" to 1609.344),
    "Area" to mapOf("cm²" to 0.0001, "m²" to 1.0, "km²" to 1e6, "ft²" to 0.09290304,
        "yd²" to 0.83612736, "acre" to 4046.8564224, "ha" to 10000.0),
    "Volume" to mapOf("mL" to 0.001, "L" to 1.0, "m³" to 1000.0, "US gal" to 3.785411784,
        "US fl oz" to 0.0295735295625),
    "Mass" to mapOf("mg" to 1e-6, "g" to 0.001, "kg" to 1.0, "t" to 1000.0,
        "oz" to 0.028349523125, "lb" to 0.45359237),
    "Temperature" to mapOf("°C" to 1.0, "°F" to 1.0, "K" to 1.0),
    "Speed" to mapOf("m/s" to 1.0, "km/h" to 1 / 3.6, "mph" to 0.44704, "knot" to 1.852 / 3.6),
    "Time" to mapOf("s" to 1.0, "min" to 60.0, "h" to 3600.0, "day" to 86400.0, "week" to 604800.0),
    "Data" to mapOf("B" to 1.0, "KB" to 1e3, "MB" to 1e6, "GB" to 1e9, "TB" to 1e12,
        "KiB" to 1024.0, "MiB" to 1048576.0, "GiB" to 1073741824.0),
)

internal fun convertUnit(amount: Double, category: String, from: String, to: String): Double {
    val units = converterUnits[category] ?: return Double.NaN
    if (!amount.isFinite() || from !in units || to !in units) return Double.NaN
    val normalized = if (amount == 0.0) 0.0 else amount
    if (category != "Temperature") {
        if (normalized < 0.0) return Double.NaN
        if (from == to) return normalized
        val converted = normalized * (units.getValue(from) / units.getValue(to))
        return if (converted.isFinite()) (if (converted == 0.0) 0.0 else converted) else Double.NaN
    }
    val kelvin = when (from) {
        "°F" -> (normalized - 32.0) * 5.0 / 9.0 + 273.15
        "°C" -> normalized + 273.15
        else -> normalized
    }
    // Only °F -> K conversion near -459.67 °F can produce tiny IEEE-754 negative noise.
    val tolerance = if (from == "°F") -1e-9 else 0.0
    if (!kelvin.isFinite() || kelvin < tolerance) return Double.NaN
    if (from == to) return normalized
    val clampedKelvin = if (kelvin <= 0.0) 0.0 else kelvin
    val celsius = clampedKelvin - 273.15
    val converted = when (to) {
        "°F" -> celsius * 9.0 / 5.0 + 32.0
        "°C" -> celsius
        else -> clampedKelvin
    }
    return if (converted.isFinite()) (if (converted == 0.0) 0.0 else converted) else Double.NaN
}

private val DECIMAL_INPUT_REGEX = Regex("[+-]?(?:\\d+(?:\\.\\d*)?|\\.\\d+)(?:[eE][+-]?\\d+)?")

internal fun isDecimalSyntax(raw: String): Boolean = DECIMAL_INPUT_REGEX.matches(raw.trim())

internal fun parseDecimalInput(raw: String): Double? {
    val trimmed = raw.trim()
    if (!DECIMAL_INPUT_REGEX.matches(trimmed)) return null
    val parsed = trimmed.toDoubleOrNull() ?: return null
    if (!parsed.isFinite()) return null
    return if (parsed == 0.0) 0.0 else parsed
}

internal fun displayNumber(value: Double): String {
    if (!value.isFinite()) return "Error"
    if (value == 0.0) return "0"
    val rounded = BigDecimal.valueOf(value).round(MathContext(12)).stripTrailingZeros()
    if (rounded.compareTo(BigDecimal.ZERO) == 0) return "0"
    return if (abs(value) in 0.000001..999999999999.0) rounded.toPlainString() else rounded.toString()
}

/** Canonical decimal syntax for exact calculator/currency arithmetic. Bounds prevent giant exponents. */
internal fun parseExactDecimal(raw: String): BigDecimal? {
    val trimmed = raw.trim()
    if (trimmed.length > 128 || !DECIMAL_INPUT_REGEX.matches(trimmed)) return null
    val number = trimmed.toBigDecimalOrNull() ?: return null
    if (number.signum() == 0) return BigDecimal.ZERO
    val adjustedExponent = number.precision().toLong() - number.scale() - 1L
    return number.takeIf { adjustedExponent in -308L..308L }
}

/** Normalize a localized paste without treating every grouping comma as a decimal point. */
internal fun normalizeDecimalInput(raw: String, locale: Locale): String {
    val symbols = DecimalFormatSymbols.getInstance(locale)
    var clean = raw.trim().map { ch ->
        when {
            ch == '\u2212' -> '-'
            ch == '\u066b' -> '.'
            ch == '\u066c' -> ','
            else -> ch.digitToIntOrNull()?.digitToChar() ?: ch
        }
    }.joinToString("")
    fun validGrouping(integer: String, delimiter: Char): Boolean {
        val parts = integer.removePrefix("+").removePrefix("-").split(delimiter)
        if (parts.size < 2 || parts.first().length !in 1..3) return false
        if (parts.any { it.isEmpty() || !it.all(Char::isDigit) }) return false
        // Western grouping or Indian 3,2,2... grouping; never guess malformed separators.
        return parts.drop(1).all { it.length == 3 } ||
            (parts.last().length == 3 && parts.drop(1).dropLast(1).all { it.length == 2 })
    }
    // Whitespace grouping is valid only in the integer portion, in supported group sizes.
    clean = clean.replace('\u00a0', ' ').replace('\u202f', ' ')
    if (' ' in clean) {
        val integer = clean.substringBefore('.').substringBefore(',')
        if (validGrouping(integer, ' ') && clean.drop(integer.length).none { it == ' ' }) {
            clean = clean.replace(" ", "")
        }
    }
    if ('.' in clean && ',' in clean) {
        val decimal = if (clean.lastIndexOf('.') > clean.lastIndexOf(',')) '.' else ','
        val grouping = if (decimal == '.') ',' else '.'
        val integer = clean.substringBeforeLast(decimal)
        val fraction = clean.substringAfterLast(decimal)
        if (fraction.all(Char::isDigit) && validGrouping(integer, grouping)) {
            clean = integer.replace(grouping.toString(), "") + "." + fraction
        }
    } else if (',' in clean) {
        clean = if (symbols.decimalSeparator == ',' && clean.count { it == ',' } == 1) {
            clean.replace(',', '.')
        } else if (validGrouping(clean, ',')) {
            clean.replace(",", "")
        } else if (clean.count { it == ',' } == 1) {
            // Accept a decimal comma on international keyboards as well.
            clean.replace(',', '.')
        } else clean
    } else if (clean.count { it == '.' } > 1 && validGrouping(clean, '.')) {
        clean = clean.replace(".", "")
    }
    return clean.take(129)
}

internal fun displayExactDecimal(value: BigDecimal): String {
    if (value.signum() == 0) return "0"
    val rounded = value.round(MathContext.DECIMAL128).stripTrailingZeros()
    val exponent = rounded.precision().toLong() - rounded.scale() - 1L
    if (exponent !in -308L..308L) return "Error"
    return if (exponent in -6L..15L) rounded.toPlainString() else rounded.toString()
}

internal fun multiplyExactCurrency(value: BigDecimal, rate: BigDecimal): BigDecimal? =
    runCatching { value.multiply(rate, MathContext.DECIMAL128) }.getOrNull()
        ?.takeIf { displayExactDecimal(it) != "Error" }

internal data class Calculation(
    val display: String = "0",
    val expression: String = "",
    val left: BigDecimal? = null,
    val operator: String = "",
    val right: BigDecimal? = null,
    val fresh: Boolean = true,
) {
    fun press(key: String): Calculation {
        if (key == "AC") return Calculation()
        val digit = key.length == 1 && (key[0].isDigit() || key == ".")
        val number = parseExactDecimal(display) ?: return if (digit) Calculation().press(key) else Calculation()
        if (digit) {
            if (fresh) {
                val initial = if (left == null) Calculation() else this
                return initial.copy(display = if (key == ".") "0." else key, fresh = false)
            }
            if ('E' in display || (key == "." && '.' in display) || display.length >= 15) return this
            val prefix = if (display == "0" && key != ".") "" else display
            return copy(display = prefix + key)
        }
        if (key == "DEL") {
            if (fresh || 'E' in display) return this
            return copy(display = display.dropLast(1).takeIf { parseExactDecimal(it) != null } ?: "0")
        }
        if (key == "±" || key == "%") {
            val value = displayExactDecimal(if (key == "±") number.negate() else number.movePointLeft(2))
            return (if (left == null) Calculation() else this).copy(display = value, fresh = false)
        }
        val a = left ?: number
        val b = right ?: number
        val result = runCatching {
            when (operator) {
                "+" -> a.add(b, MathContext.DECIMAL128)
                "−" -> a.subtract(b, MathContext.DECIMAL128)
                "×" -> a.multiply(b, MathContext.DECIMAL128)
                "÷" -> a.divide(b, MathContext.DECIMAL128)
                else -> number
            }
        }.getOrNull()
        if (key == "=") {
            if (operator.isEmpty()) return this
            return Calculation(
                result?.let(::displayExactDecimal) ?: "Error",
                "${displayExactDecimal(a)} $operator ${displayExactDecimal(b)} =",
                operator = operator, right = b,
            )
        }
        if (key !in setOf("+", "−", "×", "÷")) return this
        val base = if (left != null && !fresh) result ?: return Calculation("Error") else a
        val formatted = displayExactDecimal(base)
        if (formatted == "Error") return Calculation("Error")
        return Calculation(formatted, "$formatted $key", base, key)
    }
}
// Repeated labels match in occurrence order, so moving one item never checks a different item.
internal fun reorderedChecks(previous: String, checked: Set<Int>, content: String): String {
    val positions = mutableMapOf<String, ArrayDeque<Int>>()
    previous.lines().forEachIndexed { index, text -> positions.getOrPut(text.trim()) { ArrayDeque() }.addLast(index) }
    return content.lines().mapIndexedNotNull { index, line ->
        val oldIndex = positions[line.trim()]?.removeFirstOrNull()
        index.takeIf { oldIndex != null && oldIndex in checked }
    }.joinToString(",")
}
