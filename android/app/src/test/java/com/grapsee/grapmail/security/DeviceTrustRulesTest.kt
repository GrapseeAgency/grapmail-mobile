package com.grapsee.grapmail.security

import androidx.biometric.BiometricManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The two trust rules that fail invisibly on a device:
 *
 *  - a biometric-only prompt without a negative button is refused by
 *    PromptInfo.build() before anything is shown, and
 *  - the once-per-account enrollment ledger must not turn the person's own
 *    "Trust this device" tap into a no-op.
 */
class DeviceTrustRulesTest {

    @Test
    fun theDeviceKeyPromptIsBiometricOnlyAndAlwaysCarriesANegativeButton() {
        val options = DeviceKeyManager.deviceKeyPromptOptions("Cancel")
        assertEquals(
            BiometricManager.Authenticators.BIOMETRIC_STRONG,
            options.allowedAuthenticators,
        )
        assertFalse(
            "the key is BIOMETRIC_STRONG-gated, so the prompt must not offer device credential",
            (options.allowedAuthenticators and BiometricManager.Authenticators.DEVICE_CREDENTIAL) != 0,
        )
        assertTrue(
            "PromptInfo.build() throws when a biometric-only prompt has no negative button",
            !options.negativeButtonText.isNullOrBlank(),
        )
    }

    @Test
    fun aBlankCancelLabelStillLeavesThePromptWithANegativeButton() {
        assertTrue(!DeviceKeyManager.deviceKeyPromptOptions("  ").negativeButtonText.isNullOrBlank())
    }

    @Test
    fun anExplicitTapEnrollsEvenWhenTheLedgerSaysAlreadyDone() {
        assertTrue(shouldAttemptEnrollment(alreadyEnrolled = true, explicit = true))
        assertFalse(shouldAttemptEnrollment(alreadyEnrolled = true, explicit = false))
        assertTrue(shouldAttemptEnrollment(alreadyEnrolled = false, explicit = false))
    }

    /**
     * The action used to hide as soon as the enroll upsert wrote its ledger
     * entry - even when the credential proof that follows it failed because a
     * gated key had no Activity to prompt from. Nothing retried after that, so
     * the proof could never land on a biometric device.
     */
    @Test
    fun theTrustActionStaysUntilTheCredentialIsActuallyProven() {
        assertTrue(
            "an enrolled row whose proof never verified still needs the action",
            trustActionNeeded(hasLocalKey = true, ownRowPresent = true, proofVerified = false),
        )
        assertFalse(
            "a proven key with a live row has nothing left to do",
            trustActionNeeded(hasLocalKey = true, ownRowPresent = true, proofVerified = true),
        )
        assertTrue(
            "a vanished local key can be re-created by the same action",
            trustActionNeeded(hasLocalKey = false, ownRowPresent = true, proofVerified = true),
        )
        assertTrue(
            "a revoked or vanished server row reopens the action",
            trustActionNeeded(hasLocalKey = true, ownRowPresent = false, proofVerified = true),
        )
    }
}
