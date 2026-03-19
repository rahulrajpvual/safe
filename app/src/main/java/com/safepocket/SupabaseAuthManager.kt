package com.safepocket

import android.content.Context
import android.os.Handler
import android.os.Looper
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.Executors

/**
 * Handles Supabase email/password authentication and local session persistence.
 */
object SupabaseAuthManager {
    private const val PREFS_NAME = "supabase_auth"
    private const val KEY_ACCESS_TOKEN = "access_token"
    private const val KEY_REFRESH_TOKEN = "refresh_token"
    private const val KEY_USER_EMAIL = "user_email"
    private const val KEY_SKIP_LOGIN = "skip_login"
    private const val KEY_AUTH_PROVIDER = "auth_provider"

    const val SUPABASE_URL = "https://rbecntrptxdhukzqzttw.supabase.co"
    private const val SUPABASE_PUBLISHABLE_KEY = "sb_publishable_KOd9EjluWGF8ZJBX1yQRIA_6UICEHHD"
    private const val SUPABASE_ANON_KEY_LEGACY = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6InJiZWNudHJwdHhkaHVrenF6dHR3Iiwicm9sZSI6ImFub24iLCJpYXQiOjE3NzM5NDkxNzcsImV4cCI6MjA4OTUyNTE3N30.Us_NYtjBTSZ65PQrt7_T4TI4motHlh9o3F0xmUM94WY"

    private val httpClient = OkHttpClient()
    private val worker = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    data class AuthResult(
        val success: Boolean,
        val errorMessage: String? = null
    )

    enum class AuthProvider {
        SUPABASE_EMAIL,
        GOOGLE,
        SKIPPED
    }

    fun isLoggedIn(context: Context): Boolean {
        return getPrefs(context).getString(KEY_ACCESS_TOKEN, "").isNullOrBlank().not()
    }

    fun isSkipLoginEnabled(context: Context): Boolean {
        return getPrefs(context).getBoolean(KEY_SKIP_LOGIN, false)
    }

    fun hasAccess(context: Context): Boolean {
        return isLoggedIn(context) || isSkipLoginEnabled(context)
    }

    fun enableSkipLogin(context: Context) {
        getPrefs(context).edit()
            .putBoolean(KEY_SKIP_LOGIN, true)
            .putString(KEY_AUTH_PROVIDER, AuthProvider.SKIPPED.name)
            .apply()
    }

    fun saveGoogleSession(context: Context, email: String, googleAccountId: String) {
        saveSession(
            context = context,
            email = email,
            accessToken = "google:$googleAccountId",
            refreshToken = ""
        )
        getPrefs(context).edit()
            .putString(KEY_AUTH_PROVIDER, AuthProvider.GOOGLE.name)
            .putBoolean(KEY_SKIP_LOGIN, false)
            .apply()
    }

    fun clearSession(context: Context) {
        getPrefs(context).edit().clear().apply()
    }

    fun signIn(
        context: Context,
        email: String,
        password: String,
        onResult: (AuthResult) -> Unit
    ) {
        worker.execute {
            val primary = requestToken(SUPABASE_PUBLISHABLE_KEY, email, password)
            val finalResult = if (primary.success) {
                primary
            } else {
                // Retry with legacy anon key for compatibility with older projects.
                val fallback = requestToken(SUPABASE_ANON_KEY_LEGACY, email, password)
                if (fallback.success) fallback else primary
            }

            if (finalResult.success) {
                saveSession(
                    context = context,
                    email = email,
                    accessToken = finalResult.accessToken.orEmpty(),
                    refreshToken = finalResult.refreshToken.orEmpty()
                )
                getPrefs(context).edit()
                    .putString(KEY_AUTH_PROVIDER, AuthProvider.SUPABASE_EMAIL.name)
                    .putBoolean(KEY_SKIP_LOGIN, false)
                    .apply()
                postResult(onResult, AuthResult(success = true))
            } else {
                postResult(
                    onResult,
                    AuthResult(success = false, errorMessage = finalResult.errorMessage ?: "Login failed")
                )
            }
        }
    }

    private data class TokenResult(
        val success: Boolean,
        val accessToken: String? = null,
        val refreshToken: String? = null,
        val errorMessage: String? = null
    )

    private fun requestToken(apiKey: String, email: String, password: String): TokenResult {
        val url = "$SUPABASE_URL/auth/v1/token?grant_type=password"
        val json = JSONObject()
            .put("email", email)
            .put("password", password)

        val request = Request.Builder()
            .url(url)
            .addHeader("apikey", apiKey)
            .addHeader("Authorization", "Bearer $apiKey")
            .addHeader("Content-Type", "application/json")
            .post(json.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        return try {
            httpClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (response.isSuccessful) {
                    val payload = JSONObject(body)
                    val accessToken = payload.optString("access_token", "")
                    val refreshToken = payload.optString("refresh_token", "")
                    if (accessToken.isNotBlank()) {
                        TokenResult(
                            success = true,
                            accessToken = accessToken,
                            refreshToken = refreshToken
                        )
                    } else {
                        TokenResult(success = false, errorMessage = "Missing access token from Supabase")
                    }
                } else {
                    val errorText = parseErrorMessage(body)
                    TokenResult(success = false, errorMessage = errorText)
                }
            }
        } catch (io: IOException) {
            TokenResult(success = false, errorMessage = io.message ?: "Network error")
        } catch (ex: Exception) {
            TokenResult(success = false, errorMessage = ex.message ?: "Unexpected login error")
        }
    }

    private fun parseErrorMessage(rawBody: String): String {
        return try {
            val obj = JSONObject(rawBody)
            obj.optString("msg")
                .ifBlank { obj.optString("error_description") }
                .ifBlank { obj.optString("error") }
                .ifBlank { "Authentication failed" }
        } catch (_: Exception) {
            if (rawBody.isNotBlank()) rawBody else "Authentication failed"
        }
    }

    private fun saveSession(context: Context, email: String, accessToken: String, refreshToken: String) {
        getPrefs(context).edit()
            .putString(KEY_USER_EMAIL, email)
            .putString(KEY_ACCESS_TOKEN, accessToken)
            .putString(KEY_REFRESH_TOKEN, refreshToken)
            .apply()
    }

    private fun getPrefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun postResult(callback: (AuthResult) -> Unit, result: AuthResult) {
        mainHandler.post { callback(result) }
    }
}
