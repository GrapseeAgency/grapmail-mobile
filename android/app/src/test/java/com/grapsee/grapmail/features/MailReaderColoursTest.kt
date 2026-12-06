package com.grapsee.grapmail.features

import com.grapsee.grapmail.ui.screens.mail.mailHasAuthoredColours
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MailReaderColoursTest {
    @Test
    fun typographyAndTransparentStylesUseTheAppSurface() {
        assertFalse(mailHasAuthoredColours("""<p style="font-size:18px;padding:12px">Hello</p>"""))
        assertFalse(mailHasAuthoredColours("""<p style="color:inherit;background:transparent">Hello</p>"""))
    }

    @Test
    fun recognizesInlineAndLegacyPalettes() {
        assertTrue(mailHasAuthoredColours("""<div style="margin:0;background-color:#123456;color:#fff">Hello</div>"""))
        assertTrue(mailHasAuthoredColours("""<table bgcolor="#fff"><tr><td>Hello</td></tr></table>"""))
        assertTrue(mailHasAuthoredColours("""<font color="red">Hello</font>"""))
    }
}
