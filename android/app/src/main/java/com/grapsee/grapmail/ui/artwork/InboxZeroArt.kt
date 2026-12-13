package com.grapsee.grapmail.ui.artwork

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.grapsee.grapmail.ui.theme.LocalPalette

/**
 * A genuinely empty tray with a visible interior and a completion mark.
 * The shared vector scene matches iOS. Entrance and optional once-daily
 * confetti remain controlled by InboxZeroState; there is no idle animation.
 */
@Composable
fun InboxZeroArt(
    modifier: Modifier = Modifier,
    entrance: () -> Float = { 1f },
    confetti: (() -> Float)? = null,
    clearing: Boolean = false,
) {
    val p = LocalPalette.current
    Canvas(modifier.clearAndSetSemantics { }) {
        drawMeaningfulArtwork("inbox_zero", p, entrance(), clearing = clearing)
        val fall = confetti?.invoke()
        if (fall != null && fall > 0f && fall < 1f) {
            drawFallingConfetti(
                listOf(p.primarySolid, p.success, p.star, p.primaryTop, p.error.copy(alpha = 0.7f)),
                fall,
            )
        }
    }
}

/** A short shower of brand-coloured bits, falling and fading once. [fall] is 0..1. */
private fun DrawScope.drawFallingConfetti(colors: List<Color>, fall: Float) {
    val w = size.width
    val h = size.height
    val fade = (1f - fall).coerceIn(0f, 1f)
    for (i in 0 until 16) {
        val x = ((i * 37) % 100) / 100f
        val delay = (i % 5) * 0.08f
        val local = ((fall - delay) / (1f - delay)).coerceIn(0f, 1f)
        if (local <= 0f) continue
        val y = -0.08f + local * (0.75f + (i % 3) * 0.08f)
        val sway = kotlin.math.sin((local * 4f + i) * 1.3f) * 0.02f
        val c = colors[i % colors.size].copy(alpha = 0.85f * fade)
        val s = h * (0.018f + (i % 3) * 0.004f)
        val center = Offset((x + sway) * w, y * h)
        rotate(degrees = local * 220f + i * 23f, pivot = center) {
            if (i % 3 == 0) drawCircle(c, radius = s * 0.5f, center = center)
            else drawRoundRect(c, Offset(center.x - s / 2, center.y - s * 0.3f), Size(s, s * 0.6f),
                cornerRadius = CornerRadius(s * 0.15f, s * 0.15f))
        }
    }
}
