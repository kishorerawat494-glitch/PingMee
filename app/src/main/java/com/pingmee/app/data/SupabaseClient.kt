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

    suspend fun get(path: String, accessToken: String? = null, onServerTime: ((Long) -> Unit)? = null): Any? =
        request("GET", path, null, accessToken, onServerTime = onServerTime)

    suspend fun post(path: String, body: JSONObject, accessToken: String? = null): Any? =
        request("POST", path, body, accessToken)

    suspend fun updateUser(body: JSONObject, accessToken: String): Any? =
        request("PUT", "/auth/v1/user", body, accessToken)

    suspend fun familyCover(groupId: String, accessToken: String, image: ByteArray? = null): ByteArray? {
        val id = java.util.UUID.fromString(groupId).toString()
        if (image != null) {
            require(image.size in 1..262_144)
            val result = post(
                "/functions/v1/pingmee-media-url?upload=family_cover",
                JSONObject().put("action", "family_cover_upload").put("group_id", id)
                    .put("webp_base64", android.util.Base64.encodeToString(image, android.util.Base64.NO_WRAP or android.util.Base64.URL_SAFE)),
                accessToken,
            ) as? JSONObject ?: throw IOException("Invalid cover response")
            if (!result.optBoolean("ok") || result.optString("key") != "family-covers/$id/cover.webp") {
                throw IOException("Cover upload was not confirmed")
            }
            return null
        }
        val presigned = post(
            "/functions/v1/pingmee-media-url",
            JSONObject().put("action", "family_cover_download").put("group_id", id),
            accessToken,
        ) as? JSONObject ?: throw IOException("Invalid media URL response")
        val url = presigned.optString("url").takeIf { it.isNotBlank() } ?: throw IOException("Missing media URL")
        return try {
            r2Request("GET", url, null, maxBytes = 262_144)
        } catch (e: SupabaseHttpException) {
            if (e.status != 404 || !presigned.optBoolean("legacy")) throw e
            request("GET", "/storage/v1/object/authenticated/pingmee-family-photos/$id/cover.webp", null, accessToken) as ByteArray
        }
    }

    suspend fun profilePhoto(accessToken: String, image: ByteArray? = null): ByteArray? {
        if (image == null) {
            val presigned = post(
                "/functions/v1/pingmee-media-url",
                JSONObject().put("action", "profile_photo_download"),
                accessToken,
            ) as? JSONObject ?: throw IOException("Invalid media URL response")
            val url = presigned.optString("url").takeIf { it.isNotBlank() } ?: throw IOException("Missing media URL")
            return try {
                r2Request("GET", url, null, maxBytes = 262_144)
            } catch (e: SupabaseHttpException) {
                if (e.status == 404) null else throw e
            }
        }
        require(image.size in 1..262_144)
        val encoded = android.util.Base64.encodeToString(
            image,
            android.util.Base64.NO_WRAP or android.util.Base64.URL_SAFE,
        )
        val result = post(
            "/functions/v1/pingmee-media-url?upload=profile_photo",
            JSONObject().put("action", "profile_photo_upload").put("data", encoded),
            accessToken,
        ) as? JSONObject ?: throw IOException("Invalid profile photo upload response")
        val key = result.optString("key")
        if (!key.startsWith("profile-photos/") || !key.endsWith("/avatar.webp") ||
            result.optString("content_type") != "image/webp" || result.optInt("bytes") <= 0
        ) {
            throw IOException("Profile photo upload was not confirmed")
        }
        return null
    }

    suspend fun deleteProfilePhoto(accessToken: String) {
        val response = post(
            "/functions/v1/pingmee-media-url",
            JSONObject().put("action", "profile_photo_delete"),
            accessToken,
        ) as? JSONObject ?: throw IOException("Invalid profile photo delete response")
        if (!response.optBoolean("ok")) throw IOException("Profile photo deletion was not confirmed")
    }

    suspend fun deleteFamilyCover(groupId: String, accessToken: String) {
        val id = java.util.UUID.fromString(groupId).toString()
        val response = post(
            "/functions/v1/pingmee-media-url",
            JSONObject().put("action", "family_cover_delete").put("group_id", id),
            accessToken,
        ) as? JSONObject ?: throw IOException("Invalid family cover delete response")
        if (!response.optBoolean("ok")) throw IOException("Family cover deletion was not confirmed")
    }

    suspend fun fetchR2MediaBytes(presignedUrl: String, maxBytes: Int = 131_072): ByteArray {
        require(maxBytes in 1..131_072)
        return requireNotNull(r2Request("GET", presignedUrl, null, maxBytes))
    }

    private suspend fun r2Request(method: String, presignedUrl: String, payload: ByteArray?, maxBytes: Int): ByteArray? =
        withContext(Dispatchers.IO) {
            val uri = URI(presignedUrl)
            require(
                uri.scheme == "https" && uri.userInfo == null && uri.rawFragment == null &&
                    uri.port in listOf(-1, 443) &&
                    uri.host?.matches(R2_HOST_REGEX) == true,
            )
            require(maxBytes in 1..262_144)
            val connection = uri.toURL().openConnection() as HttpsURLConnection
            try {
                connection.requestMethod = method
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 10_000
                connection.readTimeout = 15_000
                if (payload != null) {
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", "image/webp")
                    connection.setFixedLengthStreamingMode(payload.size)
                    connection.outputStream.use { it.write(payload) }
                } else {
                    connection.setRequestProperty("Accept", "image/webp")
                }
                val status = connection.responseCode
                if (status !in 200..299) {
                    drainErrorStream(connection)
                    throw SupabaseHttpException(status)
                }
                if (payload != null || status == 204 || status == 205) return@withContext null
                connection.inputStream.use { stream ->
                    val output = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    while (true) {
                        val length = stream.read(buffer)
                        if (length < 0) break
                        if (output.size() + length > maxBytes) throw IOException("R2 media exceeds local limit")
                        output.write(buffer, 0, length)
                    }
                    output.toByteArray()
                }
            } finally {
                connection.disconnect()
            }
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

    private suspend fun request(
        method: String,
        path: String,
        body: JSONObject?,
        accessToken: String?,
        image: ByteArray? = null,
        onServerTime: ((Long) -> Unit)? = null,
    ): Any? =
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
                if (status !in 200..299) {
                    // Only known optional rollout RPCs need to distinguish a schema miss.
                    // Read a bounded code, not the error message or other private response details.
                    val code = if (status == 404 && (
                            path == "/rest/v1/rpc/pingmee_family_acceptance_v1" ||
                            path.startsWith("/rest/v1/rpc/pingmee_expenses_")
                        )
                    ) {
                        runCatching {
                            connection.errorStream?.bufferedReader(Charsets.UTF_8)?.use { reader ->
                                val buffer = CharArray(2048)
                                var count = 0
                                while (count < buffer.size) {
                                    val read = reader.read(buffer, count, buffer.size - count)
                                    if (read <= 0) break
                                    count += read
                                }
                                if (count == 0 || count == buffer.size) null
                                else JSONObject(String(buffer, 0, count)).optString("code").takeIf { it == "PGRST202" }
                            }
                        }.getOrNull()
                    } else {
                        drainErrorStream(connection)
                        null
                    }
                    throw SupabaseHttpException(status, code)
                }
                connection.getHeaderFieldDate("Date", 0L).takeIf { it > 0L }?.let { onServerTime?.invoke(it) }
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

    private fun drainErrorStream(connection: HttpsURLConnection) {
        runCatching {
            connection.errorStream?.use { stream ->
                val discard = ByteArray(1024)
                var total = 0
                while (total < 8192) {
                    val count = stream.read(discard)
                    if (count <= 0) break
                    total += count
                }
            }
        }
    }

    private companion object {
        val R2_HOST_REGEX = Regex("[A-Fa-f0-9]{16,64}\\.r2\\.cloudflarestorage\\.com")
    }
}

class GuestSignInDisabled : IOException("Anonymous sign-in disabled")
class SupabaseHttpException(val status: Int, val code: String? = null) : IOException("Supabase request failed (HTTP $status)")
