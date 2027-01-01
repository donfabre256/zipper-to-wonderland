package app.zipper.lock

import android.content.Context
import android.net.Uri
import android.util.Base64
import androidx.compose.runtime.mutableStateOf
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

const val AUTH_REDIRECT = "zipperlock://auth"

data class AuthSession(
    val accessToken: String,
    val refreshToken: String,
    val expiresAt: Long,
    val userId: String,
    val email: String,
)

data class UserProfile(val displayName: String, val avatarUrl: String?)
private data class CloudResponse(val code: Int, val body: String)

/** Native Cloud Auth client. Refresh tokens live only in Android's encrypted preferences. */
class CloudAuth(context: Context) {
    private val app = context.applicationContext
    private val prefs: android.content.SharedPreferences = openSecurePrefs(app)
    private val http = OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS).build()

    var session = mutableStateOf<AuthSession?>(null)
        private set
    var profile = mutableStateOf<UserProfile?>(null)
        private set
    val busy = mutableStateOf(false)
    val notice = mutableStateOf<String?>(null)
    val recoveryMode = mutableStateOf(false)
    var onSessionChanged: (() -> Unit)? = null

    private suspend fun cloudRequest(
        path: String,
        method: String = "GET",
        body: JSONObject? = null,
        accessToken: String? = null,
    ): CloudResponse = withContext(Dispatchers.IO) {
        val json = "application/json; charset=utf-8".toMediaType()
        val requestBody = when {
            body != null -> body.toString().toRequestBody(json)
            method == "POST" || method == "PUT" || method == "PATCH" -> "".toRequestBody(json)
            else -> null
        }
        val builder = Request.Builder()
            .url(BuildConfig.SUPABASE_URL.removeSuffix("/") + path)
            .header("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
            .method(method, requestBody)
        if (accessToken != null) builder.header("Authorization", "Bearer $accessToken")
        http.newCall(builder.build()).execute().use { CloudResponse(it.code, it.body?.string().orEmpty()) }
    }

    private fun errorMessage(response: CloudResponse, fallback: String): String {
        val json = runCatching { JSONObject(response.body) }.getOrNull() ?: return fallback
        val raw = listOf("msg", "error_description", "error").firstOrNull { json.has(it) }?.let(json::getString)
            ?: return fallback
        return when {
            raw.contains("Invalid login", true) -> "Email or password is incorrect."
            raw.contains("already registered", true) -> "An account already uses this email. Try signing in."
            raw.contains("at least", true) && raw.contains("password", true) -> raw
            else -> raw.take(180)
        }
    }

    private fun requireSuccess(response: CloudResponse, fallback: String): JSONObject {
        if (response.code !in 200..299) throw IllegalStateException(errorMessage(response, fallback))
        return if (response.body.isBlank()) JSONObject() else JSONObject(response.body)
    }

    private fun saveSession(json: JSONObject) {
        val user = json.getJSONObject("user")
        val expiresAt = System.currentTimeMillis() + json.optLong("expires_in", 3600) * 1000
        val next = AuthSession(
            accessToken = json.getString("access_token"),
            refreshToken = json.getString("refresh_token"),
            expiresAt = expiresAt,
            userId = user.getString("id"),
            email = user.optString("email"),
        )
        prefs.edit()
            .putString("access", next.accessToken)
            .putString("refresh", next.refreshToken)
            .putLong("expires", next.expiresAt)
            .putString("user_id", next.userId)
            .putString("email", next.email)
            .apply()
        if (session.value?.userId != next.userId) { profile.value = null; PremiumAccess.update(false, 0L) }
        session.value = next
    }

    private suspend fun afterSession() {
        loadProfile()
        onSessionChanged?.invoke()
    }

    suspend fun restoreSession() {
        val access = prefs.getString("access", null) ?: return
        val refresh = prefs.getString("refresh", null) ?: return
        val userId = prefs.getString("user_id", null) ?: return
        session.value = AuthSession(
            access, refresh, prefs.getLong("expires", 0), userId, prefs.getString("email", "") ?: "",
        )
        try {
            if (System.currentTimeMillis() >= prefs.getLong("expires", 0) - 60_000) refreshSession()
            loadProfile()
            onSessionChanged?.invoke()
        } catch (_: Exception) {
            // Keep a cached account visible during a temporary network failure; protected calls still verify.
            if ((session.value?.expiresAt ?: 0L) < System.currentTimeMillis() - 86_400_000) clearSession()
        }
    }

    private suspend fun refreshSession() {
        val current = session.value ?: return
        val response = cloudRequest(
            "/auth/v1/token?grant_type=refresh_token", "POST",
            JSONObject().put("refresh_token", current.refreshToken),
        )
        saveSession(requireSuccess(response, "Your session expired. Please sign in again."))
    }

    private suspend fun validAccessToken(): String {
        val current = session.value ?: throw IllegalStateException("Please sign in first.")
        if (System.currentTimeMillis() >= current.expiresAt - 60_000) refreshSession()
        return session.value?.accessToken ?: throw IllegalStateException("Please sign in again.")
    }

    suspend fun signIn(email: String, password: String) {
        busy.value = true
        notice.value = null
        try {
            val response = cloudRequest("/auth/v1/token?grant_type=password", "POST", JSONObject()
                .put("email", email.trim()).put("password", password))
            saveSession(requireSuccess(response, "Could not sign in."))
            recoveryMode.value = false
            afterSession()
        } catch (error: Exception) {
            notice.value = error.message ?: "Could not sign in."
        } finally { busy.value = false }
    }

    suspend fun signUp(displayName: String, email: String, password: String) {
        busy.value = true
        notice.value = null
        try {
            val redirect = URLEncoder.encode(AUTH_REDIRECT, "UTF-8")
            val response = cloudRequest("/auth/v1/signup?redirect_to=$redirect", "POST", JSONObject()
                .put("email", email.trim()).put("password", password)
                .put("data", JSONObject().put("full_name", displayName.trim().take(120))))
            val json = requireSuccess(response, "Could not create the account.")
            if (json.has("access_token")) {
                saveSession(json)
                afterSession()
                notice.value = "Account created."
            } else {
                notice.value = "Check your email to confirm your account, then return here to sign in."
            }
        } catch (error: Exception) {
            notice.value = error.message ?: "Could not create the account."
        } finally { busy.value = false }
    }

    suspend fun sendPasswordReset(email: String) {
        busy.value = true
        notice.value = null
        try {
            val redirect = URLEncoder.encode(AUTH_REDIRECT, "UTF-8")
            val response = cloudRequest("/auth/v1/recover?redirect_to=$redirect", "POST",
                JSONObject().put("email", email.trim()))
            requireSuccess(response, "Could not send the reset email.")
            notice.value = "If that account exists, a password reset email is on its way."
        } catch (error: Exception) {
            notice.value = error.message ?: "Could not send the reset email."
        } finally { busy.value = false }
    }

    suspend fun updatePassword(password: String) {
        busy.value = true
        notice.value = null
        try {
            val response = cloudRequest("/auth/v1/user", "PUT", JSONObject().put("password", password), validAccessToken())
            requireSuccess(response, "Could not update the password.")
            recoveryMode.value = false
            notice.value = "Password updated."
        } catch (error: Exception) {
            notice.value = error.message ?: "Could not update the password."
        } finally { busy.value = false }
    }

    suspend fun loadProfile() {
        val current = session.value ?: return
        val response = cloudRequest(
            "/rest/v1/profiles?id=eq.${current.userId}&select=display_name,avatar_url",
            accessToken = validAccessToken(),
        )
        if (response.code !in 200..299) return
        val rows = org.json.JSONArray(response.body)
        if (rows.length() == 0) return
        val row = rows.getJSONObject(0)
        if (session.value?.userId != current.userId) return
        profile.value = UserProfile(
            row.optString("display_name"),
            row.optString("avatar_url").takeIf { it.isNotBlank() && it != "null" },
        )
    }

    suspend fun updateProfile(displayName: String, avatarUrl: String) {
        busy.value = true
        notice.value = null
        try {
            val current = session.value ?: throw IllegalStateException("Please sign in first.")
            val response = cloudRequest(
                "/rest/v1/profiles?id=eq.${current.userId}", "PATCH",
                JSONObject().put("display_name", displayName.trim().take(120))
                    .put("avatar_url", avatarUrl.trim().takeIf { it.startsWith("https://") } ?: JSONObject.NULL)
                    .put("updated_at", java.time.Instant.now().toString()),
                validAccessToken(),
            )
            requireSuccess(response, "Could not save the profile.")
            profile.value = profile.value?.copy(displayName = displayName.trim().take(120), avatarUrl = avatarUrl.trim().takeIf { it.startsWith("https://") })
                ?: UserProfile(displayName.trim().take(120), null)
            notice.value = "Profile saved."
        } catch (error: Exception) {
            notice.value = error.message ?: "Could not save the profile."
        } finally { busy.value = false }
    }

    suspend fun signInWithGoogleToken(idToken: String) {
        busy.value = true
        notice.value = null
        try {
            val response = cloudRequest("/auth/v1/token?grant_type=id_token", "POST", JSONObject()
                .put("provider", "google").put("id_token", idToken))
            saveSession(requireSuccess(response, "Could not sign in with Google."))
            afterSession()
        } catch (error: Exception) {
            notice.value = error.message ?: "Could not sign in with Google."
        } finally { busy.value = false }
    }

    suspend fun handleAuthRedirect(uri: Uri) {
        busy.value = true
        notice.value = null
        try {
            val values = mutableMapOf<String, String>()
            uri.fragment?.split("&")?.forEach { part ->
                val pieces = part.split("=", limit = 2)
                if (pieces.size == 2) values[pieces[0]] = java.net.URLDecoder.decode(pieces[1], "UTF-8")
            }
            uri.getQueryParameter("error_description")?.let { throw IllegalStateException(it.replace('+', ' ')) }
            val type = uri.getQueryParameter("type") ?: values["type"]
            val code = uri.getQueryParameter("code")
            val json = if (code != null) {
                val verifier = prefs.getString("pkce_verifier", null)
                    ?: throw IllegalStateException("Sign-in expired. Please try Google sign-in again.")
                val response = cloudRequest("/auth/v1/token?grant_type=pkce", "POST", JSONObject()
                    .put("auth_code", code).put("code_verifier", verifier))
                requireSuccess(response, "Could not complete sign-in.")
            } else {
                val access = values["access_token"] ?: uri.getQueryParameter("access_token")
                val refresh = values["refresh_token"] ?: uri.getQueryParameter("refresh_token")
                if (access == null || refresh == null) throw IllegalStateException("The sign-in link is incomplete or expired.")
                val userResponse = cloudRequest("/auth/v1/user", accessToken = access)
                val user = requireSuccess(userResponse, "Could not read the signed-in account.")
                JSONObject().put("access_token", access).put("refresh_token", refresh)
                    .put("expires_in", values["expires_in"]?.toLongOrNull() ?: 3600)
                    .put("user", user)
            }
            saveSession(json)
            recoveryMode.value = type == "recovery"
            afterSession()
            notice.value = if (recoveryMode.value) "Choose a new password." else "Signed in."
        } catch (error: Exception) {
            notice.value = error.message ?: "Could not complete sign-in."
        } finally { busy.value = false }
    }

    suspend fun backendRequest(path: String, body: JSONObject? = null): JSONObject {
        val accountId = session.value?.userId ?: throw IllegalStateException("Please sign in first.")
        val method = if (body == null) "GET" else "POST"
        val response = withContext(Dispatchers.IO) {
            val json = "application/json; charset=utf-8".toMediaType()
            val request = Request.Builder()
                .url(BuildConfig.BACKEND_URL.removeSuffix("/") + path)
                .header("Authorization", "Bearer ${validAccessToken()}")
                .method(method, body?.toString()?.toRequestBody(json))
                .build()
            http.newCall(request).execute().use { CloudResponse(it.code, it.body?.string().orEmpty()) }
        }
        if (session.value?.userId != accountId) throw IllegalStateException("Account changed. Try again.")
        return requireSuccess(response, "Subscription service is unavailable. Try again later.")
    }

    private fun clearSession() {
        prefs.edit().clear().apply()
        session.value = null
        profile.value = null
        recoveryMode.value = false
        onSessionChanged?.invoke()
    }

    suspend fun signOut() {
        val token = session.value?.accessToken
        if (token != null) runCatching { cloudRequest("/auth/v1/logout", "POST", accessToken = token) }
        clearSession()
        notice.value = "Signed out."
    }
}

/**
 * Encrypted storage can fail on the very first launch on some phones (Android keystore not ready,
 * or an old key left over from a previous install). That used to crash the app on first open.
 * Now: reset the storage and try again, and as a last resort keep this session in memory only.
 */
private fun openSecurePrefs(app: Context): android.content.SharedPreferences {
    fun open(): android.content.SharedPreferences = EncryptedSharedPreferences.create(
        app, "cloud_auth",
        MasterKey.Builder(app).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )
    return try {
        open()
    } catch (first: Throwable) {
        android.util.Log.e("ZipperAuth", "Secure storage failed, resetting it", first)
        try { app.deleteSharedPreferences("cloud_auth") } catch (_: Throwable) { }
        try { open() } catch (second: Throwable) {
            android.util.Log.e("ZipperAuth", "Secure storage unavailable; session will not be persisted", second)
            MemoryPreferences()
        }
    }
}
