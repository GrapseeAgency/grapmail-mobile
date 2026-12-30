package com.grapsee.grapmail.logic

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.android.installreferrer.api.InstallReferrerClient
import com.android.installreferrer.api.InstallReferrerStateListener
import com.grapsee.grapmail.data.Api
import com.grapsee.grapmail.data.SessionRefresh
import com.grapsee.grapmail.data.SessionSnapshot
import com.grapsee.grapmail.data.SessionStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import kotlin.coroutines.resume

data class NativeSignInRequest(
    val sessionId: String,
    val clientName: String,
    val scopes: List<String>,
    val redirectUri: String,
    val status: String,
)

object SignInWithGrapsee {
    private val jsonMedia = "application/json".toMediaType()
    private val client = OkHttpClient()
    private const val REFERRER_PREFS = "grapmail-signin-referrer"
    private const val REFERRER_CONSUMED = "consumed"
    private val TOKEN_KEYS = setOf("access_token", "refresh_token", "id_token", "token")

    private fun url(path: String) = Api.BASE.trimEnd('/') + path

    private fun parseBody(raw: String): JSONObject =
        runCatching { JSONObject(raw) }.getOrElse { JSONObject() }

    suspend fun load(sessionId: String): NativeSignInRequest = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url("/oauth/native/sessions/$sessionId")).get().build()
        client.newCall(request).execute().use { response ->
            val body = parseBody(response.body?.string().orEmpty())
            if (!response.isSuccessful) {
                throw IllegalStateException(body.optString("error_description", "This sign-in session is not available."))
            }
            val scopes = body.optJSONArray("scopes")
            NativeSignInRequest(
                sessionId = sessionId,
                clientName = body.optJSONObject("client")?.optString("name").orEmpty().ifBlank { "An app" },
                scopes = buildList {
                    if (scopes != null) for (i in 0 until scopes.length()) add(scopes.getString(i))
                },
                redirectUri = body.optString("redirect_uri"),
                status = body.optString("status"),
            )
        }
    }

    suspend fun bearer(context: Context, account: SessionSnapshot): String {
        val fresh = SessionRefresh.forAccount(context, account.id)
        return fresh?.token ?: account.token
    }

    suspend fun approve(context: Context, sessionId: String, token: String, consent: Boolean): String =
        withContext(Dispatchers.IO) {
            val payload = JSONObject().put("consent", consent).toString()
            val request = Request.Builder()
                .url(url("/oauth/native/sessions/$sessionId/approve"))
                .header("Authorization", "Bearer $token")
                .post(payload.toRequestBody(jsonMedia))
                .build()
            client.newCall(request).execute().use { response ->
                val body = parseBody(response.body?.string().orEmpty())
                if (response.code == 200 && body.optBoolean("consent_required")) {
                    return@withContext "consent_required"
                }
                if (!response.isSuccessful) {
                    throw IllegalStateException(body.optString("error_description", "The account could not be authorized."))
                }
                safeReturn(body.optString("redirect"))
                    ?: throw IllegalStateException("The sign-in return did not carry a one-time code.")
            }
        }

    suspend fun deny(sessionId: String): String = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url("/oauth/native/sessions/$sessionId/deny"))
            .post("{}".toRequestBody(jsonMedia))
            .build()
        client.newCall(request).execute().use { response ->
            val body = parseBody(response.body?.string().orEmpty())
            if (!response.isSuccessful) {
                throw IllegalStateException(body.optString("error_description", "The request could not be declined."))
            }
            safeReturn(body.optString("redirect"))
                ?: throw IllegalStateException("The declined request did not return to the app.")
        }
    }

    /**
     * The client redirect may carry a one-time `code` or an OAuth `error`.
     * Tokens never travel on this URL.
     */
    fun safeReturn(redirect: String?): String? {
        if (redirect.isNullOrBlank()) return null
        val uri = runCatching { java.net.URI(redirect) }.getOrNull() ?: return null
        val params = queryMap(uri.rawQuery ?: uri.query)
        if (TOKEN_KEYS.any { params.containsKey(it) }) return null
        val fragment = uri.rawFragment ?: uri.fragment.orEmpty()
        if (TOKEN_KEYS.any { fragment.contains(it) }) return null
        val code = params["code"].orEmpty()
        val error = params["error"].orEmpty()
        if (code.isBlank() && error.isBlank()) return null
        return redirect
    }

    fun openRedirect(context: Context, redirect: String) {
        val safe = safeReturn(redirect) ?: return
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(safe)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Play returns the install referrer for 90 days; consume it once. */
    suspend fun installReferrerSession(context: Context): String? {
        val prefs = context.getSharedPreferences(REFERRER_PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(REFERRER_CONSUMED, false)) return null
        return suspendCancellableCoroutine { cont ->
            val referrerClient = InstallReferrerClient.newBuilder(context).build()
            referrerClient.startConnection(object : InstallReferrerStateListener {
                override fun onInstallReferrerSetupFinished(responseCode: Int) {
                    val session = if (responseCode == InstallReferrerClient.InstallReferrerResponse.OK) {
                        val raw = runCatching { referrerClient.installReferrer.installReferrer }.getOrNull()
                        prefs.edit().putBoolean(REFERRER_CONSUMED, true).apply()
                        sessionFromReferrer(raw)
                    } else null
                    runCatching { referrerClient.endConnection() }
                    if (cont.isActive) cont.resume(session)
                }

                override fun onInstallReferrerServiceDisconnected() {
                    if (cont.isActive) cont.resume(null)
                }
            })
            cont.invokeOnCancellation { runCatching { referrerClient.endConnection() } }
        }
    }

    fun sessionFromReferrer(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val decoded = runCatching {
            URLDecoder.decode(raw, StandardCharsets.UTF_8.name())
        }.getOrDefault(raw)
        val query = decoded.substringAfter('?', decoded).removePrefix("?")
        query.split('&').forEach { pair ->
            if (pair.substringBefore('=') == "session") {
                return DeepLinks.signInSession(pair.substringAfter('=', ""))
            }
        }
        return DeepLinks.signInSession(decoded.trim())
    }

    suspend fun accounts(context: Context) = SessionStore.snapshotAll(context)

    private fun queryMap(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        return raw.split('&').mapNotNull { pair ->
            if (pair.isBlank()) null
            else pair.substringBefore('=') to pair.substringAfter('=', "")
        }.toMap()
    }
}
