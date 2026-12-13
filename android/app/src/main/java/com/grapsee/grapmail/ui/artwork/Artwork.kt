package com.grapsee.grapmail.ui.artwork

import androidx.compose.foundation.Canvas
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.grapsee.grapmail.ui.theme.LocalPalette
import com.grapsee.grapmail.ui.theme.Palette
import com.grapsee.grapmail.ui.components.rememberMotionReduced
import kotlin.math.sin
import kotlin.math.cos

/**
 * Semantic, code-drawn illustrations. Each scene describes the screen's actual
 * task or result; success marks are reserved for completed states.
 * The 320 x 160 design field is uniformly fitted, not stretched or cropped.
 * All text and semantics remain in the owning screen.
 * Keep the scene names and geometry in sync with iOS Artwork.swift.
 */
@Composable
fun Artwork(name: String, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    if (name == "puzzle") {
        // This is the interactive verification puzzle's matching image, not
        // a decorative state illustration. Preserve its geometry.
        val clock = rememberArtClock()
        val t by clock
        Canvas(modifier) {
            drawPuzzleScene(palette.primaryTop, palette.primaryBottom,
                palette.infoFill, palette.softFill, t)
        }
    } else {
        val reduced = rememberMotionReduced()
        val motion = remember(name) { Animatable(if (reduced) 1f else 0f) }
        LaunchedEffect(name, reduced) {
            if (reduced) motion.snapTo(1f)
            else if (motion.value < 1f)
                motion.animateTo(1f, tween(artNarrativeMs, easing = LinearEasing))
        }
        Canvas(modifier.clearAndSetSemantics { }) {
            // Observe the animation in DrawScope; don't recompose the screen.
            drawMeaningfulArtwork(name, palette, if (reduced) 1f else motion.value)
        }
    }
}

internal const val artNarrativeMs = 1600

private fun artRange(t: Float, start: Float, end: Float): Float =
    ((t - start) / (end - start)).coerceIn(0f, 1f)
private fun artEase(t: Float): Float = t * t * (3f - 2f * t)
private fun artStage(t: Float, start: Float, end: Float) = artEase(artRange(t, start, end))

private enum class ArtCue {
    BASE, SLIDE, SEARCH, TURN, GLIDE, CONFIRM, CAUTION, SPARK,
    SPLIT, SEPARATE, LIFT, TRACE, SWING, STACK, TRANSFER, ATTACH
}

/** The same finite timeline is also driven by Inbox Zero's celebration clock. */
internal fun DrawScope.drawMeaningfulArtwork(
    name: String, p: Palette, progress: Float = 1f, clearing: Boolean = false,
) {
    val factor = minOf(size.width / 320f, size.height / 160f)
    if (factor <= 0f) return
    ArtPainter(this, p, (size.width - 320f * factor) / 2f,
        (size.height - 160f * factor) / 2f, factor, 1f,
        progress.coerceIn(0f, 1f), clearing).scene(name)
}

