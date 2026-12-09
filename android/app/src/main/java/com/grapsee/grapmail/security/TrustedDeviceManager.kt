package com.grapsee.grapmail.security

import android.content.Context
import androidx.fragment.app.FragmentActivity
import com.grapsee.grapmail.R
import com.grapsee.grapmail.ui.i18n.CoreStrings
import com.grapsee.grapmail.data.Api
import com.grapsee.grapmail.data.DeviceEnrollRequest
import com.grapsee.grapmail.data.SessionStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Enrollment orchestration for this device's identity key.
 *
 * ── THE RULE ───────────────────────────────────────────────────────────────
 * Enroll once per installation, per account, right after a sign-in lands. The
 * enroll endpoint is an upsert keyed on `installationId` (the `x-device-id`
 * [DeviceId] carries), so a repeat with the same key re-confirms rather than
 * duplicates — but the call still costs a round trip, and the flag below is
 * what keeps every launch from paying it. The flag is stored per account
 * email, because one handset can hold several GrapMail accounts and each
 * enrollment binds the key to ONE account's device list.
 *
 * The flag records "this device already told that account about this key". It
 * is not proof the server still trusts the device — a revoke on the web clears
 * nothing here — which is why [requestReEnroll] exists: the trusted-devices
 * screen calls it after a revoke of this device's own row, and the next
 * sign-in re-offers the key instead of assuming the old grant stands.
 *
 * Everything is best-effort: a refusal here must never block the sign-in that
 * triggered it. The next sign-in retries, because a failed enroll does not set
 * the flag.
 */
object TrustedDeviceManager {

    private const val PREFS = "grapmail-trusted-device"
    private const val KEY_ENROLLED_PREFIX = "enrolled."
    private const val KEY_DEVICE_ID_PREFIX = "deviceRow."
    private const val KEY_PROVEN_PREFIX = "credentialProven."

    /**
     * What one [enroll] attempt achieved.
     *
     * The enrollment ledger and the credential proof are two different facts:
     * the first says the server was told about this install's key, the second
     * says the install actually signed a challenge with it. Only the second
     * needs the biometric prompt, and only the second can fail silently in the
     * background (a gated key with no Activity cannot be released). Reporting
     * them apart is what lets the devices screen offer the proof again instead
     * of hiding its action behind a ledger entry that was already set.
     */
    enum class EnrollOutcome {
        /** The ledger said this account was already enrolled and nothing was asked. */
        Skipped,

        /** The server holds the key, but the credential proof did not verify. */
        EnrolledUnproven,

        /** The server holds the key and the hardware credential proved it. */
        EnrolledAndProven,
    }

    /** Application-lifetime, shared with the push sync: enrollment outlives the screen. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val enrollLock = Mutex()

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun enrolledKey(address: String) = KEY_ENROLLED_PREFIX + address.lowercase()

    private fun deviceIdKey(address: String) = KEY_DEVICE_ID_PREFIX + address.lowercase()

    private fun provenKey(address: String) = KEY_PROVEN_PREFIX + address.lowercase()

    /** The server-side device row id this enrollment produced, if known. The
     *  trusted-devices screen reads it to mark "This device" on the list. */
    fun enrolledDeviceRowId(context: Context, address: String): String? =
        prefs(context).getString(deviceIdKey(address), null)?.takeIf(String::isNotBlank)

    /**
     * Whether this install's hardware credential was last proven for the
     * account. The ledger above only records that the server was told about
     * the key; a gated key cannot be released without an Activity, so the
     * background enrollment can succeed while the proof does not. The devices
     * screen reads this to keep its action until the proof actually lands.
     */
    fun credentialProven(context: Context, address: String): Boolean =
        prefs(context).getBoolean(provenKey(address), false)

    /**
     * Fire-and-forget entry for the sign-in doors. One completed sign-in, one
     * enrollment attempt; a process death mid-enroll costs nothing but a
     * retry at the next sign-in, because the flag is only written on success.
     */
    fun enrollAfterSignInAsync(context: Context) {
        scope.launch { enrollAfterSignIn(context.applicationContext) }
    }

    /**
     * Enroll this device for every account that currently holds a session and
     * has not been told about this key yet. Runs the keystore work inline —
     * key generation is a one-time, sub-second TEE operation — and the network
     * call on the caller's dispatcher (IO).
     */
    suspend fun enrollAfterSignIn(context: Context) {
        val sessions = SessionStore.snapshotAll(context)
        for (stored in sessions) {
            try {
                val session = com.grapsee.grapmail.data.SessionRefresh.forAccount(context, stored.id) ?: continue
                enroll(context, session.token, session.address)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // One account's refusal does not stop the others; the flag is
                // unset, so the next sign-in retries this enrollment.
            }
        }
    }

