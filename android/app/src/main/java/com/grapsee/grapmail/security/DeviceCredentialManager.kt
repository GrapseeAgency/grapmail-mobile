package com.grapsee.grapmail.security

import android.content.Context
import androidx.fragment.app.FragmentActivity
import com.grapsee.grapmail.data.Api
import com.grapsee.grapmail.data.DeviceCredentialChallengeRequest
import com.grapsee.grapmail.data.DeviceCredentialVerifyRequest
import com.grapsee.grapmail.data.DeviceId
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Recognition with the hardware-backed device key.
 *
 * ── WHY ────────────────────────────────────────────────────────────────────
 * `x-device-id` is an installation identifier the app itself holds and writes:
 * on its own it is an assertion, not a proof. The credential flow makes it a
 * proof: the server registers the EC P-256 public half of [DeviceKeyManager]'s
 * AndroidKeyStore key against this installation, mints a single-use nonce
 * (two-minute life), and accepts the installation only when it verifies a
 * SHA256withECDSA signature over that nonce. The private half never leaves the
 * TEE, so nothing here can be copied to another device.
 *
 * ── THE MESSAGE IS THE NONCE TEXT ───────────────────────────────────────────
 * The server hashes the UTF-8 bytes of the nonce STRING exactly as it sent it
 * (base64 text). Signing the decoded random bytes instead would sign a
 * different message and the verify would fail with no visible reason; this is
 * the one contract detail that must not drift.
 *
 * ── THE BIOMETRIC GATE ──────────────────────────────────────────────────────
 * A key generated with `setUserAuthenticationRequired(true)` refuses to sign
 * without the person's confirmation. When an Activity is available the
 * signature goes through [DeviceKeyManager.signWithBiometricPrompt], so the
 * prompt and the signing are the same act. In a background enrollment there is
 * no prompt to show: an unlocked key signs directly, and a gated one answers
 * null honestly rather than silently weakening anything. The trusted-devices
 * screen re-runs the proof with an Activity, which is where a gated key can
 * actually be released.
 */
object DeviceCredentialManager {

    /**
     * One proof of this installation's hardware key, or false.
     *
     * Best-effort by design: a false answer means "not proven now", never
     * "this device is untrusted" — the caller decides what to show. Exceptions
     * from the network surface to the caller; the key itself never throws.
     */
    suspend fun prove(
        context: Context,
        token: String,
        activity: FragmentActivity? = null,
    ): Boolean {
        // Generation is idempotent; an absent key means the keystore refused,
        // and there is nothing to prove with.
        val publicKey = DeviceKeyManager.ensurePublicKeyBase64(context) ?: return false
        val challenge = Api.deviceCredentialChallenge(
            token,
            DeviceCredentialChallengeRequest(
                installationId = DeviceId.value,
                publicKey = publicKey,
            ),
        )
        val challengeId = challenge.challengeId?.takeIf(String::isNotBlank) ?: return false
        val nonce = challenge.nonce?.takeIf(String::isNotBlank) ?: return false
        val message = nonce.toByteArray(Charsets.UTF_8)

        val signature = (if (activity != null && !DeviceKeyManager.isUnlockedKey()) {
            // The prompt releases the Keystore Signature; only that Signature
            // can complete the operation, so possession is something the
            // person confirmed.
            suspendCancellableCoroutine<String?> { continuation ->
                DeviceKeyManager.signWithBiometricPrompt(activity, message) { signed ->
                    // Leaving the screen cancels the scope; resuming a dead
                    // continuation would throw inside the prompt callback.
                    if (continuation.isActive) continuation.resume(signed)
                }
            }
        } else {
            DeviceKeyManager.sign(message)
        }) ?: return false

        val verified = Api.deviceCredentialVerify(
            token,
            DeviceCredentialVerifyRequest(challengeId = challengeId, signature = signature),
        )
        return verified.success && verified.verified
    }
}
