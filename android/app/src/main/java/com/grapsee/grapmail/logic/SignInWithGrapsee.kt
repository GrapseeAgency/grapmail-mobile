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
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import kotlin.coroutines.resume

data class NativeSignInScope(
    val name: String,
    val description: String,
    val sensitivity: String = "basic",
)

data class NativeSignInRequest(
    val sessionId: String,
    val clientName: String,
    val clientVerified: Boolean,
    val logoUri: String?,
    val policyUri: String?,
    val tosUri: String?,
    val scopes: List<NativeSignInScope>,
    val redirectUri: String,
    val redirectHost: String,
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

    private fun safeHttps(raw: String?): String? {
        val v = raw?.trim().orEmpty()
        if (v.isEmpty()) return null
        val uri = runCatching { URI(v) }.getOrNull() ?: return null
        return if (uri.scheme?.equals("https", ignoreCase = true) == true) v else null
    }

    private fun hostOrScheme(redirectUri: String): String {
        val uri = runCatching { URI(redirectUri) }.getOrNull() ?: return ""
        return uri.host?.takeIf { it.isNotBlank() } ?: uri.scheme.orEmpty()
    }

    private fun fallbackScopeDescription(name: String): String = when (name) {
        "openid" -> "Confirm which Grapsee account you are using."
        "profile" -> "Your name and profile picture."
        "email" -> "Your email address and whether it is verified."
        "offline_access" -> "Stay connected after you close the app."
        "mail.readonly" -> "Read your GrapMail messages."
        "mail.modify" -> "Read and organize your GrapMail messages."
        "mail.send" -> "Send mail from your GrapMail address."
        "grapmail" -> "Your GrapMail address."
        "premium" -> "Your plan and account type."
        else -> name
    }

    suspend fun load(sessionId: String): NativeSignInRequest = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url("/oauth/native/sessions/$sessionId")).get().build()
        client.newCall(request).execute().use { response ->
            val body = parseBody(response.body?.string().orEmpty())
            if (!response.isSuccessful) {
                throw IllegalStateException(body.optString("error_description", "This sign-in session is not available."))
            }
            val clientObj = body.optJSONObject("client")
            val detailsArr = body.optJSONArray("scope_details")
            val scopeNames = body.optJSONArray("scopes")
            val parsedScopes = buildList {
                if (detailsArr != null && detailsArr.length() > 0) {
                    for (i in 0 until detailsArr.length()) {
                        val item = detailsArr.optJSONObject(i) ?: continue
                        val name = item.optString("name")
                        if (name.isBlank()) continue
                        add(
                            NativeSignInScope(
                                name = name,
                                description = item.optString("description").ifBlank { fallbackScopeDescription(name) },
                                sensitivity = item.optString("sensitivity", "basic"),
                            ),
                        )
                    }
                } else if (scopeNames != null) {
                    for (i in 0 until scopeNames.length()) {
                        val name = scopeNames.getString(i)
                        add(NativeSignInScope(name = name, description = fallbackScopeDescription(name)))
                    }
                }
            }
            val redirectUri = body.optString("redirect_uri")
            NativeSignInRequest(
                sessionId = sessionId,
                clientName = clientObj?.optString("name").orEmpty().ifBlank { "An app" },
                clientVerified = clientObj?.optBoolean("verified", false) == true,
                logoUri = safeHttps(clientObj?.optString("logo_uri")),
                policyUri = safeHttps(clientObj?.optString("policy_uri")),
                tosUri = safeHttps(clientObj?.optString("tos_uri")),
                scopes = parsedScopes,
                redirectUri = redirectUri,
                redirectHost = hostOrScheme(redirectUri),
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
        val uri = runCatching { URI(redirect) }.getOrNull() ?: return null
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
