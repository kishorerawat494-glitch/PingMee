package com.pingmee.app.speak

import java.io.IOException
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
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
    private val allowed: suspend (Identity) -> Boolean,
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

    private suspend fun requireAdmission(identity: Identity) {
        currentCoroutineContext().ensureActive()
        if (!allowed(identity) || !identity.isCurrent()) throw IOException("Speak admission changed")
        currentCoroutineContext().ensureActive()
    }

    // Minting consumes a quota hold. Never cache, prefetch or retry a token.
    internal suspend fun take(identity: Identity, zone: ZoneId, locale: Locale, use24HourClock: Boolean, voiceStyle: String = "Auto"): Token {
        require(voiceStyle in VOICE_STYLES) { "Unsupported Speak voice" }
        requireAdmission(identity)
        val started = System.nanoTime()
        val body = JSONObject()
            .put("mode", "reminder")
            .put("style", voiceStyle)
            .put("owner", identity.userId)
            .put("timezone", zone.id)
            .put("current_datetime", ZonedDateTime.now(zone).toOffsetDateTime().toString())
            .put("clock_format", if (use24HourClock) "24h" else "12h")
            .put("locale", locale.toLanguageTag())
            .put("thinking_level", "MINIMAL")
            .put("protocol", "structured-v2")
            .put("announcement_version", "native-v1")
            .put("calendar_version", "relative-v1")
        val token = requestToken(identity, body)
        requireAdmission(identity)
        if (System.nanoTime() - started >= 16_000_000_000L) throw IOException("Stale Speak admission")
        return token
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
            .callTimeout(16, java.util.concurrent.TimeUnit.SECONDS).build()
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
                if (response.code == 401 && reason == "sign_in_required") throw SignInRequired()
                if (response.code == 403 && reason == "guest_trial_expired") throw TrialExpired()
                // Product quota and upstream throttling are distinct. A busy
                // Gemini/provider is not a user's daily reminder limit.
                if (response.code == 429 && reason == "quota_exceeded") throw QuotaReached()
                if (response.code == 429 || response.code in 500..599) throw ServiceDisabled()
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
        const val MAX_ERROR_BYTES = 4_096L
        val VOICE_STYLES = setOf("Auto", "Kore", "Zephyr", "Leda", "Aoede", "Puck", "Charon", "Female", "Male")
        val MODEL_PATTERN = java.util.regex.Pattern.compile("gemini-[A-Za-z0-9._-]{1,64}")
        val TOKEN = java.util.regex.Pattern.compile("auth_tokens/[A-Za-z0-9._~+%=-]{1,4070}")
    }
}
