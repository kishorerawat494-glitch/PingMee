package com.pingmee.app.speak

import android.util.Log
import java.io.IOException
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject

class LiveTokenClient(
    projectUrl: String,
    private val publicKey: String,
    private val http: OkHttpClient,
) {
    class Identity(
        val userId: String,
        val accessToken: String,
        val owner: String = userId,
        internal val isCurrent: () -> Boolean,
    )
    internal class Token(val value: String, val setup: JSONObject)

    private val endpoint = projectUrl.toHttpUrl().let { root ->
        require(root.isHttps && root.username.isEmpty() && root.password.isEmpty())
        root.newBuilder().encodedPath("/functions/v1/pingmee-gemini-live-v2")
            .query(null).fragment(null).build()
    }

    // Each token is consumed once by its connection, including foreground standby.
    internal suspend fun take(identity: Identity, zone: ZoneId, locale: Locale, use24HourClock: Boolean): Token {
        if (!identity.isCurrent()) throw IOException("Speak identity changed")
        val body = JSONObject()
            .put("mode", "reminder")
            .put("owner", identity.userId)
            .put("timezone", zone.id)
            .put("current_datetime", ZonedDateTime.now(zone).toOffsetDateTime().toString())
            .put("clock_format", if (use24HourClock) "24h" else "12h")
            .put("locale", locale.toLanguageTag())
            .put("thinking_level", "MINIMAL")
            .put("protocol", "structured-v2")
            .put("announcement_version", "native-v1")
            .put("calendar_version", "relative-v1")
        return requestToken(identity, body)
    }

    internal class SignInRequired : IOException("Speak requires sign-in")
    internal class TrialExpired : IOException("Guest voice trial ended")
    internal class QuotaReached : IOException("Speak daily limit reached")
    internal class ServiceDisabled : IOException("Speak is temporarily unavailable")
    internal class AdmissionException(val statusCode: Int, val errorCode: String?) :
        IOException("Speak admission failed (HTTP $statusCode${errorCode?.let { ": $it" } ?: ""})")

    private suspend fun requestToken(identity: Identity, body: JSONObject): Token {
        val request = Request.Builder().url(endpoint)
            .header("apikey", publicKey)
            .header("Authorization", "Bearer ${identity.accessToken}")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()
        val bounded = http.newBuilder().followRedirects(false).followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .callTimeout(12, java.util.concurrent.TimeUnit.SECONDS).build()
        val token = suspendCancellableCoroutine<Token> { continuation ->
            val call = bounded.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    continuation.resumeWith(Result.failure(e))
                }

                override fun onResponse(call: Call, response: Response) {
                    continuation.resumeWith(runCatching { parse(response) })
                }
            })
        }
        if (!identity.isCurrent()) throw IOException("Speak identity changed")
        return token
    }

    private fun parse(resultResponse: Response): Token =
        resultResponse.use { response ->
            if (!response.isSuccessful) {
                val reason = response.body?.source()?.let { source ->
                    runCatching {
                        source.request(MAX_ERROR_BYTES)
                        val snippet = source.buffer.clone().readUtf8(minOf(source.buffer.size, MAX_ERROR_BYTES))
                        JSONObject(snippet).optString("error").takeIf { it.isNotBlank() }
                    }.getOrNull()
                }
                runCatching { Log.w(TAG, "Speak token request failed: status=${response.code} error=${reason ?: "unknown"}") }
                if (response.code == 401 && reason == "sign_in_required") throw SignInRequired()
                if (response.code == 403 && reason == "guest_trial_expired") throw TrialExpired()
                if (response.code == 429 || reason == "quota_exceeded" || reason == "gemini_busy") {
                    throw QuotaReached()
                }
                if (response.code == 503 && reason == "speak_disabled") {
                    throw ServiceDisabled()
                }
                throw AdmissionException(response.code, reason)
            }
            val source = response.body?.source() ?: throw IOException("Missing Speak admission")
            if (source.request(65_537L)) throw IOException("Oversized Speak admission")
            val result = JSONObject(source.readUtf8())
            val setup = result.getJSONObject("setup")
            val token = result.getString("token")
            val model = result.optString("model")
            if (!MODEL_PATTERN.matcher(model).matches() ||
                setup.optString("model") != "models/$model" ||
                !TOKEN.matcher(token).matches()
            ) throw IOException("Unexpected Speak admission")
            Token(token, setup)
        }

    private companion object {
        const val TAG = "PingMeeSpeak"
        const val MAX_ERROR_BYTES = 4_096L
        val MODEL_PATTERN = java.util.regex.Pattern.compile("gemini-[A-Za-z0-9._-]{1,64}")
        val TOKEN = java.util.regex.Pattern.compile("auth_tokens/[A-Za-z0-9._~+%=-]{1,4070}")
    }
}
