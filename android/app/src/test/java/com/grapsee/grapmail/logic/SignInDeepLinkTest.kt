package com.grapsee.grapmail.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SignInDeepLinkTest {
    private val session = "gns_" + "a".repeat(32)

    @Test
    fun sessionIdsAreExact() {
        assertEquals(session, DeepLinks.signInSession(session))
        assertNull(DeepLinks.signInSession("nope"))
        assertNull(DeepLinks.signInSession("gns_short"))
        assertNull(DeepLinks.signInSession(null))
    }

    @Test
    fun customSchemeAndAppLinkCarryTheSession() {
        assertEquals(
            DeepLinks.Link.SignIn(session),
            DeepLinks.signInLink("grapmail", "signin", emptyList(), session),
        )
        assertEquals(
            DeepLinks.Link.SignIn(session),
            DeepLinks.signInLink("https", "grapsee.com", listOf("oauth", "native", "signin"), session),
        )
        assertNull(DeepLinks.signInLink("grapmail", "signin", listOf("extra"), session))
        assertNull(DeepLinks.signInLink("https", "evil.example", listOf("oauth", "native", "signin"), session))
        assertNull(DeepLinks.signInLink("grapmail", "signin", emptyList(), "gns_short"))
        assertNull(DeepLinks.signInLink("grapmail", "thread", emptyList(), session))
    }

    @Test
    fun installReferrerResumesTheExactSession() {
        assertEquals(session, SignInWithGrapsee.sessionFromReferrer("session=$session"))
        assertEquals(session, SignInWithGrapsee.sessionFromReferrer("utm_source=play&session=$session"))
        assertEquals(session, SignInWithGrapsee.sessionFromReferrer("session%3D$session"))
        assertNull(SignInWithGrapsee.sessionFromReferrer("session=nope"))
        assertNull(SignInWithGrapsee.sessionFromReferrer(null))
    }

    @Test
    fun deepLinkReturnCarriesACodeNeverTokens() {
        val codeReturn = "https://spa.example/cb?code=gsc_abc&state=st_1"
        assertEquals(codeReturn, SignInWithGrapsee.safeReturn(codeReturn))
        assertEquals(
            "https://spa.example/cb?error=access_denied&state=st_1",
            SignInWithGrapsee.safeReturn("https://spa.example/cb?error=access_denied&state=st_1"),
        )
        assertNull(SignInWithGrapsee.safeReturn("https://spa.example/cb?access_token=secret"))
        assertNull(SignInWithGrapsee.safeReturn("https://spa.example/cb?code=gsc_abc&refresh_token=secret"))
        assertNull(SignInWithGrapsee.safeReturn("https://spa.example/cb"))
        assertNull(SignInWithGrapsee.safeReturn(null))
    }
}
