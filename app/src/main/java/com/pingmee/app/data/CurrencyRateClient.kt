package com.pingmee.app.data

import java.io.IOException
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject

data class CurrencyQuote(val base: String, val quote: String, val rate: Double, val date: LocalDate?)

class CurrencyRateClient {
    // Keep app credentials, entered amounts and account state out of the provider request.
    private val http = OkHttpClient.Builder()
        .followRedirects(false)
        .retryOnConnectionFailure(false)
        .callTimeout(8, TimeUnit.SECONDS)
        .build()

    suspend fun latest(base: String, quote: String): CurrencyQuote {
        require(base in supported && quote in supported)
        if (base == quote) return CurrencyQuote(base, quote, 1.0, null)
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
                            parse(base, quote, source.readUtf8())
                        }
                    })
                }
            })
        }
    }

    internal companion object {
        val supported = setOf(
            "INR", "USD", "EUR", "GBP", "JPY", "AED", "CAD", "AUD", "SGD", "CHF", "CNY", "HKD", "SAR",
            "NZD", "ZAR", "KRW", "THB", "IDR", "MYR", "SEK", "NOK", "DKK", "BRL", "MXN", "PLN", "TRY",
        )

        fun parse(base: String, quote: String, json: String): CurrencyQuote {
            val row = JSONObject(json)
            require(row.opt("base") == base && row.opt("quote") == quote)
            val rate = (row.opt("rate") as? Number)?.toDouble()
            require(rate != null && rate.isFinite() && rate > 0)
            val date = LocalDate.parse(row.getString("date"))
            require(date.year in 1..9999)
            return CurrencyQuote(base, quote, rate, date)
        }
    }
}
