package com.pingmee.app.data

import java.time.LocalDate
import java.time.format.DateTimeParseException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class CurrencyRateClientTest {
    private val fixture = """{"base":"USD","quote":"INR","date":"2024-02-29","rate":83.25}"""

    @Test fun checksPairRateAndDate() {
        fun parse(json: String) = CurrencyRateClient.parse("USD", "INR", json)
        assertEquals(CurrencyQuote("USD", "INR", 83.25, LocalDate.of(2024, 2, 29)), parse(fixture))
        assertThrows(IllegalArgumentException::class.java) { parse(fixture.replace("INR", "EUR")) }
        assertThrows(IllegalArgumentException::class.java) { parse(fixture.replace("83.25", "0")) }
        assertThrows(IllegalArgumentException::class.java) { parse(fixture.replace("83.25", "\"83.25\"")) }
        assertThrows(DateTimeParseException::class.java) { parse(fixture.replace("2024", "2025")) }
    }

    @Test fun identityConversionIsLocal() = runBlocking {
        assertEquals(CurrencyQuote("INR", "INR", 1.0, null), CurrencyRateClient().latest("INR", "INR"))
    }
}
