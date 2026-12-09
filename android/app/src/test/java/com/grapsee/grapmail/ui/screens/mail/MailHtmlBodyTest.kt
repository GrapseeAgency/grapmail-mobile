package com.grapsee.grapmail.ui.screens.mail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The document the mail WebView loads. These are the rules that make a
 * newsletter readable on a phone: the viewport, bounded media, words that can
 * break, a sideways scroller for fixed-width tables, and the dark-mode
 * adaptation. They are pinned here because losing one is invisible in a
 * screenshot of a plain-text message and very visible in a real newsletter.
 */
class MailHtmlBodyTest {
    private fun document(html: String = "<p>hi</p>", allowImages: Boolean = false): String =
        mailDocument(html, allowImages, "#111111", "#555555", "#dddddd", "#2255ff", "#eeeeee")

    @Test
    fun viewportFitsTheDevice() {
        assertTrue(document().contains(
            "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\"/>",
        ))
    }

    @Test
    fun remoteImagesFollowTheOptIn() {
        assertTrue(document(allowImages = false).contains("img-src data:;"))
        assertTrue(document(allowImages = true).contains("img-src data: https:;"))
        // Cleartext never loads, whatever the opt-in.
        assertFalse(document(allowImages = true).contains("img-src data: http:"))
    }

    @Test
    fun mediaIsBoundedByTheViewport() {
        val doc = document()
        assertTrue(doc.contains("img,video,svg{max-width:100%!important;height:auto!important;}"))
    }

    @Test
    fun wideTablesScrollSidewaysInsteadOfClipping() {
        val doc = document()
        assertTrue(doc.contains("#gm-own-x{display:block!important;width:100%!important;max-width:100%!important;"))
        assertTrue(doc.contains("overflow-x:auto!important"))
        assertTrue(doc.contains("html{overflow-x:hidden;}"))
    }

    @Test
    fun textCanBreakInsideWords() {
        val doc = document()
        assertTrue(doc.contains("td,th,p,li,span,div{overflow-wrap:break-word;word-wrap:break-word;}"))
        assertTrue(doc.contains("pre,code{font-family:monospace;font-size:13px;white-space:pre-wrap;overflow-wrap:anywhere;}"))
    }

    @Test
    fun darkModeAdaptationIsPresent() {
        assertTrue(document().contains("@media (prefers-color-scheme: dark)"))
    }

    @Test
    fun nothingIsZoomedOutOfTheViewport() {
        // A zoom shrinks text and columns together, so it cannot widen the
        // words; wide tables scroll sideways instead.
        assertFalse(document(html = "<table><tr><td>x</td></tr></table>").contains("zoom:"))
        assertFalse(document(html = "<p>plain</p>").contains("zoom:"))
    }

    @Test
    fun generatedMediaRulesMoveIntoTheHead() {
        val doc = document(html = "<style data-gm-media>@media (max-width:600px){.x{color:#123}}</style><p>x</p>")
        val head = doc.substringBefore("</head>")
        val body = doc.substringAfter("<body")
        assertTrue(head.contains("@media (max-width:600px){.x{color:#123}}"))
        assertFalse(body.contains("<style data-gm-media>"))
        assertTrue(body.contains("<p>x</p>"))
    }

    @Test
    fun textZoomIsClamped() {
        assertEquals(100, mailTextZoom(1f))
        assertEquals(200, mailTextZoom(2.5f))
        assertEquals(50, mailTextZoom(0.2f))
    }
}
