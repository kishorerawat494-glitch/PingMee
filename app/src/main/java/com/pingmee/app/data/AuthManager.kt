package com.pingmee.app.data

import android.content.Context
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.MessageDigest
import java.security.ProviderException
import java.security.SecureRandom
import java.util.Locale
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

class AuthManager(context: Context, private val client: SupabaseClient, private val prefs: UserPrefs) {
    // An explicit choice is required before any existing local records acquire an account owner.
    class VerifiedSession internal constructor(
        val authUserId: String,
        val accessToken: String,
        internal val generation: Long,
    )
    data class Profile(
        val userId: Long,
        val displayName: String,
        val countryCode: String?,
        val phoneNumber: String? = null,
    )
    data class DeletionReceipt(val owner: String, val requestId: String)
    enum class SignupResult { VERIFY_EMAIL, SIGNED_IN }
    sealed interface CallbackResult {
        data object SIGNED_IN : CallbackResult
        data object PASSWORD_RECOVERY : CallbackResult
        data object IGNORED : CallbackResult
        class Reauthenticated(val owner: String, val choices: Map<String, String>) : CallbackResult
    }

    private val app = context.applicationContext
    private val callbackUri = Uri.parse("${app.packageName}://auth/callback")
    private val authStorage = app.getSharedPreferences("pingmee-auth-v1", Context.MODE_PRIVATE)
    private val mutex = Mutex()
    private var signingOut = false
    private var generation = 0L
    @Volatile private var verifiedGate: Pair<String, Long>? = null
    @Volatile private var guestGate: String? = null
    @Volatile private var cachedAccountExpiresAt: Long? = null
    @Volatile private var cachedAccountOwner: String? = null

    suspend fun signIn(email: String, password: String) = locked {
        checkCanSignIn()
        saveSession(client.post(
            "/auth/v1/token?grant_type=password",
            JSONObject().put("email", validatedEmail(email)).put("password", validatedPassword(password)),
        ).asObject(), anonymous = false)
        Unit
    }

    suspend fun signUp(
        name: String,
        email: String,
        password: String,
        confirmPassword: String,
        countryCode: String,
        phone: String? = null,
    ): SignupResult = locked {
        checkCanSignIn()
        val displayName = name.trim()
        require(displayName.length in 1..60 && displayName.none { Character.isISOControl(it) })
        require(password.length >= 8 && password == confirmPassword)
        val country = countryCode.trim().uppercase(Locale.ROOT)
        require(country in ISO_COUNTRIES)
        val normalizedPhone = phone
            ?.replace(PHONE_STRIP_REGEX, "")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        require(normalizedPhone == null || E164_PHONE_REGEX.matches(normalizedPhone))
        val metadata = JSONObject()
            .put("display_name", displayName)
            .put("name", displayName)
            .put("country_code", country)
        if (normalizedPhone != null) metadata.put("phone", normalizedPhone)
        val response = client.post(
            "/auth/v1/signup",
            JSONObject()
                .put("email", validatedEmail(email))
                .put("password", validatedPassword(password))
                .put("data", metadata),
        ).asObject()
        if (response.optString("access_token").isBlank()) {
            SignupResult.VERIFY_EMAIL
        } else {
            saveSession(response, anonymous = false)
            SignupResult.SIGNED_IN
        }
    }

    suspend fun verifySignupCode(email: String, code: String) = locked {
        checkCanSignIn()
        require(OTP_CODE_REGEX.matches(code))
        saveSession(client.post(
            "/auth/v1/verify",
            JSONObject().put("type", "email").put("email", validatedEmail(email)).put("token", code),
        ).asObject(), anonymous = false)
        Unit
    }

    suspend fun resendSignupCode(email: String) = locked {
        checkCanSignIn()
        client.post(
            "/auth/v1/resend",
            JSONObject().put("type", "signup").put("email", validatedEmail(email)),
        )
        Unit
    }