private class ArtPainter(
    private val scope: DrawScope,
    private val palette: Palette,
    private val x: Float,
    private val y: Float,
    private val scale: Float,
    private val alpha: Float,
    private val phase: Float,
    private val clearing: Boolean,
) {
    private fun px(v: Float) = x + v * scale
    private fun py(v: Float) = y + v * scale
    private fun point(a: Float, b: Float) = Offset(px(a), py(b))
    private fun at(a: Float, b: Float, s: Float) =
        ArtPainter(scope, palette, px(a), py(b), scale * s, alpha, phase, clearing)

    private fun stage(start: Float, end: Float) = artStage(phase, start, end)

    // Local action tracks are independent of layout and stop at their exact
    // original settled coordinates. No permanent bounce or idle animation.
    private fun actor(a: Float, b: Float, s: Float, start: Float, end: Float,
                      cue: ArtCue, draw: ArtPainter.() -> Unit) {
        val t = artRange(phase, start, end)
        if (t <= 0f) return
        if (t >= 1f) {
            ArtPainter(scope, palette, px(a), py(b), scale * s, alpha, 1f, clearing).draw()
            return
        }
        val rest = 1f - artEase(t)
        val arc = sin(t * kotlin.math.PI.toFloat())
        val direction = if (a >= 160f) 1f else -1f
        var dx = 0f; var dy = 0f; var zoom = 1f; var angle = 0f
        when (cue) {
            ArtCue.BASE -> { dy = 11f * rest; zoom = 1f - 0.06f * rest }
            ArtCue.SLIDE -> { dx = direction * 24f * rest; dy = 6f * rest }
            ArtCue.SEARCH -> { dx = -43f * arc + 12f * rest; dy = -7f * arc; angle = -9f * arc }
            ArtCue.TURN -> { dx = 25f * rest; dy = -13f * rest; angle = -26f * rest + 9f * arc }
            ArtCue.GLIDE -> { dx = -39f * rest; dy = 15f * rest - 8f * arc; angle = -16f * rest }
            ArtCue.CONFIRM -> { zoom = 0.70f + 0.30f * (1f - rest) + 0.045f * arc; dy = 4f * rest }
            ArtCue.CAUTION -> { zoom = 0.84f + 0.16f * (1f - rest); dy = -5f * rest }
            ArtCue.SPARK -> { zoom = 0.18f + 0.82f * (1f - rest); angle = -30f * rest }
            ArtCue.SPLIT -> { zoom = 0.90f + 0.10f * (1f - rest) }
            ArtCue.SEPARATE -> { dx = -direction * 20f * rest; dy = 3f * rest }
            ArtCue.LIFT -> { dy = 8f * rest; zoom = 0.94f + 0.06f * (1f - rest) }
            ArtCue.TRACE -> { zoom = 0.96f + 0.04f * (1f - rest) }
            ArtCue.SWING -> { angle = -15f * rest + 8f * arc; dy = -6f * rest }
            ArtCue.STACK -> { dy = -18f * rest; zoom = 0.94f + 0.06f * (1f - rest) }
            ArtCue.TRANSFER -> { dx = -19f * rest }
            ArtCue.ATTACH -> { dx = 24f * rest; dy = -18f * rest; angle = 20f * rest }
        }
        val pos = point(a + dx, b + dy)
        val opacity = alpha * artStage(t, 0f, 0.28f)
        scope.rotate(degrees = angle, pivot = pos) {
            ArtPainter(this, palette, pos.x, pos.y, scale * s * zoom, opacity, t, clearing).draw()
        }
    }

    private fun faded(opacity: Float) =
        ArtPainter(scope, palette, x, y, scale, alpha * opacity.coerceIn(0f, 1f), phase, clearing)

    private fun maskedDot(cx: Float, cy: Float, radius: Float, start: Float, end: Float) {
        val p = stage(start, end)
        if (p <= 0f) return
        val r = radius * (0.55f + 0.45f * p)
        faded(p).ellipse(cx - r, cy - r, r * 2f, r * 2f, "accent", "none", 2f)
    }

    // The departing paper plane is a metaphor, not an assertion of sending.
    // Only an inbox with a real handled-today count shows it.
    private fun clearedMailTrail() {
        if (!clearing || phase <= 0.08f || phase >= 0.66f) return
        val t = artRange(phase, 0.08f, 0.66f)
        val opacity = stage(0.08f, 0.18f) * (1f - stage(0.46f, 0.66f))
        val pos = point(145f + 137f * t * t, 70f - 48f * t - 9f * sin(t * kotlin.math.PI.toFloat()))
        scope.rotate(degrees = -19f + 9f * t, pivot = pos) {
            ArtPainter(this, palette, pos.x, pos.y, scale * (0.29f - 0.10f * t),
                alpha * opacity, 1f, false).planeRest()
        }
    }

    private fun color(tone: String): Color {
        val color = when (tone) {
            "accent" -> palette.primarySolid
            "paper" -> palette.card
            "soft" -> palette.infoFill
            "edge" -> palette.primarySolid.copy(alpha = 0.36f)
            "muted" -> palette.textSecondary.copy(alpha = 0.60f)
            "white" -> Color.White
            "whiteLow" -> Color.White.copy(alpha = 0.55f)
            "good" -> palette.successInk
            "goodBg" -> palette.successChipBg
            "warn" -> palette.warnInk
            "warnBg" -> palette.warnChipBg
            "bad" -> palette.error
            "badBg" -> palette.errorContainer
            "halo" -> palette.infoFill.copy(alpha = 0.46f)
            "shadow" -> palette.textPrimary.copy(alpha = 0.075f)
            else -> Color.Transparent
        }
        return color.copy(alpha = color.alpha * alpha)
    }

    private fun brush(tone: String): Brush =
        if (tone == "brand") Brush.linearGradient(
            listOf(palette.primaryTop.copy(alpha = alpha), palette.primaryBottom.copy(alpha = alpha)),
            start = point(-55f, -55f), end = point(55f, 55f),
        ) else SolidColor(color(tone))

    private fun outline(width: Float) =
        Stroke(width * scale, cap = StrokeCap.Round, join = StrokeJoin.Round)

    private fun rect(a: Float, b: Float, w: Float, h: Float, r: Float, fill: String, edge: String, sw: Float) {
        val origin = point(a, b)
        val size = Size(w * scale, h * scale)
        val radius = CornerRadius(r * scale)
        if (fill != "none") scope.drawRoundRect(brush(fill), origin, size, radius)
        if (edge != "none") scope.drawRoundRect(color(edge), origin, size, radius, style = outline(sw))
    }

    private fun ellipse(a: Float, b: Float, w: Float, h: Float, fill: String, edge: String, sw: Float) {
        val origin = point(a, b)
        val size = Size(w * scale, h * scale)
        if (fill != "none") scope.drawOval(brush(fill), origin, size)
        if (edge != "none") scope.drawOval(color(edge), origin, size, style = outline(sw))
    }

    private fun path(fill: String, edge: String, sw: Float, trace: Float = 1f, build: Path.() -> Unit) {
        val path = Path().apply(build)
        if (fill != "none") scope.drawPath(path, brush(fill))
        if (edge == "none" || trace <= 0f) return
        val strokePath = if (trace >= 1f) path else {
            val measure = PathMeasure()
            measure.setPath(path, false)
            Path().also { measure.getSegment(0f, measure.length * trace, it, true) }
        }
        scope.drawPath(strokePath, color(edge), style = outline(sw))
    }

    fun scene(name: String) {
        ellipse(46.0f, 13.0f, 228.0f, 134.0f, "halo", "none", 2.0f)
        ellipse(68.0f, 126.0f, 184.0f, 12.0f, "shadow", "none", 2.0f)
        // Older account screen IDs used ill_account_*; normalize explicitly.
        val sceneName = if (name.startsWith("ill_account_"))
            "account-" + name.removePrefix("ill_account_").replace('_', '-') else name
        when (sceneName) {
            "welcome", "hero" -> {
                actor(144.0f, 78.0f, 1.1f, 0.0f, 0.62f, ArtCue.BASE) { mail() }
                actor(218.0f, 84.0f, 0.67f, 0.24f, 0.87f, ArtCue.SLIDE) { shield() }
            }
            "step1_name" -> {
                actor(152.0f, 79.0f, 1.15f, 0.0f, 0.62f, ArtCue.BASE) { identity() }
                actor(231.0f, 46.0f, 0.76f, 0.58f, 0.98f, ArtCue.CONFIRM) { plus() }
            }
            "verify" -> {
                actor(138.0f, 80.0f, 1.08f, 0.0f, 0.92f, ArtCue.TRACE) { scan() }
                actor(218.0f, 79.0f, 0.66f, 0.24f, 0.87f, ArtCue.SLIDE) { shield() }
            }
            "created_a" -> {
                actor(145.0f, 78.0f, 1.12f, 0.0f, 0.62f, ArtCue.BASE) { mail() }
                actor(217.0f, 48.0f, 0.94f, 0.58f, 0.98f, ArtCue.CONFIRM) { done() }
                actor(91.0f, 33.0f, 0.75f, 0.8f, 1.0f, ArtCue.SPARK) { sparkle() }
                actor(236.0f, 113.0f, 0.55f, 0.84f, 1.0f, ArtCue.SPARK) { sparkle() }
            }
            "created_b" -> {
                actor(158.0f, 78.0f, 1.12f, 0.0f, 0.62f, ArtCue.BASE) { mail() }
                actor(222.0f, 45.0f, 0.84f, 0.58f, 0.98f, ArtCue.CONFIRM) { done() }
            }
            "account-2fa" -> {
                actor(121.0f, 80.0f, 0.92f, 0.0f, 0.62f, ArtCue.BASE) { phone() }
                actor(196.0f, 82.0f, 0.83f, 0.24f, 0.87f, ArtCue.SLIDE) { codes() }
            }
            "account-backup" -> {
                actor(123.0f, 79.0f, 0.94f, 0.0f, 0.62f, ArtCue.BASE) { backup() }
                actor(199.0f, 81.0f, 0.78f, 0.24f, 0.87f, ArtCue.SLIDE) { codes() }
            }
            "account-forgot" -> {
                actor(120.0f, 78.0f, 1.08f, 0.0f, 0.62f, ArtCue.BASE) { lock() }
                actor(207.0f, 78.0f, 0.96f, 0.23f, 0.9f, ArtCue.TURN) { key() }
            }
            "account-recovery-code" -> {
                actor(115.0f, 82.0f, 0.84f, 0.0f, 0.62f, ArtCue.BASE) { mail() }
                actor(195.0f, 78.0f, 0.91f, 0.24f, 0.87f, ArtCue.SLIDE) { codes() }
            }
            "account-new-password" -> {
                actor(146.0f, 80.0f, 1.03f, 0.0f, 0.62f, ArtCue.BASE) { password() }
                actor(226.0f, 48.0f, 0.64f, 0.23f, 0.9f, ArtCue.TURN) { key() }
            }
            "account-reset-ok" -> {
                actor(150.0f, 82.0f, 1.03f, 0.0f, 0.62f, ArtCue.BASE) { password() }
                actor(224.0f, 46.0f, 0.93f, 0.58f, 0.98f, ArtCue.CONFIRM) { done() }
            }
            "account-pending" -> {
                actor(141.0f, 81.0f, 1.12f, 0.0f, 0.62f, ArtCue.BASE) { mail() }
                actor(218.0f, 47.0f, 0.92f, 0.24f, 0.87f, ArtCue.SLIDE) { clock() }
            }
            "account-find-address" -> {
                actor(132.0f, 79.0f, 0.91f, 0.0f, 0.62f, ArtCue.BASE) { identity() }
                actor(217.0f, 81.0f, 0.86f, 0.18f, 0.96f, ArtCue.SEARCH) { magnify() }
            }
            "account-address-found" -> {
                actor(150.0f, 82.0f, 1.08f, 0.0f, 0.62f, ArtCue.BASE) { identity() }
                actor(226.0f, 45.0f, 0.91f, 0.58f, 0.98f, ArtCue.CONFIRM) { done() }
            }
            "account-phone", "ill_sec_phone" -> {
                actor(127.0f, 79.0f, 0.99f, 0.0f, 0.62f, ArtCue.BASE) { phone() }
                actor(202.0f, 81.0f, 0.79f, 0.24f, 0.87f, ArtCue.SLIDE) { codes() }
            }
            "account-phone-ok" -> {
                actor(146.0f, 79.0f, 1.03f, 0.0f, 0.62f, ArtCue.BASE) { phone() }
                actor(207.0f, 49.0f, 0.91f, 0.58f, 0.98f, ArtCue.CONFIRM) { done() }
            }
            "ill_sec_recovery_email" -> {
                actor(145.0f, 82.0f, 1.1f, 0.0f, 0.62f, ArtCue.BASE) { mail() }
                actor(219.0f, 48.0f, 0.9f, 0.58f, 0.98f, ArtCue.CONFIRM) { plus() }
            }
            "ill_sec_email_code" -> {
                actor(115.0f, 83.0f, 0.84f, 0.0f, 0.62f, ArtCue.BASE) { mail() }
                actor(197.0f, 79.0f, 0.94f, 0.24f, 0.87f, ArtCue.SLIDE) { codes() }
            }
            "ill_sec_hub" -> {
                actor(160.0f, 79.0f, 1.06f, 0.0f, 0.88f, ArtCue.BASE) { shield() }
            }
            "ill_sec_hub_secure", "ill_sec_secure" -> {
                actor(146.0f, 79.0f, 1.07f, 0.0f, 0.62f, ArtCue.BASE) { shield() }
                actor(216.0f, 99.0f, 0.88f, 0.58f, 0.98f, ArtCue.CONFIRM) { done() }
            }
            "ill_sec_2fa" -> {
                actor(116.0f, 80.0f, 0.78f, 0.0f, 0.62f, ArtCue.BASE) { shield() }
                actor(171.0f, 78.0f, 0.55f, 0.26f, 0.86f, ArtCue.TRANSFER) { arrow() }
                actor(215.0f, 80.0f, 0.82f, 0.32f, 0.87f, ArtCue.SLIDE) { phone() }
            }
            "ill_sec_2fa_on" -> {
                actor(123.0f, 79.0f, 0.77f, 0.0f, 0.62f, ArtCue.BASE) { shield() }
                actor(200.0f, 78.0f, 0.82f, 0.24f, 0.87f, ArtCue.SLIDE) { phone() }
                actor(230.0f, 113.0f, 0.72f, 0.58f, 0.98f, ArtCue.CONFIRM) { done() }
            }
            "ill_sec_2fa_off" -> {
                actor(145.0f, 80.0f, 1.28f, 0.0f, 0.62f, ArtCue.BASE) { openLock() }
                actor(218.0f, 82.0f, 0.91f, 0.58f, 0.98f, ArtCue.CAUTION) { minus() }
            }
            "ill_sec_2fa_off_confirm" -> {
                actor(142.0f, 80.0f, 0.96f, 0.0f, 0.62f, ArtCue.BASE) { shield() }
                actor(221.0f, 78.0f, 0.91f, 0.58f, 0.98f, ArtCue.CAUTION) { minus() }
            }
            "ill_sec_password" -> {
                actor(150.0f, 81.0f, 1.04f, 0.0f, 0.62f, ArtCue.BASE) { password() }
                actor(225.0f, 51.0f, 0.62f, 0.24f, 0.87f, ArtCue.SLIDE) { lock() }
            }
            "ill_sec_password_confirm" -> {
                actor(147.0f, 82.0f, 1.02f, 0.0f, 0.62f, ArtCue.BASE) { password() }
                actor(225.0f, 49.0f, 0.64f, 0.23f, 0.9f, ArtCue.TURN) { key() }
            }
            "ill_sec_password_ok", "ill_sec_password_updated" -> {
                actor(149.0f, 82.0f, 1.04f, 0.0f, 0.62f, ArtCue.BASE) { password() }
                actor(225.0f, 46.0f, 0.93f, 0.58f, 0.98f, ArtCue.CONFIRM) { done() }
            }
            "ill_sec_password_after" -> {
                actor(147.0f, 82.0f, 1.02f, 0.0f, 0.62f, ArtCue.BASE) { password() }
                actor(225.0f, 46.0f, 0.9f, 0.58f, 0.98f, ArtCue.CAUTION) { warning() }
            }
            "ill_sec_backup_generate" -> {
                actor(143.0f, 79.0f, 1.02f, 0.0f, 0.62f, ArtCue.BASE) { backup() }
                actor(218.0f, 66.0f, 0.91f, 0.58f, 0.98f, ArtCue.CONFIRM) { plus() }
            }
            "ill_sec_backup_saved" -> {
                actor(145.0f, 79.0f, 1.04f, 0.0f, 0.62f, ArtCue.BASE) { backup() }
                actor(215.0f, 65.0f, 0.91f, 0.58f, 0.98f, ArtCue.CONFIRM) { done() }
            }
            "ill_sec_signout_all" -> {
                actor(121.0f, 83.0f, 0.88f, 0.0f, 0.62f, ArtCue.BASE) { device() }
                actor(168.0f, 95.0f, 0.68f, 0.14f, 0.76f, ArtCue.SEPARATE) { phone() }
                actor(225.0f, 77.0f, 0.85f, 0.26f, 0.86f, ArtCue.TRANSFER) { logout() }
            }
            "ill_sec_signout_all_ok" -> {
                actor(119.0f, 83.0f, 0.85f, 0.0f, 0.62f, ArtCue.BASE) { device() }
                actor(169.0f, 96.0f, 0.66f, 0.14f, 0.76f, ArtCue.SEPARATE) { phone() }
                actor(219.0f, 77.0f, 0.72f, 0.26f, 0.86f, ArtCue.TRANSFER) { logout() }
                actor(242.0f, 43.0f, 0.66f, 0.58f, 0.98f, ArtCue.CONFIRM) { done() }
            }
            "ill_sec_sessions" -> {
                actor(131.0f, 81.0f, 0.99f, 0.0f, 0.62f, ArtCue.BASE) { device() }
                actor(216.0f, 87.0f, 0.78f, 0.24f, 0.87f, ArtCue.SLIDE) { phone() }
            }
            "ill_sec_session_revoke" -> {
                actor(117.0f, 82.0f, 0.83f, 0.0f, 0.62f, ArtCue.BASE) { device() }
                actor(174.0f, 78.0f, 0.68f, 0.33f, 0.88f, ArtCue.SPLIT) { broken() }
                actor(220.0f, 82.0f, 0.82f, 0.14f, 0.76f, ArtCue.SEPARATE) { phone() }
            }
            "ill_sec_revoke_confirm" -> {
                actor(117.0f, 82.0f, 0.83f, 0.0f, 0.62f, ArtCue.BASE) { device() }
                actor(211.0f, 82.0f, 0.79f, 0.24f, 0.87f, ArtCue.SLIDE) { phone() }
                actor(239.0f, 43.0f, 0.77f, 0.58f, 0.98f, ArtCue.CAUTION) { warning() }
            }
            "ill_sec_session_revoked", "ill_sec_revoked_suspicious" -> {
                actor(117.0f, 82.0f, 0.82f, 0.0f, 0.62f, ArtCue.BASE) { device() }
                actor(174.0f, 78.0f, 0.65f, 0.33f, 0.88f, ArtCue.SPLIT) { broken() }
                actor(218.0f, 82.0f, 0.78f, 0.14f, 0.76f, ArtCue.SEPARATE) { phone() }
                actor(241.0f, 42.0f, 0.74f, 0.58f, 0.98f, ArtCue.CONFIRM) { done() }
            }
            "ill_sec_session_alert", "ill_sec_alert" -> {
                actor(126.0f, 82.0f, 0.91f, 0.0f, 0.62f, ArtCue.BASE) { device() }
                actor(202.0f, 87.0f, 0.71f, 0.24f, 0.87f, ArtCue.SLIDE) { phone() }
                actor(233.0f, 48.0f, 0.91f, 0.58f, 0.98f, ArtCue.CAUTION) { warning() }
            }
            "ill_sec_activity" -> {
                actor(148.0f, 80.0f, 1.08f, 0.0f, 0.62f, ArtCue.BASE) { timeline() }
                actor(221.0f, 54.0f, 0.76f, 0.24f, 0.87f, ArtCue.SLIDE) { clock() }
            }
            "inbox_zero" -> {
                actor(149.0f, 86.0f, 1.07f, 0.0f, 0.62f, ArtCue.BASE) { tray() }
                clearedMailTrail()
                actor(232.0f, 48.0f, 1.03f, 0.64f, 0.98f, ArtCue.CONFIRM) { done() }
                actor(84.0f, 39.0f, 0.7f, 0.8f, 1.0f, ArtCue.SPARK) { sparkle() }
                actor(265.0f, 105.0f, 0.5f, 0.84f, 1.0f, ArtCue.SPARK) { sparkle() }
            }
            "mail_empty_inbox", "mail_empty_generic" -> {
                actor(160.0f, 85.0f, 1.06f, 0.0f, 0.88f, ArtCue.BASE) { tray() }
            }
            "mail_empty_starred" -> {
                actor(139.0f, 91.0f, 0.78f, 0.0f, 0.62f, ArtCue.BASE) { tray() }
                actor(211.0f, 54.0f, 0.96f, 0.25f, 0.9f, ArtCue.SWING) { hollowStar() }
            }
            "mail_empty_sent" -> {
                actor(160.0f, 78.0f, 1.28f, 0.0f, 0.9f, ArtCue.GLIDE) { planeRest() }
            }
            "mail_empty_drafts" -> {
                actor(143.0f, 79.0f, 1.06f, 0.0f, 0.62f, ArtCue.BASE) { blankPage() }
                actor(207.0f, 92.0f, 0.86f, 0.23f, 0.9f, ArtCue.ATTACH) { pencil() }
            }
            "mail_empty_snoozed" -> {
                actor(142.0f, 84.0f, 0.98f, 0.0f, 0.62f, ArtCue.BASE) { mail() }
                actor(210.0f, 48.0f, 1.04f, 0.24f, 0.87f, ArtCue.SLIDE) { clock() }
            }
            "mail_empty_scheduled" -> {
                actor(145.0f, 81.0f, 0.98f, 0.0f, 0.62f, ArtCue.BASE) { calendarBlank() }
                actor(213.0f, 98.0f, 0.92f, 0.24f, 0.87f, ArtCue.SLIDE) { clock() }
            }
            "mail_empty_archive" -> {
                actor(160.0f, 81.0f, 1.21f, 0.0f, 0.9f, ArtCue.LIFT) { archiveBox() }
            }
            "mail_empty_spam" -> {
                actor(136.0f, 90.0f, 0.8f, 0.0f, 0.62f, ArtCue.BASE) { tray() }
                actor(211.0f, 63.0f, 0.67f, 0.24f, 0.87f, ArtCue.SLIDE) { shield() }
            }
            "mail_empty_trash" -> {
                actor(160.0f, 80.0f, 1.12f, 0.0f, 0.9f, ArtCue.LIFT) { emptyBin() }
            }
            "mail_empty_screener" -> {
                actor(160.0f, 80.0f, 1.18f, 0.0f, 0.9f, ArtCue.LIFT) { gate() }
            }
            "mail_empty_others" -> {
                actor(176.0f, 59.0f, 0.75f, 0.0f, 0.65f, ArtCue.STACK) { tray() }
                actor(147.0f, 91.0f, 0.96f, 0.22f, 0.85f, ArtCue.STACK) { tray() }
            }
            "mail_no_matches" -> {
                actor(137.0f, 81.0f, 0.92f, 0.0f, 0.62f, ArtCue.BASE) { emptyRows() }
                actor(210.0f, 83.0f, 0.82f, 0.18f, 0.96f, ArtCue.SEARCH) { lensEmpty() }
            }
            "mail_empty_contacts" -> {
                actor(160.0f, 80.0f, 1.1f, 0.0f, 0.88f, ArtCue.BASE) { blankContacts() }
            }
            "mail_contacts_no_matches" -> {
                actor(136.0f, 80.0f, 0.93f, 0.0f, 0.62f, ArtCue.BASE) { blankContacts() }
                actor(207.0f, 82.0f, 0.73f, 0.18f, 0.96f, ArtCue.SEARCH) { lensEmpty() }
            }
            "mail_empty_labels" -> {
                actor(160.0f, 73.0f, 1.14f, 0.0f, 0.9f, ArtCue.SWING) { emptyTag() }
            }
            "mail_empty_files" -> {
                actor(143.0f, 80.0f, 1.04f, 0.0f, 0.62f, ArtCue.BASE) { blankPage() }
                actor(211.0f, 80.0f, 0.86f, 0.23f, 0.9f, ArtCue.ATTACH) { paperClip() }
            }
            "mail_empty_subscriptions" -> {
                actor(128.0f, 88.0f, 0.82f, 0.0f, 0.62f, ArtCue.BASE) { mail() }
                actor(203.0f, 72.0f, 0.83f, 0.24f, 0.87f, ArtCue.SLIDE) { emptyRows() }
            }
            "mail_no_mailbox" -> {
                actor(135.0f, 89.0f, 0.8f, 0.0f, 0.62f, ArtCue.BASE) { tray() }
                actor(216.0f, 54.0f, 0.95f, 0.33f, 0.88f, ArtCue.SPLIT) { broken() }
            }
            "mail_load_error" -> {
                actor(136.0f, 91.0f, 0.8f, 0.0f, 0.62f, ArtCue.BASE) { tray() }
                actor(214.0f, 55.0f, 1.01f, 0.58f, 0.98f, ArtCue.CAUTION) { warning() }
            }
            "state_error" -> {
                actor(136.0f, 81.0f, 0.95f, 0.0f, 0.62f, ArtCue.BASE) { blankPage() }
                actor(212.0f, 58.0f, 1.05f, 0.58f, 0.98f, ArtCue.CAUTION) { warning() }
            }
            "state_offline" -> {
                actor(160.0f, 81.0f, 1.3f, 0.0f, 0.92f, ArtCue.TRACE) { signalOff() }
            }
            "ill_sec_passkeys" -> {
                actor(132.0f, 81.0f, 0.99f, 0.0f, 0.62f, ArtCue.BASE) { phone() }
                actor(194.0f, 64.0f, 0.92f, 0.18f, 0.92f, ArtCue.TRACE) { fingerprint() }
                actor(228.0f, 101.0f, 0.65f, 0.23f, 0.9f, ArtCue.TURN) { key() }
            }
            "ill_sec_authenticator" -> {
                actor(128.0f, 80.0f, 1.0f, 0.0f, 0.62f, ArtCue.BASE) { phone() }
                actor(199.0f, 75.0f, 0.83f, 0.24f, 0.87f, ArtCue.SLIDE) { codes() }
                actor(224.0f, 108.0f, 0.54f, 0.32f, 0.87f, ArtCue.SLIDE) { clock() }
            }
            "ill_sec_authenticator_enabled" -> {
                actor(126.0f, 80.0f, 0.95f, 0.0f, 0.62f, ArtCue.BASE) { phone() }
                actor(197.0f, 75.0f, 0.83f, 0.24f, 0.87f, ArtCue.SLIDE) { codes() }
                actor(233.0f, 106.0f, 0.75f, 0.58f, 0.98f, ArtCue.CONFIRM) { done() }
            }
            "ill_sec_delete_account" -> {
                actor(131.0f, 89.0f, 0.81f, 0.0f, 0.62f, ArtCue.BASE) { tray() }
                actor(216.0f, 83.0f, 0.91f, 0.25f, 0.9f, ArtCue.LIFT) { emptyBin() }
                actor(242.0f, 43.0f, 0.73f, 0.58f, 0.98f, ArtCue.CAUTION) { stop() }
            }
            "ill_sec_app_passwords" -> {
                actor(125.0f, 81.0f, 1.0f, 0.0f, 0.62f, ArtCue.BASE) { appTiles() }
                actor(204.0f, 87.0f, 0.82f, 0.24f, 0.87f, ArtCue.SLIDE) { password() }
                actor(224.0f, 47.0f, 0.56f, 0.23f, 0.9f, ArtCue.TURN) { key() }
            }
            "ill_sec_recovery_email_ok" -> {
                actor(145.0f, 82.0f, 1.12f, 0.0f, 0.62f, ArtCue.BASE) { mail() }
                actor(222.0f, 47.0f, 1.03f, 0.58f, 0.98f, ArtCue.CONFIRM) { done() }
            }
            "account-recovery-sms" -> {
                actor(127.0f, 81.0f, 0.97f, 0.0f, 0.62f, ArtCue.BASE) { phone() }
                actor(204.0f, 81.0f, 0.85f, 0.24f, 0.87f, ArtCue.SLIDE) { codes() }
            }
            "account-reset-link" -> {
                actor(143.0f, 81.0f, 1.04f, 0.0f, 0.62f, ArtCue.BASE) { mail() }
                actor(215.0f, 58.0f, 0.76f, 0.23f, 0.9f, ArtCue.TURN) { key() }
            }
            "account-recovery-pending" -> {
                actor(145.0f, 81.0f, 0.96f, 0.0f, 0.62f, ArtCue.BASE) { identity() }
                actor(220.0f, 56.0f, 0.94f, 0.24f, 0.87f, ArtCue.SLIDE) { clock() }
            }
            "ill_sec_trusted_devices" -> {
                actor(127.0f, 82.0f, 0.9f, 0.0f, 0.62f, ArtCue.BASE) { device() }
                actor(199.0f, 88.0f, 0.78f, 0.24f, 0.87f, ArtCue.SLIDE) { phone() }
                actor(235.0f, 48.0f, 0.66f, 0.23f, 0.9f, ArtCue.TURN) { key() }
            }
            "ill_sec_notifications" -> {
                actor(142.0f, 80.0f, 1.05f, 0.0f, 0.9f, ArtCue.SWING) { bellSetting() }
                actor(217.0f, 82.0f, 0.77f, 0.24f, 0.87f, ArtCue.SLIDE) { togglePanel() }
            }
            "ill_sec_codes_ready" -> {
                actor(136.0f, 80.0f, 1.04f, 0.0f, 0.62f, ArtCue.BASE) { backup() }
                actor(218.0f, 75.0f, 0.85f, 0.23f, 0.9f, ArtCue.TURN) { key() }
            }
            "ill_sec_secure_review" -> {
                actor(132.0f, 80.0f, 0.94f, 0.0f, 0.62f, ArtCue.BASE) { shield() }
                actor(211.0f, 80.0f, 0.74f, 0.24f, 0.87f, ArtCue.SLIDE) { timeline() }
            }
            "ill_sec_activity_empty" -> {
                actor(146.0f, 81.0f, 1.02f, 0.0f, 0.62f, ArtCue.BASE) { emptyRows() }
                actor(222.0f, 51.0f, 0.76f, 0.24f, 0.87f, ArtCue.SLIDE) { clock() }
            }
            "ill_sec_load_error" -> {
                actor(139.0f, 81.0f, 0.92f, 0.0f, 0.62f, ArtCue.BASE) { timeline() }
                actor(215.0f, 54.0f, 0.91f, 0.58f, 0.98f, ArtCue.CAUTION) { warning() }
            }
            "ill_sec_recovery_options" -> {
                actor(128.0f, 78.0f, 1.0f, 0.02f, 0.9f, ArtCue.TURN) { key() }
                actor(200.0f, 83.0f, 0.8f, 0.24f, 0.87f, ArtCue.SLIDE) { mail() }
                actor(231.0f, 96.0f, 0.52f, 0.32f, 0.87f, ArtCue.SLIDE) { phone() }
            }
            "ill_sec_device_proof" -> {
                actor(140.0f, 80.0f, 1.05f, 0.0f, 0.62f, ArtCue.BASE) { phone() }
                actor(214.0f, 76.0f, 1.02f, 0.18f, 0.92f, ArtCue.TRACE) { fingerprint() }
            }
            // Unknown or future names must not falsely depict a successful
            // verification, recovery, or security operation.
            else -> at(160f, 80f, 1.0f).mail()
        }
    }

    private fun mail() {
        val flap = stage(0.15f, 0.92f)
        ellipse(-48.0f, 29.0f, 96.0f, 8.0f, "shadow", "none", 2.0f)
        rect(-51.0f, -33.0f, 102.0f, 66.0f, 10.0f, "paper", "accent", 2.5f)
        path("soft", "none", 0.0f) {
            moveTo(px(-49.0f), py(26.0f))
            lineTo(px(-8.0f), py(-3.0f))
            quadraticBezierTo(px(0.0f), py(-9.0f), px(8.0f), py(-3.0f))
            lineTo(px(49.0f), py(26.0f))
            quadraticBezierTo(px(47.0f), py(31.0f), px(41.0f), py(31.0f))
            lineTo(px(-41.0f), py(31.0f))
            quadraticBezierTo(px(-47.0f), py(31.0f), px(-49.0f), py(26.0f))
            close()
        }
        path("none", "edge", 1.8f) {
            moveTo(px(-49.0f), py(26.0f))
            lineTo(px(-8.0f), py(-3.0f))
            moveTo(px(49.0f), py(26.0f))
            lineTo(px(8.0f), py(-3.0f))
        }
        path("brand", "none", 0.0f) {
            moveTo(px(-49.0f), py(-24.0f))
            quadraticBezierTo(px(-49.0f), py(-31.0f), px(-41.0f), py(-31.0f))
            lineTo(px(41.0f), py(-31.0f))
            quadraticBezierTo(px(49.0f), py(-31.0f), px(49.0f), py(-24.0f))
            lineTo(px(7f), py(-24f + 31f * flap))
            quadraticBezierTo(px(0f), py(-24f + 36f * flap), px(-7f), py(-24f + 31f * flap))
            close()
        }
        path("none", "white", 1.6f) {
            moveTo(px(-40.0f), py(-25.0f))
            lineTo(px(-7f), py(-24f + 24f * flap))
            quadraticBezierTo(px(0f), py(-24f + 29f * flap), px(7f), py(-24f + 24f * flap))
            lineTo(px(40.0f), py(-25.0f))
        }
    }

    private fun person() {
        ellipse(-11.0f, -26.0f, 22.0f, 22.0f, "accent", "none", 2.0f)
        path("brand", "none", 0.0f) {
            moveTo(px(-23.0f), py(24.0f))
            lineTo(px(-23.0f), py(18.0f))
            cubicTo(px(-23.0f), py(5.0f), px(-13.0f), py(0.0f), px(0.0f), py(0.0f))
            cubicTo(px(13.0f), py(0.0f), px(23.0f), py(5.0f), px(23.0f), py(18.0f))
            lineTo(px(23.0f), py(24.0f))
            close()
        }
    }

    private fun identity() {
        ellipse(-60.0f, 35.0f, 120.0f, 8.0f, "shadow", "none", 2.0f)
        rect(-64.0f, -39.0f, 128.0f, 78.0f, 12.0f, "paper", "accent", 2.3f)
        rect(-58.0f, -33.0f, 116.0f, 14.0f, 5.0f, "soft", "none", 2.0f)
        rect(-53.0f, -14.0f, 43.0f, 42.0f, 8.0f, "soft", "none", 2.0f)
        at(-31.0f, 7.0f, 0.69f).person()
        rect(-2.0f, -13.0f, 49.0f, 5.0f, 2.5f, "accent", "none", 2.0f)
        faded(stage(0.12f, 0.46f)).rect(-2.0f, 0.0f, 40.0f, 4.0f, 2.0f, "muted", "none", 2.0f)
        faded(stage(0.195f, 0.535f)).rect(-2.0f, 11.0f, 29.0f, 4.0f, 2.0f, "muted", "none", 2.0f)
        ellipse(45.0f, 22.0f, 6.0f, 6.0f, "accent", "none", 2.0f)
    }

    private fun scan() {
        ellipse(-48.0f, -48.0f, 96.0f, 96.0f, "soft", "edge", 1.5f)
        at(0.0f, 0.0f, 1.35f).person()
        path("none", "accent", 3.5f) {
            moveTo(px(-42.0f), py(-23.0f))
            lineTo(px(-42.0f), py(-42.0f))
            lineTo(px(-23.0f), py(-42.0f))
        }
        path("none", "accent", 3.5f) {
            moveTo(px(23.0f), py(-42.0f))
            lineTo(px(42.0f), py(-42.0f))
            lineTo(px(42.0f), py(-23.0f))
        }
        path("none", "accent", 3.5f) {
            moveTo(px(42.0f), py(23.0f))
            lineTo(px(42.0f), py(42.0f))
            lineTo(px(23.0f), py(42.0f))
        }
        path("none", "accent", 3.5f) {
            moveTo(px(-23.0f), py(42.0f))
            lineTo(px(-42.0f), py(42.0f))
            lineTo(px(-42.0f), py(23.0f))
        }
        path("none", "accent", 2.0f) {
            moveTo(px(-34.0f), py(0.0f))
            lineTo(px(-24.0f), py(0.0f))
        }
        path("none", "accent", 2.0f) {
            moveTo(px(24.0f), py(0.0f))
            lineTo(px(34.0f), py(0.0f))
        }
        if (phase > 0.10f && phase < 0.90f) {
            val opacity = stage(0.10f, 0.23f) * (1f - stage(0.77f, 0.90f))
            val y = -27f + 54f * stage(0.10f, 0.90f)
            faded(opacity * 0.75f).path("none", "accent", 1.8f) {
                moveTo(px(-31f), py(y))
                lineTo(px(31f), py(y))
            }
        }
    }

    private fun lock() {
        path("none", "accent", 5.0f) {
            moveTo(px(-18.0f), py(-3.0f))
            lineTo(px(-18.0f), py(-16.0f))
            cubicTo(px(-18.0f), py(-40.0f), px(18.0f), py(-40.0f), px(18.0f), py(-16.0f))
            lineTo(px(18f), py(-13f + 10f * stage(0.18f, 0.93f)))
        }
        rect(-28.0f, -5.0f, 56.0f, 43.0f, 9.0f, "brand", "none", 2.0f)
        ellipse(-5.0f, 6.0f, 10.0f, 10.0f, "white", "none", 2.0f)
        rect(-2.5f, 12.0f, 5.0f, 13.0f, 2.0f, "white", "none", 2.0f)
    }

    private fun openLock() {
        path("none", "accent", 5.0f) {
            moveTo(px(-18.0f), py(-3.0f))
            lineTo(px(-18.0f), py(-16.0f))
            cubicTo(px(-18.0f), py(-40.0f), px(18.0f), py(-40.0f), px(18.0f), py(-16.0f))
            lineTo(px(18f), py(-3f - 10f * stage(0.18f, 0.93f)))
        }
        rect(-28.0f, -5.0f, 56.0f, 43.0f, 9.0f, "soft", "accent", 2.5f)
        ellipse(-5.0f, 6.0f, 10.0f, 10.0f, "accent", "none", 2.0f)
        rect(-2.5f, 12.0f, 5.0f, 13.0f, 2.0f, "accent", "none", 2.0f)
    }

    private fun shield() {
        ellipse(-42.0f, 45.0f, 84.0f, 8.0f, "shadow", "none", 2.0f)
        path("brand", "accent", 2.0f) {
            moveTo(px(0.0f), py(-53.0f))
            cubicTo(px(15.0f), py(-42.0f), px(28.0f), py(-39.0f), px(48.0f), py(-37.0f))
            lineTo(px(48.0f), py(-2.0f))
            cubicTo(px(48.0f), py(24.0f), px(28.0f), py(43.0f), px(0.0f), py(53.0f))
            cubicTo(px(-28.0f), py(43.0f), px(-48.0f), py(24.0f), px(-48.0f), py(-2.0f))
            lineTo(px(-48.0f), py(-37.0f))
            cubicTo(px(-28.0f), py(-39.0f), px(-15.0f), py(-42.0f), px(0.0f), py(-53.0f))
            close()
        }
        path("none", "white", 1.7f, trace = stage(0.08f, 0.9f)) {
            moveTo(px(0.0f), py(-44.0f))
            cubicTo(px(13.0f), py(-35.0f), px(27.0f), py(-31.0f), px(39.0f), py(-29.0f))
            lineTo(px(39.0f), py(-2.0f))
            cubicTo(px(39.0f), py(19.0f), px(21.0f), py(35.0f), px(0.0f), py(44.0f))
        }
        path("none", "white", 4.0f) {
            moveTo(px(-11.0f), py(-5.0f))
            lineTo(px(-11.0f), py(-15.0f))
            cubicTo(px(-11.0f), py(-31.0f), px(11.0f), py(-31.0f), px(11.0f), py(-15.0f))
            lineTo(px(11.0f), py(-5.0f))
        }
        rect(-19.0f, -6.0f, 38.0f, 30.0f, 6.0f, "white", "none", 2.0f)
        ellipse(-3.8f, 2.2f, 7.6f, 7.6f, "accent", "none", 2.0f)
        rect(-2.0f, 6.0f, 4.0f, 9.0f, 1.8f, "accent", "none", 2.0f)
    }

    private fun key() {
        path("brand", "accent", 1.5f) {
            moveTo(px(-17.0f), py(-28.0f))
            cubicTo(px(-31.0f), py(-28.0f), px(-39.0f), py(-16.0f), px(-39.0f), py(-4.0f))
            cubicTo(px(-39.0f), py(11.0f), px(-28.0f), py(22.0f), px(-14.0f), py(22.0f))
            cubicTo(px(-7.0f), py(22.0f), px(-2.0f), py(19.0f), px(3.0f), py(14.0f))
            lineTo(px(31.0f), py(14.0f))
            lineTo(px(31.0f), py(4.0f))
            lineTo(px(42.0f), py(4.0f))
            lineTo(px(42.0f), py(-8.0f))
            lineTo(px(6.0f), py(-8.0f))
            cubicTo(px(2.0f), py(-20.0f), px(-4.0f), py(-28.0f), px(-17.0f), py(-28.0f))
            close()
        }
        ellipse(-25.0f, -11.0f, 16.0f, 16.0f, "paper", "none", 2.0f)
        path("none", "white", 1.8f) {
            moveTo(px(7.0f), py(-3.0f))
            lineTo(px(36.0f), py(-3.0f))
        }
    }

    private fun password() {
        ellipse(-64.0f, 27.0f, 128.0f, 8.0f, "shadow", "none", 2.0f)
        rect(-65.0f, -30.0f, 130.0f, 60.0f, 11.0f, "paper", "accent", 2.4f)
        rect(-56.0f, -21.0f, 112.0f, 16.0f, 6.0f, "soft", "none", 2.0f)
        rect(-56.0f, 1.0f, 112.0f, 19.0f, 6.0f, "soft", "edge", 1.2f)
        maskedDot(-43.0f, 10.0f, 3.5f, 0.14f, 0.32f)
        maskedDot(-27.0f, 10.0f, 3.5f, 0.235f, 0.415f)
        maskedDot(-11.0f, 10.0f, 3.5f, 0.33f, 0.51f)
        maskedDot(5.0f, 10.0f, 3.5f, 0.425f, 0.605f)
        maskedDot(21.0f, 10.0f, 3.5f, 0.52f, 0.7f)
        maskedDot(37.0f, 10.0f, 3.5f, 0.615f, 0.795f)
        path("none", "accent", 2.0f) {
            moveTo(px(48.0f), py(5.0f))
            lineTo(px(48.0f), py(15.0f))
        }
        rect(-50.0f, -15.0f, 44.0f, 4.0f, 2.0f, "muted", "none", 2.0f)
    }

    private fun codes() {
        ellipse(-62.0f, 30.0f, 124.0f, 7.0f, "shadow", "none", 2.0f)
        rect(-63.0f, -32.0f, 126.0f, 64.0f, 11.0f, "paper", "accent", 2.4f)
        rect(-52.0f, -23.0f, 50.0f, 4.0f, 2.0f, "accent", "none", 2.0f)
        rect(-52.0f, -14.0f, 36.0f, 3.0f, 1.5f, "muted", "none", 2.0f)
        rect(-52.0f, 1.0f, 15.0f, 18.0f, 4.0f, "soft", "accent", 2.0f)
        maskedDot(-44.5f, 10.0f, 2.6f, 0.22f, 0.45f)
        rect(-34.0f, 1.0f, 15.0f, 18.0f, 4.0f, "soft", "edge", 1.2f)
        maskedDot(-26.5f, 10.0f, 2.6f, 0.4f, 0.63f)
        rect(-16.0f, 1.0f, 15.0f, 18.0f, 4.0f, "soft", "edge", 1.2f)
        maskedDot(-8.5f, 10.0f, 2.6f, 0.58f, 0.81f)
        rect(2.0f, 1.0f, 15.0f, 18.0f, 4.0f, "soft", "edge", 1.2f)
        rect(20.0f, 1.0f, 15.0f, 18.0f, 4.0f, "soft", "edge", 1.2f)
        rect(38.0f, 1.0f, 15.0f, 18.0f, 4.0f, "soft", "edge", 1.2f)
        path("none", "muted", 1.5f) {
            moveTo(px(35.0f), py(-21.0f))
            lineTo(px(49.0f), py(-21.0f))
        }
    }

    private fun backup() {
        ellipse(-40.0f, 49.0f, 80.0f, 7.0f, "shadow", "none", 2.0f)
        faded(stage(0.12f, 0.46f)).rect(-43.0f, -43.0f, 86.0f, 94.0f, 9.0f, "soft", "edge", 1.8f)
        path("paper", "accent", 2.3f) {
            moveTo(px(-39.0f), py(-51.0f))
            lineTo(px(19.0f), py(-51.0f))
            lineTo(px(42.0f), py(-28.0f))
            lineTo(px(42.0f), py(43.0f))
            quadraticBezierTo(px(42.0f), py(50.0f), px(35.0f), py(50.0f))
            lineTo(px(-32.0f), py(50.0f))
            quadraticBezierTo(px(-39.0f), py(50.0f), px(-39.0f), py(43.0f))
            close()
        }
        path("soft", "accent", 1.6f) {
            moveTo(px(19.0f), py(-51.0f))
            lineTo(px(19.0f), py(-28.0f))
            lineTo(px(42.0f), py(-28.0f))
            close()
        }
        rect(-27.0f, -39.0f, 31.0f, 5.0f, 2.0f, "accent", "none", 2.0f)
        faded(stage(0.195f, 0.535f)).rect(-27.0f, -18.0f, 24.0f, 4.0f, 2.0f, "muted", "none", 2.0f)
        faded(stage(0.27f, 0.61f)).rect(3.0f, -18.0f, 24.0f, 4.0f, 2.0f, "muted", "none", 2.0f)
        faded(stage(0.345f, 0.685f)).rect(-27.0f, 0.0f, 24.0f, 4.0f, 2.0f, "muted", "none", 2.0f)
        faded(stage(0.42f, 0.76f)).rect(3.0f, 0.0f, 24.0f, 4.0f, 2.0f, "muted", "none", 2.0f)
        faded(stage(0.495f, 0.835f)).rect(-27.0f, 18.0f, 24.0f, 4.0f, 2.0f, "muted", "none", 2.0f)
        faded(stage(0.57f, 0.91f)).rect(3.0f, 18.0f, 24.0f, 4.0f, 2.0f, "muted", "none", 2.0f)
        faded(stage(0.6f, 0.94f)).rect(-27.0f, 35.0f, 24.0f, 4.0f, 2.0f, "muted", "none", 2.0f)
        faded(stage(0.6f, 0.94f)).rect(3.0f, 35.0f, 24.0f, 4.0f, 2.0f, "muted", "none", 2.0f)
    }

    private fun phone() {
        ellipse(-34.0f, 53.0f, 68.0f, 7.0f, "shadow", "none", 2.0f)
        rect(-35.0f, -55.0f, 70.0f, 112.0f, 12.0f, "brand", "accent", 2.0f)
        rect(-29.0f, -47.0f, 58.0f, 94.0f, 8.0f, "paper", "none", 2.0f)
        rect(-11.0f, -51.0f, 22.0f, 3.0f, 1.5f, "white", "none", 2.0f)
        rect(-10.0f, 50.0f, 20.0f, 3.0f, 1.5f, "white", "none", 2.0f)
        rect(-22.0f, -34.0f, 44.0f, 9.0f, 4.0f, "soft", "none", 2.0f)
        rect(-22.0f, -17.0f, 44.0f, 40.0f, 6.0f, "soft", "edge", 1.2f)
        maskedDot(-14.0f, 3.0f, 3.8f, 0.25f, 0.47f)
        maskedDot(0.0f, 3.0f, 3.8f, 0.39f, 0.61f)
        maskedDot(14.0f, 3.0f, 3.8f, 0.53f, 0.75f)
        rect(-16.0f, 31.0f, 32.0f, 5.0f, 2.5f, "accent", "none", 2.0f)
    }

    private fun device() {
        ellipse(-62.0f, 38.0f, 124.0f, 8.0f, "shadow", "none", 2.0f)
        rect(-61.0f, -44.0f, 122.0f, 78.0f, 10.0f, "brand", "accent", 2.0f)
        rect(-54.0f, -37.0f, 108.0f, 59.0f, 5.0f, "paper", "none", 2.0f)
        rect(-46.0f, -29.0f, 92.0f, 8.0f, 3.0f, "soft", "none", 2.0f)
        rect(-46.0f, -14.0f, 20.0f, 25.0f, 4.0f, "soft", "none", 2.0f)
        rect(-18.0f, -13.0f, 54.0f, 4.0f, 2.0f, "accent", "none", 2.0f)
        rect(-18.0f, -2.0f, 42.0f, 4.0f, 2.0f, "muted", "none", 2.0f)
        rect(-18.0f, 9.0f, 32.0f, 4.0f, 2.0f, "muted", "none", 2.0f)
        path("soft", "accent", 2.0f) {
            moveTo(px(-18.0f), py(34.0f))
            lineTo(px(18.0f), py(34.0f))
            lineTo(px(23.0f), py(42.0f))
            lineTo(px(36.0f), py(42.0f))
            quadraticBezierTo(px(39.0f), py(42.0f), px(39.0f), py(46.0f))
            lineTo(px(-39.0f), py(46.0f))
            quadraticBezierTo(px(-39.0f), py(42.0f), px(-36.0f), py(42.0f))
            lineTo(px(-23.0f), py(42.0f))
            close()
        }
    }

    private fun magnify() {
        ellipse(-36.0f, -36.0f, 72.0f, 72.0f, "paper", "accent", 4.0f)
        path("none", "accent", 8.0f) {
            moveTo(px(25.0f), py(25.0f))
            lineTo(px(47.0f), py(47.0f))
        }
        path("none", "edge", 2.0f) {
            moveTo(px(-25.0f), py(-7.0f))
            quadraticBezierTo(px(-23.0f), py(-24.0f), px(-6.0f), py(-25.0f))
        }
        at(0.0f, 0.0f, 0.43f).mail()
    }

    private fun clock() {
        ellipse(-29.0f, -29.0f, 58.0f, 58.0f, "paper", "accent", 2.5f)
        ellipse(-23.0f, -23.0f, 46.0f, 46.0f, "soft", "none", 2.0f)
        ellipse(-1.8f, -19.8f, 3.6f, 3.6f, "muted", "none", 2.0f)
        ellipse(16.2f, -1.8f, 3.6f, 3.6f, "muted", "none", 2.0f)
        ellipse(-1.8f, 16.2f, 3.6f, 3.6f, "muted", "none", 2.0f)
        ellipse(-19.8f, -1.8f, 3.6f, 3.6f, "muted", "none", 2.0f)
        val angle = -1.85f * (1f - stage(0.12f, 0.98f))
        val ca = cos(angle)
        val sa = sin(angle)
        path("none", "accent", 3f) {
            moveTo(px(13f * sa), py(1f - 13f * ca))
            lineTo(px(0f), py(1f))
            lineTo(px(10f * ca - 6f * sa), py(1f + 10f * sa + 6f * ca))
        }
        ellipse(-2.5f, -2.5f, 5.0f, 5.0f, "accent", "none", 2.0f)
    }

    private fun arrow() {
        path("none", "accent", 4.0f, trace = stage(0.08f, 0.96f)) {
            moveTo(px(-22.0f), py(0.0f))
            lineTo(px(20.0f), py(0.0f))
        }
        path("none", "accent", 4.0f, trace = stage(0.4f, 0.96f)) {
            moveTo(px(11.0f), py(-10.0f))
            lineTo(px(22.0f), py(0.0f))
            lineTo(px(11.0f), py(10.0f))
        }
    }

    private fun broken() {
        val gap = 11f * (1f - stage(0.08f, 0.87f))
        path("none", "accent", 4.0f) {
            moveTo(px(-20.0f + gap), py(5.0f))
            lineTo(px(-28.0f + gap), py(-3.0f))
            quadraticBezierTo(px(-36.0f + gap), py(-11.0f), px(-28.0f + gap), py(-19.0f))
            quadraticBezierTo(px(-20.0f + gap), py(-27.0f), px(-12.0f + gap), py(-19.0f))
            lineTo(px(-5.0f + gap), py(-12.0f))
        }
        path("none", "accent", 4.0f) {
            moveTo(px(20.0f - gap), py(-5.0f))
            lineTo(px(28.0f - gap), py(3.0f))
            quadraticBezierTo(px(36.0f - gap), py(11.0f), px(28.0f - gap), py(19.0f))
            quadraticBezierTo(px(20.0f - gap), py(27.0f), px(12.0f - gap), py(19.0f))
            lineTo(px(5.0f - gap), py(12.0f))
        }
        path("none", "warn", 3.5f, trace = stage(0.43f, 0.96f)) {
            moveTo(px(-7.0f), py(5.0f))
            lineTo(px(7.0f), py(-5.0f))
        }
    }

    private fun logout() {
        rect(-29.0f, -32.0f, 44.0f, 64.0f, 8.0f, "paper", "accent", 2.5f)
        path("none", "accent", 3.7f, trace = stage(0.08f, 0.96f)) {
            moveTo(px(-7.0f), py(0.0f))
            lineTo(px(32.0f), py(0.0f))
        }
        path("none", "accent", 3.7f, trace = stage(0.4f, 0.96f)) {
            moveTo(px(22.0f), py(-10.0f))
            lineTo(px(33.0f), py(0.0f))
            lineTo(px(22.0f), py(10.0f))
        }
        ellipse(-19.0f, 2.0f, 4.0f, 4.0f, "muted", "none", 2.0f)
    }

    private fun timeline() {
        ellipse(-55.0f, 46.0f, 110.0f, 6.0f, "shadow", "none", 2.0f)
        rect(-57.0f, -46.0f, 114.0f, 92.0f, 11.0f, "paper", "accent", 2.3f)
        rect(-47.0f, -36.0f, 94.0f, 12.0f, 4.0f, "soft", "none", 2.0f)
        path("none", "edge", 2.0f) {
            moveTo(px(-38.0f), py(-9.0f))
            lineTo(px(-38.0f), py(29.0f))
        }
        ellipse(-43.0f, -14.0f, 10.0f, 10.0f, "accent", "none", 2.0f)
        rect(-26.0f, -14.0f, 54.0f, 4.0f, 2.0f, "accent", "none", 2.0f)
        faded(stage(0.12f, 0.46f)).rect(-26.0f, -7.0f, 32.0f, 3.0f, 1.5f, "muted", "none", 2.0f)
        ellipse(-43.0f, 5.0f, 10.0f, 10.0f, "accent", "none", 2.0f)
        rect(-26.0f, 5.0f, 47.0f, 4.0f, 2.0f, "accent", "none", 2.0f)
        faded(stage(0.195f, 0.535f)).rect(-26.0f, 12.0f, 35.0f, 3.0f, 1.5f, "muted", "none", 2.0f)
        ellipse(-43.0f, 24.0f, 10.0f, 10.0f, "accent", "none", 2.0f)
        rect(-26.0f, 24.0f, 40.0f, 4.0f, 2.0f, "accent", "none", 2.0f)
        faded(stage(0.27f, 0.61f)).rect(-26.0f, 31.0f, 38.0f, 3.0f, 1.5f, "muted", "none", 2.0f)
    }

    private fun done() {
        ellipse(-24.0f, -22.0f, 48.0f, 48.0f, "shadow", "none", 2.0f)
        ellipse(-24.0f, -24.0f, 48.0f, 48.0f, "paper", "none", 2.0f)
        ellipse(-20.0f, -20.0f, 40.0f, 40.0f, "goodBg", "good", 1.8f)
        path("none", "good", 4.6f, trace = stage(0.22f, 0.98f)) {
            moveTo(px(-9.0f), py(0.0f))
            lineTo(px(-2.0f), py(7.0f))
            lineTo(px(10.0f), py(-8.0f))
        }
    }

    private fun warning() {
        ellipse(-24.0f, -22.0f, 48.0f, 48.0f, "shadow", "none", 2.0f)
        ellipse(-24.0f, -24.0f, 48.0f, 48.0f, "paper", "none", 2.0f)
        ellipse(-20.0f, -20.0f, 40.0f, 40.0f, "warnBg", "warn", 1.8f)
        path("none", "warn", 4.0f, trace = stage(0.12f, 0.82f)) {
            moveTo(px(0.0f), py(-10.0f))
            lineTo(px(0.0f), py(3.0f))
        }
        ellipse(-2.4f, 7.6f, 4.8f, 4.8f, "warn", "none", 2.0f)
    }

    private fun minus() {
        ellipse(-24.0f, -22.0f, 48.0f, 48.0f, "shadow", "none", 2.0f)
        ellipse(-24.0f, -24.0f, 48.0f, 48.0f, "paper", "none", 2.0f)
        ellipse(-20.0f, -20.0f, 40.0f, 40.0f, "warnBg", "warn", 1.8f)
        path("none", "warn", 4.0f, trace = stage(0.15f, 0.92f)) {
            moveTo(px(-10.0f), py(0.0f))
            lineTo(px(10.0f), py(0.0f))
        }
    }

    private fun plus() {
        ellipse(-24.0f, -22.0f, 48.0f, 48.0f, "shadow", "none", 2.0f)
        ellipse(-24.0f, -24.0f, 48.0f, 48.0f, "paper", "none", 2.0f)
        ellipse(-20.0f, -20.0f, 40.0f, 40.0f, "soft", "accent", 1.8f)
        path("none", "accent", 3.5f, trace = stage(0.12f, 0.9f)) {
            moveTo(px(-9.0f), py(0.0f))
            lineTo(px(9.0f), py(0.0f))
        }
        path("none", "accent", 3.5f, trace = stage(0.28f, 0.9f)) {
            moveTo(px(0.0f), py(-9.0f))
            lineTo(px(0.0f), py(9.0f))
        }
    }

    private fun stop() {
        ellipse(-24.0f, -22.0f, 48.0f, 48.0f, "shadow", "none", 2.0f)
        ellipse(-24.0f, -24.0f, 48.0f, 48.0f, "paper", "none", 2.0f)
        ellipse(-20.0f, -20.0f, 40.0f, 40.0f, "badBg", "bad", 1.8f)
        path("none", "bad", 4.0f, trace = stage(0.12f, 0.95f)) {
            moveTo(px(-8.0f), py(-8.0f))
            lineTo(px(8.0f), py(8.0f))
        }
        path("none", "bad", 4.0f, trace = stage(0.25f, 0.95f)) {
            moveTo(px(8.0f), py(-8.0f))
            lineTo(px(-8.0f), py(8.0f))
        }
    }

    private fun tray() {
        ellipse(-79.0f, 41.0f, 158.0f, 12.0f, "shadow", "none", 2.0f)
        path("brand", "accent", 2.5f) {
            moveTo(px(-76.0f), py(-25.0f))
            lineTo(px(-50.0f), py(-52.0f))
            quadraticBezierTo(px(-48.0f), py(-55.0f), px(-43.0f), py(-55.0f))
            lineTo(px(43.0f), py(-55.0f))
            quadraticBezierTo(px(48.0f), py(-55.0f), px(50.0f), py(-52.0f))
            lineTo(px(76.0f), py(-25.0f))
            lineTo(px(76.0f), py(28.0f))
            quadraticBezierTo(px(76.0f), py(39.0f), px(65.0f), py(39.0f))
            lineTo(px(-65.0f), py(39.0f))
            quadraticBezierTo(px(-76.0f), py(39.0f), px(-76.0f), py(28.0f))
            close()
        }
        path("soft", "accent", 2.0f) {
            moveTo(px(-59.0f), py(-23.0f))
            lineTo(px(-41.0f), py(-43.0f))
            lineTo(px(41.0f), py(-43.0f))
            lineTo(px(59.0f), py(-23.0f))
            lineTo(px(45.0f), py(9.0f))
            lineTo(px(-45.0f), py(9.0f))
            close()
        }
        path("paper", "edge", 1.8f) {
            moveTo(px(-45.0f), py(9.0f))
            lineTo(px(-59.0f), py(-23.0f))
            lineTo(px(-41.0f), py(-43.0f))
            lineTo(px(-32.0f), py(-19.0f))
            lineTo(px(32.0f), py(-19.0f))
            lineTo(px(41.0f), py(-43.0f))
            lineTo(px(59.0f), py(-23.0f))
            lineTo(px(45.0f), py(9.0f))
            close()
        }
        path("brand", "accent", 2.2f) {
            moveTo(px(-76.0f), py(-25.0f))
            lineTo(px(-27.0f), py(-25.0f))
            quadraticBezierTo(px(-21.0f), py(-25.0f), px(-17.0f), py(-18.0f))
            quadraticBezierTo(px(-11.0f), py(-7.0f), px(0.0f), py(-7.0f))
            quadraticBezierTo(px(11.0f), py(-7.0f), px(17.0f), py(-18.0f))
            quadraticBezierTo(px(21.0f), py(-25.0f), px(27.0f), py(-25.0f))
            lineTo(px(76.0f), py(-25.0f))
            lineTo(px(76.0f), py(28.0f))
            quadraticBezierTo(px(76.0f), py(39.0f), px(65.0f), py(39.0f))
            lineTo(px(-65.0f), py(39.0f))
            quadraticBezierTo(px(-76.0f), py(39.0f), px(-76.0f), py(28.0f))
            close()
        }
        path("none", "white", 2.0f, trace = stage(0.16f, 0.92f)) {
            moveTo(px(-67.0f), py(-23.0f))
            lineTo(px(-27.0f), py(-23.0f))
            quadraticBezierTo(px(-22.0f), py(-23.0f), px(-18.0f), py(-16.0f))
            quadraticBezierTo(px(-11.0f), py(-6.0f), px(0.0f), py(-6.0f))
            quadraticBezierTo(px(11.0f), py(-6.0f), px(18.0f), py(-16.0f))
            quadraticBezierTo(px(22.0f), py(-23.0f), px(27.0f), py(-23.0f))
            lineTo(px(67.0f), py(-23.0f))
        }
        rect(-18.0f, 18.0f, 36.0f, 5.0f, 2.5f, "whiteLow", "none", 2.0f)
    }

    private fun sparkle() {
        path("accent", "none", 0.0f) {
            moveTo(px(0.0f), py(-8.0f))
            quadraticBezierTo(px(1.0f), py(-1.0f), px(8.0f), py(0.0f))
            quadraticBezierTo(px(1.0f), py(1.0f), px(0.0f), py(8.0f))
            quadraticBezierTo(px(-1.0f), py(1.0f), px(-8.0f), py(0.0f))
            quadraticBezierTo(px(-1.0f), py(-1.0f), px(0.0f), py(-8.0f))
            close()
        }
    }

    private fun hollowStar() {
        path("soft", "accent", 3.2f) {
            moveTo(px(0.0f), py(-37.0f))
            lineTo(px(11.0f), py(-13.0f))
            lineTo(px(37.0f), py(-10.0f))
            lineTo(px(18.0f), py(8.0f))
            lineTo(px(23.0f), py(34.0f))
            lineTo(px(0.0f), py(21.0f))
            lineTo(px(-23.0f), py(34.0f))
            lineTo(px(-18.0f), py(8.0f))
            lineTo(px(-37.0f), py(-10.0f))
            lineTo(px(-11.0f), py(-13.0f))
            close()
        }
    }

    private fun planeRest() {
        path("brand", "accent", 2.0f) {
            moveTo(px(-51.0f), py(-30.0f))
            lineTo(px(54.0f), py(-3.0f))
            lineTo(px(-45.0f), py(37.0f))
            lineTo(px(-30.0f), py(3.0f))
            close()
        }
        path("soft", "accent", 1.8f) {
            moveTo(px(-30.0f), py(3.0f))
            lineTo(px(54.0f), py(-3.0f))
            lineTo(px(-10.0f), py(14.0f))
            lineTo(px(-20.0f), py(30.0f))
            close()
        }
        path("none", "white", 1.7f) {
            moveTo(px(-42.0f), py(-23.0f))
            lineTo(px(41.0f), py(-4.0f))
        }
        path("none", "edge", 2.0f) {
            moveTo(px(-58.0f), py(44.0f))
            lineTo(px(-15.0f), py(44.0f))
        }
        path("none", "edge", 2.0f) {
            moveTo(px(0.0f), py(44.0f))
            lineTo(px(24.0f), py(44.0f))
        }
    }

    private fun blankPage() {
        ellipse(-39.0f, 46.0f, 78.0f, 7.0f, "shadow", "none", 2.0f)
        path("paper", "accent", 2.2f) {
            moveTo(px(-40.0f), py(-48.0f))
            lineTo(px(16.0f), py(-48.0f))
            lineTo(px(40.0f), py(-24.0f))
            lineTo(px(40.0f), py(43.0f))
            quadraticBezierTo(px(40.0f), py(48.0f), px(33.0f), py(48.0f))
            lineTo(px(-33.0f), py(48.0f))
            quadraticBezierTo(px(-40.0f), py(48.0f), px(-40.0f), py(41.0f))
            close()
        }
        path("soft", "accent", 1.8f) {
            moveTo(px(16.0f), py(-48.0f))
            lineTo(px(16.0f), py(-24.0f))
            lineTo(px(40.0f), py(-24.0f))
            close()
        }
        faded(stage(0.12f, 0.46f)).rect(-28.0f, -22.0f, 28.0f, 4.0f, 2.0f, "muted", "none", 2.0f)
        faded(stage(0.195f, 0.535f)).rect(-28.0f, -9.0f, 50.0f, 3.0f, 1.5f, "edge", "none", 2.0f)
        faded(stage(0.27f, 0.61f)).rect(-28.0f, 3.0f, 43.0f, 3.0f, 1.5f, "edge", "none", 2.0f)
    }

    private fun pencil() {
        path("brand", "accent", 1.8f) {
            moveTo(px(-30.0f), py(24.0f))
            lineTo(px(-23.0f), py(8.0f))
            lineTo(px(19.0f), py(-34.0f))
            quadraticBezierTo(px(24.0f), py(-39.0f), px(29.0f), py(-34.0f))
            lineTo(px(36.0f), py(-27.0f))
            quadraticBezierTo(px(41.0f), py(-22.0f), px(36.0f), py(-17.0f))
            lineTo(px(-6.0f), py(25.0f))
            lineTo(px(-30.0f), py(32.0f))
            close()
        }
        path("paper", "accent", 1.5f) {
            moveTo(px(-30.0f), py(32.0f))
            lineTo(px(-23.0f), py(8.0f))
            lineTo(px(-6.0f), py(25.0f))
            close()
        }
        path("accent", "none", 0.0f) {
            moveTo(px(-30.0f), py(32.0f))
            lineTo(px(-27.0f), py(20.0f))
            lineTo(px(-18.0f), py(29.0f))
            close()
        }
        path("none", "white", 2.0f) {
            moveTo(px(-18.0f), py(8.0f))
            lineTo(px(24.0f), py(-34.0f))
        }
    }

    private fun calendarBlank() {
        ellipse(-58.0f, 43.0f, 116.0f, 7.0f, "shadow", "none", 2.0f)
        rect(-57.0f, -42.0f, 114.0f, 88.0f, 12.0f, "paper", "accent", 2.4f)
        rect(-57.0f, -42.0f, 114.0f, 26.0f, 11.0f, "brand", "none", 2.0f)
        rect(-57.0f, -25.0f, 114.0f, 9.0f, 0.0f, "brand", "none", 2.0f)
        rect(-35.0f, -52.0f, 7.0f, 17.0f, 3.5f, "accent", "none", 2.0f)
        rect(28.0f, -52.0f, 7.0f, 17.0f, 3.5f, "accent", "none", 2.0f)
        faded(stage(0.12f, 0.46f)).rect(-43.0f, -7.0f, 14.0f, 14.0f, 4.0f, "soft", "edge", 1.1f)
        faded(stage(0.195f, 0.535f)).rect(-43.0f, 15.0f, 14.0f, 14.0f, 4.0f, "soft", "edge", 1.1f)
        faded(stage(0.27f, 0.61f)).rect(-19.0f, -7.0f, 14.0f, 14.0f, 4.0f, "soft", "edge", 1.1f)
        faded(stage(0.345f, 0.685f)).rect(-19.0f, 15.0f, 14.0f, 14.0f, 4.0f, "soft", "edge", 1.1f)
        faded(stage(0.42f, 0.76f)).rect(5.0f, -7.0f, 14.0f, 14.0f, 4.0f, "soft", "edge", 1.1f)
        faded(stage(0.495f, 0.835f)).rect(5.0f, 15.0f, 14.0f, 14.0f, 4.0f, "soft", "edge", 1.1f)
        faded(stage(0.57f, 0.91f)).rect(29.0f, -7.0f, 14.0f, 14.0f, 4.0f, "soft", "edge", 1.1f)
        faded(stage(0.6f, 0.94f)).rect(29.0f, 15.0f, 14.0f, 14.0f, 4.0f, "soft", "edge", 1.1f)
    }

    private fun archiveBox() {
        ellipse(-60.0f, 42.0f, 120.0f, 8.0f, "shadow", "none", 2.0f)
        path("soft", "accent", 2.3f) {
            moveTo(px(-59.0f), py(-22.0f))
            lineTo(px(-39.0f), py(-40.0f))
            lineTo(px(39.0f), py(-40.0f))
            lineTo(px(59.0f), py(-22.0f))
            lineTo(px(48.0f), py(4.0f))
            lineTo(px(-48.0f), py(4.0f))
            close()
        }
        path("paper", "edge", 1.5f) {
            moveTo(px(-48.0f), py(4.0f))
            lineTo(px(-59.0f), py(-22.0f))
            lineTo(px(-39.0f), py(-40.0f))
            lineTo(px(-30.0f), py(-21.0f))
            lineTo(px(30.0f), py(-21.0f))
            lineTo(px(39.0f), py(-40.0f))
            lineTo(px(59.0f), py(-22.0f))
            lineTo(px(48.0f), py(4.0f))
            close()
        }
        path("brand", "accent", 2.0f) {
            moveTo(px(-59.0f), py(-22.0f))
            lineTo(px(59.0f), py(-22.0f))
            lineTo(px(53.0f), py(34.0f))
            quadraticBezierTo(px(52.0f), py(41.0f), px(44.0f), py(41.0f))
            lineTo(px(-44.0f), py(41.0f))
            quadraticBezierTo(px(-52.0f), py(41.0f), px(-53.0f), py(34.0f))
            close()
        }
        rect(-22.0f, -7.0f, 44.0f, 13.0f, 5.0f, "paper", "none", 2.0f)
        path("none", "accent", 2.0f) {
            moveTo(px(-12.0f), py(0.0f))
            lineTo(px(12.0f), py(0.0f))
        }
    }

    private fun emptyBin() {
        ellipse(-42.0f, 45.0f, 84.0f, 8.0f, "shadow", "none", 2.0f)
        path("brand", "accent", 2.3f) {
            moveTo(px(-42.0f), py(-23.0f))
            lineTo(px(-34.0f), py(37.0f))
            quadraticBezierTo(px(-33.0f), py(45.0f), px(-24.0f), py(45.0f))
            lineTo(px(24.0f), py(45.0f))
            quadraticBezierTo(px(33.0f), py(45.0f), px(34.0f), py(37.0f))
            lineTo(px(42.0f), py(-23.0f))
            close()
        }
        path("soft", "accent", 2.0f) {
            moveTo(px(-44.0f), py(-23.0f))
            quadraticBezierTo(px(0.0f), py(-39.0f), px(44.0f), py(-23.0f))
            quadraticBezierTo(px(0.0f), py(-9.0f), px(-44.0f), py(-23.0f))
            close()
        }
        path("paper", "edge", 1.6f) {
            moveTo(px(-33.0f), py(-23.0f))
            quadraticBezierTo(px(0.0f), py(-32.0f), px(33.0f), py(-23.0f))
            quadraticBezierTo(px(0.0f), py(-15.0f), px(-33.0f), py(-23.0f))
            close()
        }
        path("none", "white", 2.3f) {
            moveTo(px(-16.0f), py(-6.0f))
            lineTo(px(-12.0f), py(32.0f))
        }
        path("none", "white", 2.3f) {
            moveTo(px(16.0f), py(-6.0f))
            lineTo(px(12.0f), py(32.0f))
        }
        path("none", "white", 2.3f) {
            moveTo(px(0.0f), py(-5.0f))
            lineTo(px(0.0f), py(34.0f))
        }
        val lid = 22f * (1f - stage(0.18f, 0.95f))
        rect(-45f, -48f + lid, 90.0f, 8.0f, 4.0f, "soft", "accent", 2.0f)
        rect(-13f, -55f + lid, 26.0f, 8.0f, 4.0f, "brand", "accent", 1.4f)
    }

    private fun gate() {
        ellipse(-63.0f, 47.0f, 126.0f, 8.0f, "shadow", "none", 2.0f)
        rect(-57.0f, -39.0f, 14.0f, 85.0f, 5.0f, "brand", "none", 2.0f)
        rect(43.0f, -39.0f, 14.0f, 85.0f, 5.0f, "brand", "none", 2.0f)
        rect(-57.0f, -39.0f, 114.0f, 12.0f, 5.0f, "brand", "none", 2.0f)
        val door = 15f * (1f - stage(0.18f, 0.95f))
        rect(-43f + door, -18.0f, 28.0f, 46.0f, 6.0f, "soft", "accent", 1.8f)
        rect(15f - door, -18.0f, 28.0f, 46.0f, 6.0f, "soft", "accent", 1.8f)
        path("none", "edge", 2.4f) {
            moveTo(px(-10.0f), py(36.0f))
            lineTo(px(10.0f), py(36.0f))
        }
        path("none", "edge", 2.4f) {
            moveTo(px(-6.0f), py(43.0f))
            lineTo(px(6.0f), py(43.0f))
        }
        path("none", "accent", 2.0f) {
            moveTo(px(-34f + door), py(3.0f))
            lineTo(px(-24f + door), py(3.0f))
        }
        path("none", "accent", 2.0f) {
            moveTo(px(24f - door), py(3.0f))
            lineTo(px(34f - door), py(3.0f))
        }
    }

    private fun lensEmpty() {
        ellipse(-39.0f, -39.0f, 78.0f, 78.0f, "paper", "accent", 4.0f)
        ellipse(-31.0f, -31.0f, 62.0f, 62.0f, "soft", "none", 2.0f)
        path("none", "accent", 8.0f) {
            moveTo(px(28.0f), py(28.0f))
            lineTo(px(50.0f), py(50.0f))
        }
        path("none", "edge", 2.5f) {
            moveTo(px(-14.0f), py(0.0f))
            lineTo(px(14.0f), py(0.0f))
        }
        path("none", "edge", 2.0f) {
            moveTo(px(-24.0f), py(-8.0f))
            quadraticBezierTo(px(-22.0f), py(-23.0f), px(-7.0f), py(-25.0f))
        }
    }

    private fun blankContacts() {
        ellipse(-62.0f, 45.0f, 124.0f, 8.0f, "shadow", "none", 2.0f)
        rect(-53.0f, -48.0f, 106.0f, 96.0f, 12.0f, "paper", "accent", 2.3f)
        rect(-53.0f, -48.0f, 19.0f, 96.0f, 9.0f, "brand", "none", 2.0f)
        rect(-63.0f, -32.0f, 22.0f, 6.0f, 3.0f, "accent", "none", 2.0f)
        rect(-63.0f, -3.0f, 22.0f, 6.0f, 3.0f, "accent", "none", 2.0f)
        rect(-63.0f, 26.0f, 22.0f, 6.0f, 3.0f, "accent", "none", 2.0f)
        faded(stage(0.12f, 0.46f)).ellipse(-16.0f, -34.0f, 52.0f, 52.0f, "soft", "edge", 1.8f)
        ellipse(1.0f, -25.0f, 18.0f, 18.0f, "none", "accent", 2.3f)
        path("none", "accent", 2.3f) {
            moveTo(px(-7.0f), py(7.0f))
            cubicTo(px(-7.0f), py(-5.0f), px(27.0f), py(-5.0f), px(27.0f), py(7.0f))
        }
        faded(stage(0.195f, 0.535f)).rect(-12.0f, 27.0f, 44.0f, 4.0f, 2.0f, "edge", "none", 2.0f)
        faded(stage(0.27f, 0.61f)).rect(-3.0f, 36.0f, 26.0f, 3.0f, 1.5f, "edge", "none", 2.0f)
    }

    private fun emptyTag() {
        path("paper", "accent", 2.6f) {
            moveTo(px(-45.0f), py(-33.0f))
            lineTo(px(0.0f), py(-33.0f))
            lineTo(px(47.0f), py(12.0f))
            quadraticBezierTo(px(51.0f), py(16.0f), px(47.0f), py(21.0f))
            lineTo(px(20.0f), py(47.0f))
            quadraticBezierTo(px(16.0f), py(51.0f), px(12.0f), py(47.0f))
            lineTo(px(-45.0f), py(-10.0f))
            quadraticBezierTo(px(-49.0f), py(-14.0f), px(-49.0f), py(-19.0f))
            lineTo(px(-49.0f), py(-28.0f))
            quadraticBezierTo(px(-49.0f), py(-33.0f), px(-45.0f), py(-33.0f))
            close()
        }
        ellipse(-34.0f, -21.0f, 12.0f, 12.0f, "soft", "none", 2.0f)
        ellipse(-34.0f, -21.0f, 12.0f, 12.0f, "none", "accent", 2.0f)
        path("none", "edge", 2.0f) {
            moveTo(px(-10.0f), py(-3.0f))
            lineTo(px(17.0f), py(24.0f))
        }
        path("none", "edge", 2.0f) {
            moveTo(px(-2.0f), py(-12.0f))
            lineTo(px(24.0f), py(14.0f))
        }
    }

    private fun paperClip() {
        path("none", "accent", 5.0f, trace = stage(0.12f, 0.95f)) {
            moveTo(px(-11.0f), py(24.0f))
            lineTo(px(19.0f), py(-6.0f))
            cubicTo(px(36.0f), py(-23.0f), px(11.0f), py(-46.0f), px(-5.0f), py(-30.0f))
            lineTo(px(-34.0f), py(-1.0f))
            cubicTo(px(-53.0f), py(18.0f), px(-25.0f), py(47.0f), px(-7.0f), py(28.0f))
            lineTo(px(21.0f), py(0.0f))
            cubicTo(px(27.0f), py(-6.0f), px(18.0f), py(-15.0f), px(12.0f), py(-9.0f))
            lineTo(px(-14.0f), py(17.0f))
        }
    }

    private fun signalOff() {
        path("none", "accent", 4.0f) {
            moveTo(px(-52.0f), py(-15.0f))
            quadraticBezierTo(px(0.0f), py(-57.0f), px(52.0f), py(-15.0f))
        }
        path("none", "accent", 4.0f) {
            moveTo(px(-36.0f), py(2.0f))
            quadraticBezierTo(px(0.0f), py(-27.0f), px(36.0f), py(2.0f))
        }
        path("none", "accent", 4.0f) {
            moveTo(px(-19.0f), py(20.0f))
            quadraticBezierTo(px(0.0f), py(4.0f), px(19.0f), py(20.0f))
        }
        ellipse(-5.0f, 27.0f, 10.0f, 10.0f, "accent", "none", 2.0f)
        path("none", "paper", 10.0f, trace = stage(0.02f, 0.86f)) {
            moveTo(px(-39.0f), py(-40.0f))
            lineTo(px(39.0f), py(40.0f))
        }
        path("none", "warn", 4.5f, trace = stage(0.02f, 0.86f)) {
            moveTo(px(-39.0f), py(-40.0f))
            lineTo(px(39.0f), py(40.0f))
        }
    }

    private fun emptyRows() {
        ellipse(-61.0f, 39.0f, 122.0f, 8.0f, "shadow", "none", 2.0f)
        rect(-61.0f, -41.0f, 122.0f, 82.0f, 12.0f, "paper", "accent", 2.4f)
        rect(-52.0f, -32.0f, 104.0f, 13.0f, 5.0f, "soft", "none", 2.0f)
        faded(stage(0.12f, 0.46f)).ellipse(-49.0f, -11.0f, 8.0f, 8.0f, "none", "edge", 1.4f)
        faded(stage(0.195f, 0.535f)).rect(-34.0f, -9.0f, 64.0f, 4.0f, 2.0f, "edge", "none", 2.0f)
        faded(stage(0.27f, 0.61f)).ellipse(-49.0f, 5.0f, 8.0f, 8.0f, "none", "edge", 1.4f)
        faded(stage(0.345f, 0.685f)).rect(-34.0f, 7.0f, 64.0f, 4.0f, 2.0f, "edge", "none", 2.0f)
        faded(stage(0.42f, 0.76f)).ellipse(-49.0f, 21.0f, 8.0f, 8.0f, "none", "edge", 1.4f)
        faded(stage(0.495f, 0.835f)).rect(-34.0f, 23.0f, 64.0f, 4.0f, 2.0f, "edge", "none", 2.0f)
    }

    private fun fingerprint() {
        ellipse(-39.0f, -39.0f, 78.0f, 78.0f, "paper", "accent", 2.1f)
        path("none", "accent", 2.7f, trace = stage(0.06f, 1.0f)) {
            moveTo(px(-25.0f), py(4.0f))
            lineTo(px(-25.0f), py(-1.0f))
            cubicTo(px(-25.0f), py(-18.0f), px(-14.0f), py(-27.0f), px(0.0f), py(-27.0f))
            cubicTo(px(17.0f), py(-27.0f), px(27.0f), py(-13.0f), px(27.0f), py(4.0f))
            quadraticBezierTo(px(27.0f), py(17.0f), px(21.0f), py(26.0f))
        }
        path("none", "accent", 2.7f, trace = stage(0.17f, 1.0f)) {
            moveTo(px(-17.0f), py(21.0f))
            quadraticBezierTo(px(-13.0f), py(10.0f), px(-13.0f), py(-1.0f))
            cubicTo(px(-13.0f), py(-20.0f), px(15.0f), py(-21.0f), px(16.0f), py(-1.0f))
            quadraticBezierTo(px(18.0f), py(14.0f), px(10.0f), py(29.0f))
        }
        path("none", "accent", 2.7f, trace = stage(0.28f, 1.0f)) {
            moveTo(px(-5.0f), py(30.0f))
            quadraticBezierTo(px(2.0f), py(15.0f), px(2.0f), py(1.0f))
            quadraticBezierTo(px(2.0f), py(-6.0f), px(-2.0f), py(-6.0f))
        }
        path("none", "accent", 2.7f, trace = stage(0.39f, 1.0f)) {
            moveTo(px(-26.0f), py(14.0f))
            quadraticBezierTo(px(-26.0f), py(18.0f), px(-28.0f), py(23.0f))
        }
        path("none", "edge", 2.0f, trace = stage(0.5f, 1.0f)) {
            moveTo(px(-17.0f), py(-30.0f))
            quadraticBezierTo(px(0.0f), py(-39.0f), px(17.0f), py(-30.0f))
        }
    }

    private fun appTiles() {
        ellipse(-57.0f, 47.0f, 114.0f, 8.0f, "shadow", "none", 2.0f)
        rect(-56.0f, -47.0f, 112.0f, 94.0f, 12.0f, "paper", "accent", 2.3f)
        rect(-46.0f, -37.0f, 92.0f, 10.0f, 4.0f, "soft", "none", 2.0f)
        faded(stage(0.12f, 0.46f)).rect(-40.0f, -16.0f, 22.0f, 22.0f, 5.0f, "soft", "edge", 1.4f)
        faded(stage(0.195f, 0.535f)).rect(-40.0f, 14.0f, 22.0f, 22.0f, 5.0f, "soft", "edge", 1.4f)
        faded(stage(0.27f, 0.61f)).rect(-10.0f, -16.0f, 22.0f, 22.0f, 5.0f, "soft", "edge", 1.4f)
        faded(stage(0.345f, 0.685f)).rect(-10.0f, 14.0f, 22.0f, 22.0f, 5.0f, "soft", "edge", 1.4f)
        faded(stage(0.42f, 0.76f)).rect(20.0f, -16.0f, 22.0f, 22.0f, 5.0f, "soft", "edge", 1.4f)
        faded(stage(0.495f, 0.835f)).rect(20.0f, 14.0f, 22.0f, 22.0f, 5.0f, "soft", "edge", 1.4f)
        rect(-10.0f, -16.0f, 22.0f, 22.0f, 5.0f, "brand", "none", 2.0f)
        rect(20.0f, 14.0f, 22.0f, 22.0f, 5.0f, "brand", "none", 2.0f)
    }

    private fun bellSetting() {
        ellipse(-43.0f, 44.0f, 86.0f, 7.0f, "shadow", "none", 2.0f)
        path("brand", "accent", 2.1f) {
            moveTo(px(0.0f), py(-42.0f))
            cubicTo(px(-21.0f), py(-42.0f), px(-32.0f), py(-27.0f), px(-32.0f), py(-9.0f))
            lineTo(px(-32.0f), py(4.0f))
            quadraticBezierTo(px(-33.0f), py(18.0f), px(-45.0f), py(27.0f))
            lineTo(px(45.0f), py(27.0f))
            quadraticBezierTo(px(33.0f), py(18.0f), px(32.0f), py(4.0f))
            lineTo(px(32.0f), py(-9.0f))
            cubicTo(px(32.0f), py(-27.0f), px(21.0f), py(-42.0f), px(0.0f), py(-42.0f))
            close()
        }
        path("none", "white", 2.0f) {
            moveTo(px(-21.0f), py(-8.0f))
            quadraticBezierTo(px(-21.0f), py(-29.0f), px(-4.0f), py(-32.0f))
        }
        ellipse(-12.0f, 29.0f, 24.0f, 16.0f, "accent", "none", 2.0f)
        rect(-5.0f, -50.0f, 10.0f, 11.0f, 5.0f, "accent", "none", 2.0f)
    }

    private fun togglePanel() {
        rect(-42.0f, -36.0f, 84.0f, 72.0f, 11.0f, "paper", "accent", 2.1f)
        rect(-30.0f, -24.0f, 30.0f, 5.0f, 2.5f, "edge", "none", 2.0f)
        rect(9.0f, -29.0f, 22.0f, 14.0f, 7.0f, "brand", "none", 2.0f)
        ellipse(22f - 11f * (1f - stage(0.18f, 0.66f)), -27.0f, 10.0f, 10.0f, "white", "none", 2.0f)
        rect(-30.0f, 0.0f, 25.0f, 5.0f, 2.5f, "edge", "none", 2.0f)
        rect(9.0f, -5.0f, 22.0f, 14.0f, 7.0f, "soft", "edge", 1.3f)
        ellipse(11f + 11f * (1f - stage(0.38f, 0.95f)), -3.0f, 10.0f, 10.0f, "muted", "none", 2.0f)
        rect(-30.0f, 21.0f, 35.0f, 4.0f, 2.0f, "edge", "none", 2.0f)
    }
}
