package com.pingmee.app.data

import android.net.Uri
import java.io.IOException
import java.net.URI
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.json.JSONTokener

class SupabaseClient(baseUrl: String, private val publishableKey: String) {
    private val origin = URI(baseUrl.trim()).also {
        require(it.scheme == "https" && it.host != null && it.userInfo == null)
        require(it.rawPath in listOf("", "/") && it.rawQuery == null && it.rawFragment == null)
        require(publishableKey.isNotEmpty() && publishableKey.none { c -> c.isWhitespace() || Character.isISOControl(c) })
        require(!publishableKey.startsWith("sb_secret_")) { "Use a public Supabase key for Android" }
    }

    val projectOrigin: String = origin.toString().trimEnd('/')

    internal fun authUri(path: String): Uri = Uri.parse(endpoint(path).toString())

    suspend fun get(path: String, accessToken: String? = null): Any? =
        request("GET", path, null, accessToken)

    suspend fun post(path: String, body: JSONObject, accessToken: String? = null): Any? =
        request("POST", path, body, accessToken)

    suspend fun updateUser(body: JSONObject, accessToken: String): Any? =
        request("PUT", "/auth/v1/user", body, accessToken)

    suspend fun familyCover(groupId: String, accessToken: String, image: ByteArray? = null): ByteArray? {
        val id = java.util.UUID.fromString(groupId).toString()
        val path = "pingmee-family-photos/$id/cover.webp"
        if (image == null) return request("GET", "/storage/v1/object/authenticated/$path", null, accessToken) as ByteArray
        require(image.size in 1..262144)
        request("POST", "/storage/v1/object/$path", null, accessToken, image)
        return null
    }

    private fun endpoint(path: String): URI {
        val relative = URI(path)
        require(!relative.isAbsolute && relative.rawAuthority == null && relative.rawFragment == null)
        require(relative.path.split('/').none { it == "." || it == ".." })
        require(relative.path.startsWith("/auth/v1/") ||
            relative.path.startsWith("/rest/v1/rpc/") || relative.path.startsWith("/functions/v1/") ||
            relative.path.startsWith("/storage/v1/object/"))
        return origin.resolve(relative)
    }

    private suspend fun request(method: String, path: String, body: JSONObject?, accessToken: String?, image: ByteArray? = null): Any? =
        withContext(Dispatchers.IO) {
            val connection = endpoint(path).toURL().openConnection() as HttpsURLConnection
            try {
                connection.requestMethod = method
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 10_000
                connection.readTimeout = 10_000
                connection.setRequestProperty("apikey", publishableKey)
                val downloading = method == "GET" && path.startsWith("/storage/v1/object/")
                connection.setRequestProperty("Accept", if (downloading) "image/webp" else "application/json")
                if (accessToken != null) {
                    require(accessToken.isNotBlank() && accessToken.length <= 12000 &&
                        accessToken.none { it.isWhitespace() || Character.isISOControl(it) })
                    connection.setRequestProperty("Authorization", "Bearer $accessToken")
                }
                if (body != null || image != null) {
                    val bytes = image ?: body.toString().toByteArray(Charsets.UTF_8)
                    connection.doOutput = true
                    if (image != null) connection.setRequestProperty("x-upsert", "true")
                    connection.setRequestProperty("Content-Type", if (image != null) "image/webp" else "application/json; charset=utf-8")
                    connection.setFixedLengthStreamingMode(bytes.size)
                    connection.outputStream.use { it.write(bytes) }
                }
                val status = connection.responseCode
                if (status == 422 && path == "/auth/v1/signup" && body?.has("email") == false) {
                    val disabled = runCatching {
                        connection.errorStream?.bufferedReader()?.use { reader ->
                            val buffer = CharArray(2048)
                            var read = 0
                            while (read < buffer.size) {
                                val count = reader.read(buffer, read, buffer.size - read)
                                if (count <= 0) break
                                read += count
                            }
                            read > 0 && JSONObject(String(buffer, 0, read)).optString("error_code") == "anonymous_provider_disabled"
                        }
                    }.getOrNull()
                    if (disabled == true) throw GuestSignInDisabled()
                }
                if (status !in 200..299) throw SupabaseHttpException(status)
                if (status == 204 || status == 205) return@withContext null
                val payload = connection.inputStream.use { stream ->
                    val output = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    while (true) {
                        val length = stream.read(buffer)
                        if (length < 0) break
                        if (output.size() + length > (if (downloading) 262144 else 1_048_576)) throw IOException("Supabase response exceeds local limit")
                        output.write(buffer, 0, length)
                    }
                    if (downloading) return@withContext output.toByteArray()
                    output.toString(Charsets.UTF_8.name())
                }
                if (payload.isBlank()) null else JSONTokener(payload).nextValue().takeUnless { it == JSONObject.NULL }
            } finally {
                connection.disconnect()
            }
        }
}

class GuestSignInDisabled : IOException("Anonymous sign-in disabled")
class SupabaseHttpException(val status: Int) : IOException("Supabase request failed (HTTP $status)")