    suspend fun beginGoogleSignIn(): Uri = locked {
        checkCanSignIn()
        googleAuthorization(newChallenge("sign_in"))
    }

    suspend fun beginGoogleReauthentication(expectedOwner: String, choices: Map<String, String>): Uri = locked {
        check(!signingOut && session(anonymous = false)?.getString("id") == expectedOwner)
        googleAuthorization(newChallenge("reauthenticate", expectedOwner, JSONObject(choices)))
    }

    private fun googleAuthorization(challenge: String): Uri =
        client.authUri("/auth/v1/authorize").buildUpon()
            .appendQueryParameter("provider", "google")
            .appendQueryParameter("prompt", "select_account")
            .appendQueryParameter("redirect_to", callbackUri.toString())
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("code_challenge_method", "s256")
            .build()

    suspend fun requestPasswordReset(email: String) = locked {
        checkCanSignIn()
        val address = validatedEmail(email)
        write(RECOVERY, null)
        val challenge = newChallenge("recover")
        val redirect = Uri.encode(callbackUri.toString())
        client.post(
            "/auth/v1/recover?redirect_to=$redirect",
            JSONObject().put("email", address)
                .put("code_challenge", challenge).put("code_challenge_method", "s256"),
        )
        Unit
    }

    suspend fun completeAuthCallback(uri: Uri): CallbackResult = locked {
        if (signingOut || uri.scheme != callbackUri.scheme ||
            uri.encodedAuthority != callbackUri.encodedAuthority || uri.encodedPath != callbackUri.encodedPath ||
            uri.fragment != null || uri.toString().length > 2048
        ) return@locked CallbackResult.IGNORED
        val codes = uri.getQueryParameters("code")
        if (codes.size != 1 || codes.single().isBlank()) return@locked CallbackResult.IGNORED
        val pending = read(PKCE) ?: return@locked CallbackResult.IGNORED
        val age = System.currentTimeMillis() - pending.getLong("startedAt")
        val purpose = pending.optString("purpose", "sign_in")
        val limit = if (purpose == "recover") 3_600_000L else 600_000L
        if (age !in 0L..limit) {
            write(PKCE, null)
            return@locked CallbackResult.IGNORED
        }
        val currentOwner = read(ACCOUNT)?.getString("id")
        val expectedOwner = pending.optString("owner").takeIf(String::isNotEmpty)
        if (currentOwner != expectedOwner) return@locked CallbackResult.IGNORED
        write(PKCE, null)
        val result = client.post(
            "/auth/v1/token?grant_type=pkce",
            JSONObject().put("auth_code", codes.single()).put("code_verifier", pending.getString("verifier")),
        ).asObject()
        when (purpose) {
            "recover" -> {
                val recovery = validatedSession(result, anonymous = false)
                val localExpiry = minOf(recovery.getLong("expiresAt"), System.currentTimeMillis() + 600_000L)
                write(RECOVERY, recovery.put("expiresAt", localExpiry).apply { remove("refresh") })
                CallbackResult.PASSWORD_RECOVERY
            }
            "reauthenticate" -> {
                val plan = pending.getJSONObject("choices")
                saveSession(result, anonymous = false, expectedOwner = requireNotNull(expectedOwner))
                verifiedGate = expectedOwner to generation
                CallbackResult.Reauthenticated(expectedOwner, plan.keys().asSequence().associateWith { plan.getString(it) })
            }
            else -> {
                saveSession(result, anonymous = false)
                CallbackResult.SIGNED_IN
            }
        }
    }

