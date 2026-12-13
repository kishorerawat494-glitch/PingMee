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

    private fun issue(reply: () -> Pair<Int, String>): LiveTokenClient.Token {
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val req = chain.request()
            check(req.url.toString() == "https://example.invalid/functions/v1/pingmee-gemini-live-v2")
            check(req.header("Authorization") == "Bearer session")
            val buffer = Buffer()
            requireNotNull(req.body).writeTo(buffer)
            bodies.add(JSONObject(buffer.readUtf8()))
            val (code, payload) = reply()
            Response.Builder().protocol(Protocol.HTTP_1_1).request(req).message("fixture")
                .code(code).body(payload.toResponseBody()).build()
        }.build()
        try {
            val client = LiveTokenClient("https://example.invalid", "public", http)
            val identity = LiveTokenClient.Identity(owner, "session") { active }
            return runBlocking { client.take(identity, zone, Locale.forLanguageTag("hi-IN"), false) }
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

    @Test fun olderV2RetainsAuthenticatedReminderContext() {
        issue { if (bodies.size == 1) 400 to unsupported else 200 to success }
        assertEquals(2, bodies.size)
        val retry = bodies.last()
        assertFalse(retry.has("calendar_version") || retry.has("clock_format"))
        for (key in listOf("mode", "owner", "timezone", "locale", "protocol", "thinking_level", "announcement_version")) {
            assertEquals(bodies.first().getString(key), retry.getString(key))
        }
        assertEquals(owner, retry.getString("owner"))
        assertEquals(zone.id, retry.getString("timezone"))
        assertEquals("structured-v2", retry.getString("protocol"))
        assertEquals("native-v1", retry.getString("announcement_version"))
        OffsetDateTime.parse(retry.getString("current_datetime"))
    }

    @Test fun retryIsBoundedAndOnlyForExplicitFieldRejection() {
        assertThrows(IOException::class.java) { issue { 400 to unsupported } }
        assertEquals(2, bodies.size)
        for (response in listOf(401 to unsupported, 403 to unsupported, 503 to unsupported,
            400 to """{"error":"invalid_owner"}""", 400 to "bad", 200 to success.replace("4-live", "other"))) {
            bodies.clear()
            assertThrows(IOException::class.java) { issue { response } }
            assertEquals(1, bodies.size)
        }
    }

    @Test fun accountRequiredIsNotRetriedAsAClockFormatError() {
        assertThrows(LiveTokenClient.SignInRequired::class.java) {
            issue { 401 to """{"error":"sign_in_required"}""" }
        }
        assertEquals(1, bodies.size)
    }

    @Test fun revokedSessionCannotRetryOrUseReturnedToken() {
        for (reply in listOf(400 to unsupported, 200 to success)) {
            bodies.clear()
            active = true
            assertThrows(IOException::class.java) { issue { active = false; reply } }
            assertEquals(1, bodies.size)
        }
    }
}
