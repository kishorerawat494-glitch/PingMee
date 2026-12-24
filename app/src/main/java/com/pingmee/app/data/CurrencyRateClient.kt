package com.pingmee.app.data

import android.content.Context
import java.io.IOException
import java.math.BigDecimal
import java.math.MathContext
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject

data class CurrencyQuote(val base: String, val quote: String, val rate: BigDecimal, val date: LocalDate?)
data class CurrencyCachedQuote(val quote: CurrencyQuote, val fetchedAtMillis: Long, val stale: Boolean)

interface CurrencyRateCache {
    fun read(base: String, quote: String): Pair<CurrencyQuote, Long>?
    fun write(quote: CurrencyQuote, fetchedAtMillis: Long)
}

internal class SharedPreferencesCurrencyRateCache(context: Context) : CurrencyRateCache {
    private val prefs = context.applicationContext.getSharedPreferences("pingmee-currency-rates-v1", Context.MODE_PRIVATE)

    override fun read(base: String, quote: String): Pair<CurrencyQuote, Long>? {
        val raw = prefs.getString("$base:$quote", null) ?: return null
        return runCatching {
            val json = JSONObject(raw)
            val parsed = CurrencyRateClient.parse(base, quote, raw)
            val fetchedAt = json.getLong("fetchedAt")
            require(fetchedAt > 0L)
            parsed to fetchedAt
        }.getOrNull()
    }

    override fun write(quote: CurrencyQuote, fetchedAtMillis: Long) {
        val date = quote.date ?: return
        val payload = JSONObject()
            .put("base", quote.base)
            .put("quote", quote.quote)
            .put("rate", quote.rate)
            .put("date", date.toString())
            .put("fetchedAt", fetchedAtMillis)
            .toString()
        prefs.edit().putString("${quote.base}:${quote.quote}", payload).apply()
    }
}

class CurrencyRateClient(
    private val cache: CurrencyRateCache? = null,
    private val nowMillis: () -> Long = System::currentTimeMillis,
    private val today: () -> LocalDate = LocalDate::now,
) {
    constructor(context: Context) : this(SharedPreferencesCurrencyRateCache(context))

    // Keep app credentials, entered amounts and account state out of the provider request.
    private val http = OkHttpClient.Builder()
        .followRedirects(false)
        .retryOnConnectionFailure(false)
        .callTimeout(8, TimeUnit.SECONDS)
        .build()

    fun cached(base: String, quote: String, allowInverse: Boolean = true): CurrencyCachedQuote? {
        require(base in supported && quote in supported)
        val currentMs = nowMillis()
        val currentDay = today()
        if (base == quote) return CurrencyCachedQuote(CurrencyQuote(base, quote, BigDecimal.ONE, null), currentMs, stale = false)
        val store = cache ?: return null
        store.read(base, quote)?.let { (direct, fetchedAt) ->
            return CurrencyCachedQuote(direct, fetchedAt, isRateStale(direct.date, fetchedAt, currentDay, currentMs))
        }
        if (!allowInverse) return null
        store.read(quote, base)?.let { (inverse, fetchedAt) ->
            val invertedRate = invertRate(inverse.rate) ?: return null
            val derived = CurrencyQuote(base, quote, invertedRate, inverse.date)
            return CurrencyCachedQuote(derived, fetchedAt, isRateStale(derived.date, fetchedAt, currentDay, currentMs))
        }
        return null
    }

    fun isQuoteStale(quote: CurrencyQuote, fetchedAtMillis: Long? = null): Boolean =
        isRateStale(quote.date, fetchedAtMillis, today(), nowMillis())

    suspend fun latest(base: String, quote: String): CurrencyQuote {
        require(base in supported && quote in supported)
        if (base == quote) return CurrencyQuote(base, quote, BigDecimal.ONE, null)
        val request = Request.Builder()
            .url("https://api.frankfurter.dev/v2/rate/$base/$quote")
            .header("Cache-Control", "no-store")
            .build()
        return suspendCancellableCoroutine { continuation ->
            val call = http.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    continuation.resumeWith(Result.failure(e))
                }

                override fun onResponse(call: Call, response: Response) {
                    continuation.resumeWith(runCatching {
                        response.use {
                            if (!it.isSuccessful) throw IOException("Currency rate unavailable")
                            val source = it.body?.source() ?: throw IOException("Missing currency rate")
                            if (source.request(4097L)) throw IOException("Oversized currency rate")
                            parse(base, quote, source.readUtf8()).also { parsed ->
                                cache?.write(parsed, nowMillis())
                            }
                        }
                    })
                }
            })
        }
    }

    internal companion object {
        const val MAX_QUOTE_AGE_DAYS = 4L
        const val MAX_CACHE_AGE_MS = 72L * 60 * 60 * 1000L
        const val CLOCK_SKEW_TOLERANCE_MS = 60_000L

        val supported = setOf(
            "INR", "USD", "EUR", "GBP", "JPY", "AED", "CAD", "AUD", "SGD", "CHF", "CNY", "HKD", "SAR",
            "NZD", "ZAR", "KRW", "THB", "IDR", "MYR", "SEK", "NOK", "DKK", "BRL", "MXN", "PLN", "TRY",
        )

        fun invertRate(rate: BigDecimal): BigDecimal? {
            if (rate.signum() <= 0) return null
            return runCatching {
                BigDecimal.ONE.divide(rate, MathContext.DECIMAL128)
            }.getOrNull()?.takeIf { it.signum() > 0 }
        }

        fun isRateStale(
            quoteDate: LocalDate?,
            fetchedAtMillis: Long?,
            today: LocalDate,
            nowMillis: Long,
        ): Boolean {
            if (quoteDate == null) return false
            val ageDays = ChronoUnit.DAYS.between(quoteDate, today)
            if (ageDays > MAX_QUOTE_AGE_DAYS || ageDays < -1L) return true
            if (fetchedAtMillis != null) {
                val elapsed = nowMillis - fetchedAtMillis
                if (elapsed > MAX_CACHE_AGE_MS || elapsed < -CLOCK_SKEW_TOLERANCE_MS) return true
            }
            return false
        }

        fun parse(base: String, quote: String, json: String): CurrencyQuote {
            val row = JSONObject(json)
            require(row.opt("base") == base && row.opt("quote") == quote)
            val rate = (row.opt("rate") as? Number)?.toString()?.toBigDecimalOrNull()
            require(rate != null && rate.signum() > 0)
            require(rate.precision().toLong() - rate.scale() - 1L in -308L..308L)
            val date = LocalDate.parse(row.getString("date"))
            require(date.year in 1..9999)
            return CurrencyQuote(base, quote, rate, date)
        }
    }
}