    suspend fun resetPassword(password: String, confirmation: String) = locked {
        checkCanSignIn()
        require(password.length in 8..128 && password == confirmation)
        val recovery = read(RECOVERY)?.takeIf { it.getLong("expiresAt") > System.currentTimeMillis() }
            ?: throw IOException("Expired password recovery session")
        val accessToken = recovery.getString("access")
        val updated = client.updateUser(JSONObject().put("password", password), accessToken).asObject()
        check(updated.getString("id") == recovery.getString("id"))
        withContext(NonCancellable) {
            write(RECOVERY, null)
            try {
                client.post("/auth/v1/logout?scope=local", JSONObject(), accessToken)
            } catch (_: IOException) {
                // Recovery is removed locally and its token is never admitted as an app session.
            }
        }
        Unit
    }

    suspend fun hasPasswordRecovery(): Boolean = locked {
        read(ACCOUNT) == null && (read(RECOVERY)?.getLong("expiresAt") ?: 0L) > System.currentTimeMillis()
    }

    suspend fun abandonPasswordRecovery() = locked { write(RECOVERY, null) }

    suspend fun reauthenticatePassword(password: String): VerifiedSession = locked {
        check(!signingOut)
        val current = requireNotNull(session(anonymous = false))
        val user = client.get("/auth/v1/user", current.getString("access")).asObject()
        val result = client.post(
            "/auth/v1/token?grant_type=password",
            JSONObject().put("email", validatedEmail(user.getString("email")))
                .put("password", validatedPassword(password)),
        ).asObject()
        val verified = saveSession(result, anonymous = false, expectedOwner = current.getString("id")).verified()
        verifiedGate = verified.authUserId to verified.generation
        verified
    }

