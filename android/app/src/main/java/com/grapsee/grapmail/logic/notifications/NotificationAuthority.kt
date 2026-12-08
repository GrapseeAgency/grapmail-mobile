package com.grapsee.grapmail.logic.notifications

import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/**
 * Verifies that an official campaign payload was signed by GrapMail's backend.
 *
 * The public half is an X.509 SubjectPublicKeyInfo (ECDSA P-256) bundled as a
 * string resource; the private half never leaves the server. The signature is
 * DER-encoded `SHA256withECDSA` over the exact base64url `payload` text that
 * arrived - verifying the decoded JSON instead would require a canonical
 * serialisation both sides must keep forever (the backend header says the
 * same).
 *
 * ── WHEN THE BUILD HAS NO KEY YET ───────────────────────────────────────────
 * `unconfigured` means this build predates the founder's key provisioning.
 * The renderer then relies on the FCM channel binding the brief allows: only
 * Google's push infrastructure can reach this app's non-exported
 * FirebaseMessagingService. Once a real key is bundled, an unsigned or
 * badly-signed official payload is dropped, never rendered.
 */
object NotificationAuthority {
    const val UNCONFIGURED = "unconfigured"

    fun isConfigured(publicKeyBase64: String): Boolean =
        publicKeyBase64.isNotBlank() && publicKeyBase64 != UNCONFIGURED

    /** First 16 hex of SHA-256 over the SPKI DER, matching the backend's kid. */
    fun keyId(publicKeyBase64: String): String? = runCatching {
        val der = Base64.getDecoder().decode(publicKeyBase64)
        MessageDigest.getInstance("SHA-256").digest(der).joinToString("") { "%02x".format(it) }.take(16)
    }.getOrNull()

    fun verify(payload: String, signatureBase64Url: String, publicKeyBase64: String): Boolean {
        if (payload.isEmpty() || signatureBase64Url.isEmpty() || !isConfigured(publicKeyBase64)) return false
        return runCatching {
            val der = Base64.getDecoder().decode(publicKeyBase64)
            val key = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(der))
            val signature = Base64.getUrlDecoder().decode(signatureBase64Url)
            Signature.getInstance("SHA256withECDSA").run {
                initVerify(key)
                update(payload.toByteArray(Charsets.UTF_8))
                verify(signature)
            }
        }.getOrDefault(false)
    }
}