    /**
     * The upsert itself, guarded so a double fire (sign-in + a fast refresh)
     * cannot send two enroll bodies for the same account in one instant.
     *
     * [activity] is optional: background sign-in enrollment has no prompt to
     * show, while the trusted-devices screen passes its host so a
     * biometric-gated key can actually be released for the credential proof
     * that follows the enroll.
     *
     * [explicit] is the person's own tap ("Trust this device"): it overrides
     * the once-per-account ledger, because that ledger records what this
     * install already told the server, not what the server still trusts. A
     * revoke elsewhere leaves the ledger set, so without the override the
     * button would do nothing at all.
     */
    suspend fun enroll(
        context: Context,
        token: String,
        address: String,
        activity: FragmentActivity? = null,
        explicit: Boolean = false,
    ): EnrollOutcome {
        var outcome = EnrollOutcome.Skipped
        enrollLock.withLock {
            val preferences = prefs(context)
            if (!shouldAttemptEnrollment(preferences.getBoolean(enrolledKey(address), false), explicit)) {
                return@withLock
            }
            // The context decides the key's biometric gate at generation time:
            // a device with strong biometrics gets a per-operation-gated key,
            // everything else the declared no-biometric fallback.
            val publicKey = DeviceKeyManager.ensurePublicKeyBase64(context)
                ?: throw IllegalStateException(CoreStrings.get(R.string.core_devicekey_create_failed) { "The device key could not be created." })
            val response = Api.enrollDevice(
                token,
                DeviceEnrollRequest(
                    installationId = com.grapsee.grapmail.data.DeviceId.value,
                    platform = "android",
                    publicKey = publicKey,
                    displayName = DeviceKeyManager.deviceDisplayName(),
                    keyAlgorithm = DeviceKeyManager.KEY_ALGORITHM,
                ),
            )
            preferences.edit()
                .putBoolean(enrolledKey(address), true)
                .putString(deviceIdKey(address), response.device?.id ?: "")
                .apply()
            // Play Integrity's verdict for the row just written, whenever the
            // deployment is configured for it; unconfigured, this is a quiet
            // no-op — the same discipline as push without its Firebase config.
            IntegrityClient.attestAfterEnrollmentAsync(context, token, response.device?.id)
            // The enroll row names this installation; the credential proof
            // binds it to the hardware key. A failed proof must not undo a
            // successful enrollment, but it must not be forgotten either: a
            // gated key without an Activity answers false instead of prompting
            // from the background, so the outcome is recorded and the devices
            // screen offers the proof again where a prompt can actually run.
            val proven = runCatching { DeviceCredentialManager.prove(context, token, activity) }
                .getOrDefault(false)
            preferences.edit().putBoolean(provenKey(address), proven).apply()
            outcome = if (proven) EnrollOutcome.EnrolledAndProven else EnrollOutcome.EnrolledUnproven
        }
        return outcome
    }

    /**
     * Forget the enrollment flag for one account: the next sign-in sends the
     * key again. Used after revoking THIS device's own row, and by the
     * trusted-devices screen's explicit re-enroll action.
     */
    fun requestReEnroll(context: Context, address: String) {
        prefs(context).edit()
            .putBoolean(enrolledKey(address), false)
            .remove(deviceIdKey(address))
            .putBoolean(provenKey(address), false)
            .apply()
    }
}

/**
 * Whether one enrollment attempt should run.
 *
 * The automatic paths (sign-in, launch) skip an account the ledger says the
 * server was already told about. An explicit tap always attempts: the ledger
 * records what this install sent, not what the server still trusts, and a
 * revoke from another surface leaves it set.
 */
internal fun shouldAttemptEnrollment(alreadyEnrolled: Boolean, explicit: Boolean): Boolean =
    explicit || !alreadyEnrolled

/**
 * Whether the trusted-devices screen must still offer its trust action.
 *
 * Three independent reasons remain even after a successful enrollment:
 *  - the hardware key is gone (a lock-screen change can invalidate it), so the
 *    server's row names a key this install no longer holds;
 *  - the server row vanished or was revoked, so there is nothing to trust;
 *  - the credential proof never verified (a gated key cannot be released in
 *    the background), so the row exists but this device never confirmed it.
 *
 * The last one is the case a single "enrolled" ledger entry used to hide
 * forever: the action disappeared after the upsert even when the proof that
 * follows it had failed, and nothing ever retried.
 */
internal fun trustActionNeeded(
    hasLocalKey: Boolean,
    ownRowPresent: Boolean,
    proofVerified: Boolean,
): Boolean = !hasLocalKey || !ownRowPresent || !proofVerified
