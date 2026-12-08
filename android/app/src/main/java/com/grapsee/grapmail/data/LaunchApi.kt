package com.grapsee.grapmail.data

import com.grapsee.grapmail.BuildConfig
import com.grapsee.grapmail.R
import com.grapsee.grapmail.logic.notifications.NotificationCapabilities
import com.grapsee.grapmail.ui.i18n.CoreStrings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import java.util.concurrent.TimeUnit

@Serializable
data class ActionResponse(val success: Boolean = false, val message: String? = null, val error: String? = null)

/**
 * One row of the push_devices table, as the register route answers it. `id`
 * is the mute handle: every later per-account preference write addresses THIS
 * row, so the client keeps it beside the account the registration ran for.
 */
@Serializable
data class PushDeviceDto(
    val id: String = "",
    val platform: String = "",
    val deviceId: String = "",
    val createdAt: String? = null,
    val lastSeenAt: String? = null,
)

@Serializable
data class RegisterPushResponse(
    val success: Boolean = false,
    val device: PushDeviceDto? = null,
    val previewSecret: String? = null,
    val previewDevice: String? = null,
    val message: String? = null,
    val error: String? = null,
)

/** The production instance is built by `Api.launchApi` with the API certificate
 * pinner applied (same `apiPinner()` as Api's own client); the default client
 * below is only for tests and must not be used for production calls.
 * These writes must never be replayed with another account's bearer, even after a 401.
 * No authenticator, redirects, automatic retries, response-body logging, or global expiry event. */
internal class LaunchApi(
    private val base: String,
    private val deviceId: String,
    private val userAgent: String,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
        .connectTimeout(15, TimeUnit.SECONDS).callTimeout(30, TimeUnit.SECONDS).build(),
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun deleteAccount(token: String, password: String): ActionResponse = post(
        "/grapsee/auth/account/delete", token,
        buildJsonObject { put("password", password) }.toString(),
    )

    suspend fun registerPush(token: String, pushToken: String, genericPreview: Boolean?): RegisterPushResponse = send(
        "POST", "/grapsee/grapmail/push/register", token,
        buildJsonObject {
            put("platform", "android")
            put("token", pushToken)
            put("deviceId", deviceId)
            genericPreview?.let { put("preview", if (it) "generic" else "full") }
            // What this installation is and can render: the server targets
            // campaigns by app version and by capability, and a device that
            // never reports a version is never treated as outdated.
            put("appVersion", BuildConfig.VERSION_CODE)
            put("appVersionName", BuildConfig.VERSION_NAME)
            put("locale", java.util.Locale.getDefault().toLanguageTag())
            put("capabilities", buildJsonArray { NotificationCapabilities.ALL.forEach { add(it) } })
        }.toString(),
    ) { status, text ->
        // The 201 body is the registration's whole record; `device.id` is the
        // handle the per-account mute addresses. A blank 2xx body is read the
        // way the unregister's 204 is — the status is the confirmation — but
        // then no row id is known, and a caller that stores none is honest
        // about it rather than inventing one.
        if (text.isBlank()) return@send RegisterPushResponse(success = true)
        val result = json.decodeFromString<RegisterPushResponse>(text)
        if (!result.success) throw ApiException(status, null, CoreStrings.get(R.string.core_launch_not_confirmed) { "The server did not confirm the request." })
        result
    }

    /** Same path, DELETE, the token to retire in the body. Best-effort at the
     *  call site: a refusal here must not block the sign-out it runs beside. */
    suspend fun unregisterPush(token: String, pushToken: String): ActionResponse = send(
        "DELETE", "/grapsee/grapmail/push/register", token,
        buildJsonObject { put("token", pushToken) }.toString(),
    )

    /** Opened / dismissed / acknowledged, for the admin's delivery records.
     *  Best-effort at the call site: the notification action already happened. */
    suspend fun notificationReceipt(token: String, campaignId: String, event: String): ActionResponse = send(
        "POST", "/grapsee/grapmail/notifications/receipts", token,
        buildJsonObject {
            put("campaignId", campaignId)
            put("event", event)
        }.toString(),
    )

    private suspend fun post(path: String, token: String, body: String): ActionResponse =
        send("POST", path, token, body)

    private suspend fun send(method: String, path: String, token: String, body: String): ActionResponse =
        send(method, path, token, body) { status, text ->
            // The unregister's 204 carries no body by contract: the status is
            // the confirmation, and decoding "" would invent a failure the
            // server did not send.
            if (text.isBlank()) return@send ActionResponse(success = true)
            val result = json.decodeFromString<ActionResponse>(text)
            if (!result.success) throw ApiException(status, null, CoreStrings.get(R.string.core_launch_not_confirmed) { "The server did not confirm the request." })
            result
        }

    private suspend fun <T> send(
        method: String,
        path: String,
        token: String,
        body: String,
        read: (status: Int, text: String) -> T,
    ): T = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(base.trimEnd('/') + path)
            .header("authorization", "Bearer $token")
            .header("x-device-id", deviceId).header("user-agent", userAgent)
            .method(method, body.toRequestBody("application/json".toMediaType())).build()
        client.newCall(request).execute().use { response ->
            // Do not display an untrusted body that could echo credentials.
            if (!response.isSuccessful) throw ApiException(response.code, null, when (response.code) {
                401 -> CoreStrings.get(R.string.core_launch_auth_refused) { "Authentication was refused. Check the password or sign in again." }
                429 -> CoreStrings.get(R.string.core_launch_rate_limited) { "Too many attempts. Try again later." }
                else -> CoreStrings.get(R.string.core_launch_unconfirmed_status, response.code) { "The request could not be confirmed (${response.code})." }
            })
            read(response.code, response.body?.string().orEmpty())
        }
    }
}
