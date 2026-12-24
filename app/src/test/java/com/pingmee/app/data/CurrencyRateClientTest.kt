package com.pingmee.app.data

import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.DateTimeParseException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class CurrencyRateClientTest {
    private val fixture = """{"base":"USD","quote":"INR","date":"2024-02-29","rate":83.25}"""

    @Test fun checksPairRateAndDate() {
        fun parse(json: String) = CurrencyRateClient.parse("USD", "INR", json)
        assertEquals(CurrencyQuote("USD", "INR", BigDecimal("83.25"), LocalDate.of(2024, 2, 29)), parse(fixture))
        assertThrows(IllegalArgumentException::class.java) { parse(fixture.replace("INR", "EUR")) }
        assertThrows(IllegalArgumentException::class.java) { parse(fixture.replace("83.25", "0")) }
        assertThrows(IllegalArgumentException::class.java) { parse(fixture.replace("83.25", "\"83.25\"")) }
        assertThrows(DateTimeParseException::class.java) { parse(fixture.replace("2024", "2025")) }
    }

    @Test fun inverseCacheDoesNotMasqueradeAsDirectQuote() {
        val today = LocalDate.of(2024, 2, 29)
        val direct = CurrencyQuote("USD", "INR", BigDecimal("80"), today)
        val cache = object : CurrencyRateCache {
            override fun read(base: String, quote: String): Pair<CurrencyQuote, Long>? =
                if (base == "USD" && quote == "INR") direct to 1_000L else null
            override fun write(quote: CurrencyQuote, fetchedAtMillis: Long) = Unit
        }
        val client = CurrencyRateClient(cache, nowMillis = { 2_000L }, today = { today })
        assertNull(client.cached("INR", "USD", allowInverse = false))
        val fallback = requireNotNull(client.cached("INR", "USD"))
        assertEquals(BigDecimal("0.0125"), fallback.quote.rate)
        assertEquals(today, fallback.quote.date)
        assertTrue(!fallback.stale)
        assertEquals(direct, client.cached("USD", "INR", allowInverse = false)?.quote)
    }

    @Test fun identityConversionIsLocal() = runBlocking {
        assertEquals(CurrencyQuote("INR", "INR", BigDecimal.ONE, null), CurrencyRateClient().latest("INR", "INR"))
    }
}