    private fun newChallenge(purpose: String, owner: String? = null, choices: JSONObject? = null): String {
        val verifier = Base64.encodeToString(ByteArray(32).also(SecureRandom()::nextBytes), URL_FLAGS)
        val challenge = Base64.encodeToString(
            MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.UTF_8)), URL_FLAGS,
        )
        write(PKCE, JSONObject().put("verifier", verifier).put("purpose", purpose)
            .put("startedAt", System.currentTimeMillis()).put("owner", owner).put("choices", choices))
        return challenge
    }

    // Anonymous credentials never enter verifiedSession or acquire a numeric Family profile.
    suspend fun guestSpeakIdentity(trialEndsAt: Long): com.pingmee.app.speak.LiveTokenClient.Identity? = locked {
        if (signingOut || read(ACCOUNT) != null || !prefs.isActiveGuest(trialEndsAt)) return@locked null
        val guest = session(anonymous = true) ?: saveSession(
            client.post("/auth/v1/signup", JSONObject().put("data", JSONObject())).asObject(), anonymous = true,
        )
        val id = guest.getString("id")
        val serverDeadline = guest.optLong("trialEndsAt", trialEndsAt)
        // The server can refuse voice access independently of the local manual trial.
        if (!prefs.isActiveGuest(trialEndsAt)) return@locked null
        if (System.currentTimeMillis() >= serverDeadline) throw com.pingmee.app.speak.LiveTokenClient.TrialExpired()
        val expires = minOf(guest.getLong("expiresAt"), trialEndsAt, serverDeadline)
        if (System.currentTimeMillis() >= expires) return@locked null
        guestGate = id
        com.pingmee.app.speak.LiveTokenClient.Identity(id, guest.getString("access"), owner = GUEST_OWNER) {
            guestGate == id && System.currentTimeMillis() < expires
        }
    }

    suspend fun verifiedSession(): VerifiedSession? = locked {
        if (signingOut) return@locked null
        val cachedOwner = cachedAccountOwner
        val cachedExpiry = cachedAccountExpiresAt
        val existingGate = verifiedGate
        if (cachedOwner != null && cachedExpiry != null && existingGate?.first == cachedOwner &&
            cachedExpiry <= System.currentTimeMillis() + 120_000L
        ) {
            // Fall through to refresh path below.
        }
        try {
            session(anonymous = false)?.verified().also {
                verifiedGate = it?.let { result -> result.authUserId to result.generation }
            }
        } catch (cancelled: CancellationException) {
            // Cancellation of another caller's identity refresh is not a
            // sign-out. Explicit auth invalidation still clears the gate.
            throw cancelled
        } catch (failure: Exception) {
            if (shouldClearVerifiedGate(failure)) verifiedGate = null
            throw failure
        }
    }

    internal fun shouldRefreshCachedSession(nowMillis: Long = System.currentTimeMillis()): Boolean {
        val expiry = cachedAccountExpiresAt ?: return true
        return expiry <= nowMillis + 120_000L
    }

    suspend fun hasStoredAccount(): Boolean = locked { read(ACCOUNT) != null }

    suspend fun accountEmail(): String? = locked {
        read(ACCOUNT)?.optString("email")?.takeIf { it.isNotBlank() }
    }

    fun isCurrentVerifiedSession(session: VerifiedSession): Boolean {
        val gate = verifiedGate ?: return false
        return gate.first == session.authUserId && gate.second == session.generation
    }

    suspend fun readProfile(): Profile? = locked {
        if (signingOut) return@locked null
        val account = session(anonymous = false) ?: return@locked null
        val result = client.post("/rest/v1/rpc/pingmee_mobile_profile_v2", JSONObject(), account.getString("access")).asObject()
        val userId = result.optString("user_id").toLongOrNull()?.takeIf { it > 0 }
            ?: throw IOException("PingMee profile has no numeric user ID")
        Profile(
            userId, result.optString("display_name", ""),
            (result.opt("country_code") as? String)?.ifBlank { null },
            (result.opt("contact_phone_e164") as? String)?.ifBlank { null },
        )
    }

    suspend fun rememberDeletionRequest(expectedOwner: String, requestId: String) = locked {
        check(read(ACCOUNT)?.getString("id") == expectedOwner && !signingOut)
        val requests = read(DELETION_RECEIPTS) ?: JSONObject()
        requests.put(expectedOwner, UUID.fromString(requestId).toString())
        write(DELETION_RECEIPTS, requests)
    }

    suspend fun deletionReceipts(): List<DeletionReceipt> = locked {
        val requests = read(DELETION_RECEIPTS) ?: return@locked emptyList()
        requests.keys().asSequence().map { DeletionReceipt(it, requests.getString(it)) }.toList()
    }

    suspend fun clearDeletedAccount(receipt: DeletionReceipt) = locked {
        val requests = read(DELETION_RECEIPTS) ?: return@locked
        if (requests.optString(receipt.owner) != receipt.requestId) return@locked
        // A receipt can complete after a different account has signed in.
        prefs.eraseAudit(receipt.owner)
        if (read(ACCOUNT)?.getString("id") == receipt.owner) {
            verifiedGate = null
            cachedAccountExpiresAt = null
            cachedAccountOwner = null
            generation++
            write(ACCOUNT, null)
            write(PKCE, null)
        }
        requests.remove(receipt.owner)
        write(DELETION_RECEIPTS, requests)
    }

    // Cleanup runs after credential admission closes and before the verified session is discarded.
    suspend fun signOut(owner: String, cleanup: suspend (VerifiedSession?) -> Unit): Boolean {
        require(UUID.fromString(owner).toString() == owner)
        val account = withContext(NonCancellable) {
            locked {
                check(!signingOut)
                val stored = read(ACCOUNT)?.verified()
                check(stored == null || stored.authUserId == owner)
                signingOut = true
                verifiedGate = null
                cachedAccountExpiresAt = null
                cachedAccountOwner = null
                generation++
                stored
            }
        }
        try {
            return withContext(NonCancellable) {
                try {
                    cleanup(account)
                } finally {
                    locked { write(ACCOUNT, null); write(PKCE, null) }
                }
                if (account == null) return@withContext false
                try {
                    client.post("/auth/v1/logout?scope=local", JSONObject(), account.accessToken)
                    true
                } catch (failure: CancellationException) {
                    throw failure
                } catch (_: IOException) {
                    false
                }
            }
        } finally {
            withContext(NonCancellable) { locked { signingOut = false } }
        }
    }

    private suspend fun session(anonymous: Boolean): JSONObject? {
        val key = if (anonymous) GUEST else ACCOUNT
        val stored = read(key) ?: return null
        if (stored.getLong("expiresAt") > System.currentTimeMillis() + 120_000L) return stored
        return try {
            saveSession(client.post(
                "/auth/v1/token?grant_type=refresh_token",
                JSONObject().put("refresh_token", stored.getString("refresh")),
            ).asObject(), anonymous, expectedOwner = stored.getString("id"))
        } catch (error: SupabaseHttpException) {
            if (anonymous && error.status in setOf(400, 401, 403)) {
                write(key, null)
                throw com.pingmee.app.speak.LiveTokenClient.TrialExpired()
            } else {
                // Keep ownership until sign-out cleanup can recover the account's local records.
                throw error
            }
        }
    }

    private suspend fun saveSession(
        result: JSONObject,
        anonymous: Boolean,
        expectedOwner: String? = null,
    ): JSONObject = validatedSession(result, anonymous, expectedOwner).also {
        write(if (anonymous) GUEST else ACCOUNT, it)
    }

    private suspend fun validatedSession(
        result: JSONObject,
        anonymous: Boolean,
        expectedOwner: String? = null,
    ): JSONObject {
        val access = result.getString("access_token")
        val refresh = result.getString("refresh_token")
        require(access.length in 20..12000 && refresh.length in 8..2000)
        var serverNow = 0L
        val user = client.get("/auth/v1/user", access) { serverNow = it }.asObject()
        val id = UUID.fromString(user.getString("id")).toString()
        require(expectedOwner == null || id == expectedOwner)
        require(user.optBoolean("is_anonymous", false) == anonymous)
        if (!anonymous) require((user.opt("email_confirmed_at") as? String)?.isNotBlank() == true)
        val ttl = result.optLong("expires_in", 3600).coerceIn(1L, 86400L)
        val session = JSONObject().put("id", id).put("access", access).put("refresh", refresh)
            .put("expiresAt", System.currentTimeMillis() + ttl * 1000L)
        (user.opt("email") as? String)?.trim()?.takeIf { it.isNotEmpty() }?.let { session.put("email", it) }
        if (anonymous) {
            val createdAt = java.time.Instant.parse(user.getString("created_at")).toEpochMilli()
            val serverDeadline = GuestAccess.deadline(createdAt)
            // Anchor server remaining window to device clock so device-vs-server date skew does not expire fresh installs.
            val deadline = if (serverNow > 0L) System.currentTimeMillis() + (serverDeadline - serverNow) else serverDeadline
            session.put("trialEndsAt", deadline)
        }
        return session
    }

    private fun checkCanSignIn() {
        check(!signingOut && read(ACCOUNT) == null) { "Sign out of the current account first" }
    }

    private fun validatedEmail(value: String): String = value.trim().also {
        require(it.length <= 254 && it.none { char -> Character.isISOControl(char) } &&
            EMAIL_REGEX.matches(it))
    }

    private fun validatedPassword(password: String): String = password.also { require(it.length in 1..128) }

    private fun JSONObject.verified() = VerifiedSession(getString("id"), getString("access"), generation)

    private fun Any?.asObject() = this as? JSONObject ?: throw IOException("Invalid Supabase response")

    private suspend fun <T> locked(block: suspend () -> T): T = mutex.withLock {
        withContext(Dispatchers.IO) { block() }
    }

    private fun read(name: String): JSONObject? {
        val key = storageKey(name)
        val value = authStorage.getString(key, null) ?: return null
        return try {
            val packed = Base64.decode(value, Base64.NO_WRAP)
            if (packed.size <= IV_BYTES) {
                clearCorruptedEntry(name, key)
                return null
            }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, packed.copyOfRange(0, IV_BYTES)))
            cipher.updateAAD(key.toByteArray(Charsets.UTF_8))
            JSONObject(cipher.doFinal(packed, IV_BYTES, packed.size - IV_BYTES).toString(Charsets.UTF_8)).also { parsed ->
                if (name == ACCOUNT) {
                    cachedAccountOwner = parsed.optString("id").takeIf { it.isNotBlank() }
                    cachedAccountExpiresAt = parsed.optLong("expiresAt").takeIf { it > 0L }
                }
            }
        } catch (_: GeneralSecurityException) {
            clearCorruptedEntry(name, key)
            null
        } catch (_: ProviderException) {
            clearCorruptedEntry(name, key)
            null
        } catch (_: IllegalArgumentException) {
            clearCorruptedEntry(name, key)
            null
        } catch (_: JSONException) {
            clearCorruptedEntry(name, key)
            null
        }
    }

    private fun clearCorruptedEntry(name: String, key: String) {
        if (name == ACCOUNT) {
            verifiedGate = null
            cachedAccountOwner = null
            cachedAccountExpiresAt = null
        }
        authStorage.edit().remove(key).apply()
    }

    private fun write(name: String, value: JSONObject?) {
        if (name == ACCOUNT || name == GUEST) guestGate = null
        if (name == ACCOUNT) {
            cachedAccountOwner = value?.optString("id")?.takeIf { it.isNotBlank() }
            cachedAccountExpiresAt = value?.optLong("expiresAt")?.takeIf { it > 0L }
        }
        val preferenceKey = storageKey(name)
        val edit = authStorage.edit()
        if (value == null) {
            edit.remove(preferenceKey)
        } else {
            val packed = try {
                encryptValue(preferenceKey, value.toString())
            } catch (_: GeneralSecurityException) {
                resetSecretKey()
                encryptValue(preferenceKey, value.toString())
            } catch (_: ProviderException) {
                resetSecretKey()
                encryptValue(preferenceKey, value.toString())
            }
            edit.putString(preferenceKey, Base64.encodeToString(packed, Base64.NO_WRAP))
        }
        if (!edit.commit()) throw IOException("Could not store PingMee session")
    }

    private fun encryptValue(preferenceKey: String, json: String): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        check(cipher.iv.size == IV_BYTES)
        cipher.updateAAD(preferenceKey.toByteArray(Charsets.UTF_8))
        return cipher.iv + cipher.doFinal(json.toByteArray(Charsets.UTF_8))
    }

    private fun resetSecretKey() {
        runCatching {
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (store.containsAlias(KEY_ALIAS)) store.deleteEntry(KEY_ALIAS)
        }
    }

    private fun storageKey(name: String): String = client.projectOrigin + ":" + name

    private fun secretKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(
                KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build())
            generateKey()
        }
    }

    internal companion object {
        const val ACCOUNT = "account"
        const val GUEST = "anonymous"
        const val PKCE = "pkce"
        const val RECOVERY = "recovery"
        const val DELETION_RECEIPTS = "deletion_receipts"
        const val KEY_ALIAS = "pingmee.supabase.auth.v1"
        const val IV_BYTES = 12
        const val URL_FLAGS = Base64.NO_WRAP or Base64.NO_PADDING or Base64.URL_SAFE
        val AUTH_REVOKED_STATUSES = setOf(400, 401, 403)
        val EMAIL_REGEX = Regex("[^\\s@]+@[^\\s@]+[.][^\\s@]+")
        val E164_PHONE_REGEX = Regex("\\+[1-9][0-9]{6,14}")
        val OTP_CODE_REGEX = Regex("[0-9]{6}")
        val PHONE_STRIP_REGEX = Regex("[\\s\\-()]")
        val ISO_COUNTRIES: Set<String> = Locale.getISOCountries().toSet()

        fun shouldClearVerifiedGate(failure: Throwable): Boolean =
            failure is SupabaseHttpException && failure.status in AUTH_REVOKED_STATUSES
    }
}
