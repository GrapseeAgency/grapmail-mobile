package com.grapsee.grapmail.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

@Serializable
data class NativeOAuthClientInfo(
    val name: String = "",
    @SerialName("client_id") val clientId: String = "",
    @SerialName("logo_uri") val logoUri: String? = null,
    @SerialName("client_uri") val clientUri: String? = null,
    @SerialName("policy_uri") val policyUri: String? = null,
    @SerialName("tos_uri") val tosUri: String? = null,
    val verified: Boolean = false,
)

@Serializable
data class NativeOAuthScopeDetail(
    val name: String = "",
    val description: String = "",
    val sensitivity: String = "basic",
)

@Serializable
data class NativeOAuthSessionDto(
    @SerialName("session_id") val sessionId: String = "",
    val status: String = "",
    val client: NativeOAuthClientInfo = NativeOAuthClientInfo(),
    val scopes: List<String> = emptyList(),
    @SerialName("scope_details") val scopeDetails: List<NativeOAuthScopeDetail> = emptyList(),
    @SerialName("redirect_uri") val redirectUri: String = "",
)

@Serializable
data class NativeOAuthApproveDto(
    @SerialName("consent_required") val consentRequired: Boolean = false,
    val client: NativeOAuthClientInfo? = null,
    val scopes: List<String> = emptyList(),
    @SerialName("scope_details") val scopeDetails: List<NativeOAuthScopeDetail> = emptyList(),
    val redirect: String? = null,
    val code: String? = null,
)

@Serializable
data class NativeOAuthDenyDto(
    val redirect: String? = null,
)

@Serializable
private data class NativeOAuthApproveRequest(
    val consent: Boolean,
    @SerialName("granted_scopes") val grantedScopes: List<String>? = null,
)

@Serializable
private data class NativeOAuthErrorDto(
    val error: String? = null,
    @SerialName("error_description") val errorDescription: String? = null,
)

/**
 * Client for the native Sign in with Grapsee handoff (`/api/oauth/native/sessions/:id`).
 *
 * Uses the same deployment base URL as [Api.BASE] (`https://grapsee.com/api`) and authenticates
 * approval calls with the chosen account's bearer token from [SessionStore].
 */
object NativeOAuthApi {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    private fun sessionUrl(sessionId: String, suffix: String = ""): String {
        val base = Api.BASE.trimEnd('/')
        val encoded = URLEncoder.encode(sessionId, "UTF-8")
        return "$base/oauth/native/sessions/$encoded$suffix"
    }

    suspend fun getSession(sessionId: String): Result<NativeOAuthSessionDto> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url(sessionUrl(sessionId))
                .get()
                .header("Accept", "application/json")
                .build()
            http.newCall(req).execute().use { res ->
                val body = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    val err = runCatching { json.decodeFromString<NativeOAuthErrorDto>(body) }.getOrNull()
                    throw IllegalStateException(
                        err?.errorDescription?.takeIf { it.isNotBlank() }
                            ?: "This sign-in session is missing or has expired."
                    )
                }
                json.decodeFromString<NativeOAuthSessionDto>(body)
            }
        }
    }

    suspend fun approve(
        sessionId: String,
        bearerToken: String,
        consent: Boolean,
        grantedScopes: List<String>? = null,
    ): Result<NativeOAuthApproveDto> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = json.encodeToString(
                NativeOAuthApproveRequest.serializer(),
                NativeOAuthApproveRequest(
                    consent = consent,
                    grantedScopes = if (consent) grantedScopes else null,
                ),
            )
            val req = Request.Builder()
                .url(sessionUrl(sessionId, "/approve"))
                .post(payload.toRequestBody(jsonMedia))
                .header("Accept", "application/json")
                .header("Authorization", "Bearer $bearerToken")
                .build()
            http.newCall(req).execute().use { res ->
                val body = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    val err = runCatching { json.decodeFromString<NativeOAuthErrorDto>(body) }.getOrNull()
                    throw IllegalStateException(
                        err?.errorDescription?.takeIf { it.isNotBlank() }
                            ?: "Could not approve sign-in (HTTP ${res.code})."
                    )
                }
                json.decodeFromString<NativeOAuthApproveDto>(body)
            }
        }
    }

    suspend fun deny(sessionId: String): Result<NativeOAuthDenyDto> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url(sessionUrl(sessionId, "/deny"))
                .post("{}".toRequestBody(jsonMedia))
                .header("Accept", "application/json")
                .build()
            http.newCall(req).execute().use { res ->
                val body = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    val err = runCatching { json.decodeFromString<NativeOAuthErrorDto>(body) }.getOrNull()
                    throw IllegalStateException(
                        err?.errorDescription?.takeIf { it.isNotBlank() }
                            ?: "Could not cancel sign-in (HTTP ${res.code})."
                    )
                }
                json.decodeFromString<NativeOAuthDenyDto>(body)
            }
        }
    }
}
