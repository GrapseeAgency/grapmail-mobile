package com.grapsee.grapmail.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NativeSignInDeepLinkTest {
    @Test
    fun `valid gns session ids are accepted`() {
        val sid = "gns_0123456789abcdefghijKLMNOP"
        assertEquals(sid, DeepLinks.nativeSessionId(sid))
        assertEquals(sid, DeepLinks.nativeSessionId("  $sid  "))
    }

    @Test
    fun `malformed or short session ids are rejected`() {
        assertNull(DeepLinks.nativeSessionId(null))
        assertNull(DeepLinks.nativeSessionId(""))
        assertNull(DeepLinks.nativeSessionId("gns_short"))
        assertNull(DeepLinks.nativeSessionId("abc_0123456789abcdefghijKLMNOP"))
        assertNull(DeepLinks.nativeSessionId("gns_0123456789abcdefghij/../../etc"))
    }
}
