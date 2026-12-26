package com.pingmee.app.speak

import java.io.IOException
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class LiveTokenClientTest {
    private val owner = "12345678-90ab-cdef-1234-567890abcdef"
    private val zone = ZoneId.of("Asia/Kolkata")
    private val success = """{"model":"gemini-4-live","setup":{"model":"models/gemini-4-live"},"token":"auth_tokens/test"}"""
    private val unsupported = """{"error":"unknown_field"}"""
    private var active = true
    private val bodies = mutableListOf<JSONObject>()

    private fun issue(style: String = "Auto", reply: () -> Pair<Int, String>): LiveTokenClient.Token {
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val req = chain.request()
            check(req.url.toString() == "https://example.invalid/functions/v1/pingmee-gemini-live-v2")
            check(req.header("Authorization") == "Bearer session")
            val buffer = Buffer()
            check(requireNotNull(req.body).isOneShot())
            requireNotNull(req.body).writeTo(buffer)
            bodies.add(JSONObject(buffer.readUtf8()))
            val (code, payload) = reply()
            Response.Builder().protocol(Protocol.HTTP_1_1).request(req).message("fixture")
                .code(code).body(payload.toResponseBody()).build()
        }.build()
        try {
            val client = LiveTokenClient("https://example.invalid", "public", http) { true }
            val identity = LiveTokenClient.Identity(owner, "session") { active }
            return runBlocking { client.take(identity, zone, Locale.forLanguageTag("hi-IN"), false, style) }
        } finally {
            http.dispatcher.executorService.shutdown()
        }
    }

    @Test fun currentV2GetsClockAndRelativeCalendar() {
        assertEquals("auth_tokens/test", issue { 200 to success }.value)
        val body = bodies.single()
        assertEquals("12h", body.getString("clock_format"))
        assertEquals("relative-v1", body.getString("calendar_version"))
        assertEquals("hi-IN", body.getString("locale"))
        assertEquals("+05:30", OffsetDateTime.parse(body.getString("current_datetime")).offset.id)
    }

    @Test fun selectedVoiceStyleIsSentAndInvalidVoiceDoesNotMint() {
        for (style in listOf("Auto", "Kore", "Zephyr", "Leda", "Aoede", "Puck", "Charon", "Female", "Male")) {
            bodies.clear()
            issue(style) { 200 to success }
            assertEquals(style, bodies.single().getString("style"))
        }
        bodies.clear()
        assertThrows(IllegalArgumentException::class.java) { issue("unexpected") { 200 to success } }
        assertTrue(bodies.isEmpty())
    }

    @Test fun unsupportedContextFailsClosedWithoutDowngradingAuthenticatedV2() {
        val error = assertThrows(LiveTokenClient.AdmissionException::class.java) {
            issue { 400 to unsupported }
        }
        assertEquals(400, error.statusCode)
        assertEquals("unknown_field", error.errorCode)
        val body = bodies.single()
        assertEquals(owner, body.getString("owner"))
        assertEquals(zone.id, body.getString("timezone"))
        assertEquals("structured-v2", body.getString("protocol"))
        assertEquals("native-v1", body.getString("announcement_version"))
        assertEquals("relative-v1", body.getString("calendar_version"))
        assertEquals("12h", body.getString("clock_format"))
        OffsetDateTime.parse(body.getString("current_datetime"))
    }

    @Test fun admissionFailuresNeverRetryOrDowngrade() {
        for (response in listOf(400 to unsupported, 401 to unsupported, 403 to unsupported,
            503 to unsupported, 400 to """{"error":"invalid_owner"}""", 400 to "bad",
            200 to success.replace("models/gemini-4-live", "models/gemini-other"),
            200 to success.replace("gemini-4-live", "untrusted-model"))) {
            bodies.clear()
            assertThrows(IOException::class.java) { issue { response } }
            assertEquals(1, bodies.size)
        }
    }

    @Test fun validMatchingGeminiModelIsAccepted() {
        assertEquals("auth_tokens/test", issue { 200 to success.replace("gemini-4-live", "gemini-other") }.value)
        assertEquals(1, bodies.size)
    }

    @Test fun accountRequiredIsNotRetriedAsAClockFormatError() {
        assertThrows(LiveTokenClient.SignInRequired::class.java) {
            issue { 401 to """{"error":"sign_in_required"}""" }
        }
        assertThrows(LiveTokenClient.TrialExpired::class.java) {
            issue { 403 to """{"error":"guest_trial_expired"}""" }
        }
        assertEquals(2, bodies.size)
    }

    @Test fun upstreamBusyIsNotMisrepresentedAsUserQuota() {
        assertThrows(LiveTokenClient.ServiceDisabled::class.java) {
            issue { 429 to """{"error":"gemini_busy"}""" }
        }
        assertThrows(LiveTokenClient.ServiceDisabled::class.java) {
            issue { 429 to """{"error":"temporarily_unavailable"}""" }
        }
        assertThrows(LiveTokenClient.QuotaReached::class.java) {
            issue { 429 to """{"error":"quota_exceeded"}""" }
        }
        assertEquals(3, bodies.size)
    }

    @Test fun upstreamServiceFailuresAreNotUserNetworkErrors() {
        for (reason in listOf("gemini_key_or_model_access_denied", "gemini_setup_rejected",
            "gemini_unavailable", "usage_check_unavailable", "speak_disabled")) {
            assertThrows(LiveTokenClient.ServiceDisabled::class.java) {
                issue { 503 to JSONObject().put("error", reason).toString() }
            }
        }
        assertEquals(5, bodies.size)
    }

    @Test fun revokedSessionCannotRetryOrUseReturnedToken() {
        for (reply in listOf(400 to unsupported, 200 to success)) {
            bodies.clear()
            active = true
            assertThrows(IOException::class.java) { issue { active = false; reply } }
            assertEquals(1, bodies.size)
        }
    }

    @Test fun timeoutFailureDoesNotRetryTokenRequest() {
        var attempts = 0
        val http = OkHttpClient.Builder().addInterceptor {
            attempts += 1
            throw java.net.SocketTimeoutException("timeout")
        }.build()
        try {
            val client = LiveTokenClient("https://example.invalid", "public", http) { true }
            val identity = LiveTokenClient.Identity(owner, "session") { true }
            assertThrows(java.net.SocketTimeoutException::class.java) {
                runBlocking { client.take(identity, zone, Locale.US, true) }
            }
            assertEquals(1, attempts)
        } finally {
            http.dispatcher.executorService.shutdown()
        }
    }

    @Test fun preWireRouteFailuresCanRecoverExactlyOnce() {
        var attempts = 0
        var recovery = 0
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            attempts++
            if (attempts == 1) throw java.net.UnknownHostException("fixture first DNS failure")
            Response.Builder().protocol(Protocol.HTTP_1_1).request(chain.request())
                .message("fixture").code(200).body(success.toResponseBody()).build()
        }.build()
        try {
            val client = LiveTokenClient("https://example.invalid", "public", http) { true }
            val identity = LiveTokenClient.Identity(owner, "session") { true }
            val token = runBlocking {
                client.take(identity, zone, Locale.US, true, onPreflightRetry = { recovery++ })
            }
            assertEquals("auth_tokens/test", token.value)
            assertEquals(2, attempts)
            assertEquals(1, recovery)
        } finally {
            http.dispatcher.executorService.shutdown()
        }
    }

    @Test fun preWireRetryIsBoundedAndConsentIsRechecked() {
        var attempts = 0
        var consent = true
        val http = OkHttpClient.Builder().addInterceptor {
            attempts++
            throw java.net.ConnectException("fixture route failure")
        }.build()
        try {
            val client = LiveTokenClient("https://example.invalid", "public", http) { consent }
            val identity = LiveTokenClient.Identity(owner, "session") { true }
            assertThrows(java.net.ConnectException::class.java) {
                runBlocking { client.take(identity, zone, Locale.US, true) }
            }
            assertEquals(2, attempts)
            attempts = 0
            assertThrows(IOException::class.java) {
                runBlocking {
                    client.take(identity, zone, Locale.US, true, onPreflightRetry = { consent = false })
                }
            }
            assertEquals(1, attempts)
        } finally {
            http.dispatcher.executorService.shutdown()
        }
    }

    @Test fun retryPolicyNeverReplaysARequestThatMayHaveReachedServer() {
        for (failure in listOf(
            java.net.UnknownHostException(), java.net.ConnectException(), java.net.NoRouteToHostException(),
        )) {
            assertTrue(canRetryBeforeTokenRequest(failure, false))
            assertFalse(canRetryBeforeTokenRequest(failure, true))
        }
        for (failure in listOf(
            java.net.SocketTimeoutException(), java.io.EOFException(), javax.net.ssl.SSLException("fixture"),
            LiveTokenClient.AdmissionException(503, "fixture"),
        )) {
            assertFalse(canRetryBeforeTokenRequest(failure, false))
            assertFalse(canRetryBeforeTokenRequest(failure, true))
        }
    }

    @Test fun startupDiagnosticsExposeOnlyFixedFailureCategories() {
        assertEquals("dns", speakFailureCategory(java.net.UnknownHostException("private host")))
        assertEquals("route", speakFailureCategory(java.net.ConnectException("private address")))
        assertEquals("timeout", speakFailureCategory(java.net.SocketTimeoutException("private context")))
        assertEquals("tls", speakFailureCategory(javax.net.ssl.SSLException("private hostname")))
        assertEquals("http", speakFailureCategory(LiveTokenClient.AdmissionException(400, "private code")))
        assertEquals("io", speakFailureCategory(IOException("private payload")))
    }
}
