package com.grapsee.grapmail.logic.notifications

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64

/**
 * ECDSA verification of campaign payloads, with a keypair generated in the
 * test: the phone's half must accept a real signature over the exact payload
 * string and reject everything else. The backend signs with Node's
 * SHA256withECDSA, the same DER signature Java verifies.
 */
class NotificationAuthorityTest {

    private fun keypair(): KeyPair =
        KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()

    private fun publicKeyBase64(pair: KeyPair): String =
        Base64.getEncoder().encodeToString(pair.public.encoded)

    private fun sign(payload: String, pair: KeyPair): String {
        val signature = Signature.getInstance("SHA256withECDSA").run {
            initSign(pair.private)
            update(payload.toByteArray(Charsets.UTF_8))
            sign()
        }
        return Base64.getUrlEncoder().withoutPadding().encodeToString(signature)
    }

    @Test
    fun `a signature over the exact payload verifies`() {
        val pair = keypair()
        val payload = Base64.getUrlEncoder().withoutPadding()
            .encodeToString("""{"v":1,"id":"c1"}""".toByteArray())
        assertTrue(NotificationAuthority.verify(payload, sign(payload, pair), publicKeyBase64(pair)))
    }

    @Test
    fun `a tampered payload or a different key is refused`() {
        val pair = keypair()
        val payload = "eyJ2IjoxLCJpZCI6ImMxIn0"
        val signature = sign(payload, pair)
        assertFalse(NotificationAuthority.verify(payload + "x", signature, publicKeyBase64(pair)))
        assertFalse(NotificationAuthority.verify(payload, signature, publicKeyBase64(keypair())))
        assertFalse(NotificationAuthority.verify(payload, "not-a-signature", publicKeyBase64(pair)))
    }

    @Test
    fun `an unconfigured build verifies nothing`() {
        val pair = keypair()
        val payload = "abc"
        assertFalse(NotificationAuthority.isConfigured(NotificationAuthority.UNCONFIGURED))
        assertFalse(NotificationAuthority.verify(payload, sign(payload, pair), NotificationAuthority.UNCONFIGURED))
        assertFalse(NotificationAuthority.verify(payload, sign(payload, pair), ""))
    }

    @Test
    fun `the key id is the backend's 16 hex chars and follows the key`() {
        val a = publicKeyBase64(keypair())
        val b = publicKeyBase64(keypair())
        assertEquals(16, NotificationAuthority.keyId(a)!!.length)
        assertTrue(NotificationAuthority.keyId(a)!!.matches(Regex("^[0-9a-f]{16}$")))
        assertNotEquals(NotificationAuthority.keyId(a), NotificationAuthority.keyId(b))
    }
}
