package com.grapsee.grapmail.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WCAG contrast for the pairs the mail reader draws, in both themes.
 *
 * The document test proves the dark-mode override rules are present; this
 * proves the palette they resolve to is readable. Built from the real
 * `grapMailPalette` for both values of `dark`, so a palette change is measured
 * rather than a copy of it. 4.5:1 is AA for body text.
 *
 * Mirrors ios/GrapMailTests/MailContrastTests.swift.
 */
class MailContrastTest {
    private fun ratio(a: Color, b: Color): Float {
        val la = a.luminance() + 0.05f
        val lb = b.luminance() + 0.05f
        return if (la > lb) la / lb else lb / la
    }

    @Test
    fun textPairsMeetWcagAaInBothThemes() {
        val themes = listOf(
            "light" to grapMailPalette(GrapMailColors(), dark = false),
            "dark" to grapMailPalette(GrapMailColors(), dark = true),
        )
        for ((theme, palette) in themes) {
            val pairs = listOf(
                "primary on bg" to (palette.textPrimary to palette.bg),
                "secondary on bg" to (palette.textSecondary to palette.bg),
                "primary on card" to (palette.textPrimary to palette.card),
                "secondary on card" to (palette.textSecondary to palette.card),
                "error on card" to (palette.error to palette.card),
            )
            for ((name, pair) in pairs) {
                val measured = ratio(pair.first, pair.second)
                assertTrue("$name ($theme) = $measured", measured >= 4.5f)
            }
        }
    }
}
