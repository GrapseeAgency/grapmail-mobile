package com.grapsee.grapmail.ui.artwork

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.grapsee.grapmail.ui.theme.LocalPalette
import com.grapsee.grapmail.ui.theme.Palette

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
        Canvas(modifier.clearAndSetSemantics { }) {
            drawMeaningfulArtwork(name, palette)
        }
    }
}

/** Optional entrance is used by Inbox Zero; other scenes are intentionally still. */
internal fun DrawScope.drawMeaningfulArtwork(name: String, p: Palette, progress: Float = 1f) {
    val factor = minOf(size.width / 320f, size.height / 160f)
    if (factor <= 0f) return
    val entrance = progress.coerceIn(0f, 1f)
    ArtPainter(this, p, (size.width - 320f * factor) / 2f,
        (size.height - 160f * factor) / 2f + (1f - entrance) * 7f * factor,
        factor, entrance).scene(name)
}

private class ArtPainter(
    private val scope: DrawScope,
    private val palette: Palette,
    private val x: Float,
    private val y: Float,
    private val scale: Float,
    private val alpha: Float,
) {
    private fun px(v: Float) = x + v * scale
    private fun py(v: Float) = y + v * scale
    private fun point(a: Float, b: Float) = Offset(px(a), py(b))
    private fun at(a: Float, b: Float, s: Float) =
        ArtPainter(scope, palette, px(a), py(b), scale * s, alpha)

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

    private fun path(fill: String, edge: String, sw: Float, build: Path.() -> Unit) {
        val path = Path().apply(build)
        if (fill != "none") scope.drawPath(path, brush(fill))
        if (edge != "none") scope.drawPath(path, color(edge), style = outline(sw))
    }

    fun scene(name: String) {
        ellipse(46.0f, 13.0f, 228.0f, 134.0f, "halo", "none", 2.0f)
        ellipse(68.0f, 126.0f, 184.0f, 12.0f, "shadow", "none", 2.0f)
        // Older account screen IDs used ill_account_*; normalize explicitly.
        val sceneName = if (name.startsWith("ill_account_"))
            "account-" + name.removePrefix("ill_account_").replace('_', '-') else name
        when (sceneName) {
            "welcome", "hero" -> {
                at(144.0f, 78.0f, 1.1f).mail()
                at(218.0f, 84.0f, 0.67f).shield()
            }
            "step1_name" -> {
                at(152.0f, 79.0f, 1.15f).identity()
                at(231.0f, 46.0f, 0.76f).plus()
            }
            "verify" -> {
                at(138.0f, 80.0f, 1.08f).scan()
                at(218.0f, 79.0f, 0.66f).shield()
            }
            "created_a" -> {
                at(145.0f, 78.0f, 1.12f).mail()
                at(217.0f, 48.0f, 0.94f).done()
                at(91.0f, 33.0f, 0.75f).sparkle()
                at(236.0f, 113.0f, 0.55f).sparkle()
            }
            "created_b" -> {
                at(158.0f, 78.0f, 1.12f).mail()
                at(222.0f, 45.0f, 0.84f).done()
            }
            "account-2fa" -> {
                at(121.0f, 80.0f, 0.92f).phone()
                at(196.0f, 82.0f, 0.83f).codes()
            }
            "account-backup" -> {
                at(123.0f, 79.0f, 0.94f).backup()
                at(199.0f, 81.0f, 0.78f).codes()
            }
            "account-forgot" -> {
                at(120.0f, 78.0f, 1.08f).lock()
                at(207.0f, 78.0f, 0.96f).key()
            }
            "account-recovery-code" -> {
                at(115.0f, 82.0f, 0.84f).mail()
                at(195.0f, 78.0f, 0.91f).codes()
            }
            "account-new-password" -> {
                at(146.0f, 80.0f, 1.03f).password()
                at(226.0f, 48.0f, 0.64f).key()
            }
            "account-reset-ok" -> {
                at(150.0f, 82.0f, 1.03f).password()
                at(224.0f, 46.0f, 0.93f).done()
            }
            "account-pending" -> {
                at(141.0f, 81.0f, 1.12f).mail()
                at(218.0f, 47.0f, 0.92f).clock()
            }
            "account-find-address" -> {
                at(132.0f, 79.0f, 0.91f).identity()
                at(217.0f, 81.0f, 0.86f).magnify()
            }
            "account-address-found" -> {
                at(150.0f, 82.0f, 1.08f).identity()
                at(226.0f, 45.0f, 0.91f).done()
            }
            "account-phone", "ill_sec_phone" -> {
                at(127.0f, 79.0f, 0.99f).phone()
                at(202.0f, 81.0f, 0.79f).codes()
            }
            "account-phone-ok" -> {
                at(146.0f, 79.0f, 1.03f).phone()
                at(207.0f, 49.0f, 0.91f).done()
            }
            "ill_sec_recovery_email" -> {
                at(145.0f, 82.0f, 1.1f).mail()
                at(219.0f, 48.0f, 0.9f).plus()
            }
            "ill_sec_email_code" -> {
                at(115.0f, 83.0f, 0.84f).mail()
                at(197.0f, 79.0f, 0.94f).codes()
            }
            "ill_sec_hub" -> {
                at(160.0f, 79.0f, 1.06f).shield()
            }
            "ill_sec_hub_secure", "ill_sec_secure" -> {
                at(146.0f, 79.0f, 1.07f).shield()
                at(216.0f, 99.0f, 0.88f).done()
            }
            "ill_sec_2fa" -> {
                at(116.0f, 80.0f, 0.78f).shield()
                at(171.0f, 78.0f, 0.55f).arrow()
                at(215.0f, 80.0f, 0.82f).phone()
            }
            "ill_sec_2fa_on" -> {
                at(123.0f, 79.0f, 0.77f).shield()
                at(200.0f, 78.0f, 0.82f).phone()
                at(230.0f, 113.0f, 0.72f).done()
            }
            "ill_sec_2fa_off" -> {
                at(145.0f, 80.0f, 1.28f).openLock()
                at(218.0f, 82.0f, 0.91f).minus()
            }
            "ill_sec_2fa_off_confirm" -> {
                at(142.0f, 80.0f, 0.96f).shield()
                at(221.0f, 78.0f, 0.91f).minus()
            }
            "ill_sec_password" -> {
                at(150.0f, 81.0f, 1.04f).password()
                at(225.0f, 51.0f, 0.62f).lock()
            }
            "ill_sec_password_confirm" -> {
                at(147.0f, 82.0f, 1.02f).password()
                at(225.0f, 49.0f, 0.64f).key()
            }
            "ill_sec_password_ok", "ill_sec_password_updated" -> {
                at(149.0f, 82.0f, 1.04f).password()
                at(225.0f, 46.0f, 0.93f).done()
            }
            "ill_sec_password_after" -> {
                at(147.0f, 82.0f, 1.02f).password()
                at(225.0f, 46.0f, 0.9f).warning()
            }
            "ill_sec_backup_generate" -> {
                at(143.0f, 79.0f, 1.02f).backup()
                at(218.0f, 66.0f, 0.91f).plus()
            }
            "ill_sec_backup_saved" -> {
                at(145.0f, 79.0f, 1.04f).backup()
                at(215.0f, 65.0f, 0.91f).done()
            }
            "ill_sec_signout_all" -> {
                at(121.0f, 83.0f, 0.88f).device()
                at(168.0f, 95.0f, 0.68f).phone()
                at(225.0f, 77.0f, 0.85f).logout()
            }
            "ill_sec_signout_all_ok" -> {
                at(119.0f, 83.0f, 0.85f).device()
                at(169.0f, 96.0f, 0.66f).phone()
                at(219.0f, 77.0f, 0.72f).logout()
                at(242.0f, 43.0f, 0.66f).done()
            }
            "ill_sec_sessions" -> {
                at(131.0f, 81.0f, 0.99f).device()
                at(216.0f, 87.0f, 0.78f).phone()
            }
            "ill_sec_session_revoke" -> {
                at(117.0f, 82.0f, 0.83f).device()
                at(174.0f, 78.0f, 0.68f).broken()
                at(220.0f, 82.0f, 0.82f).phone()
            }
            "ill_sec_revoke_confirm" -> {
                at(117.0f, 82.0f, 0.83f).device()
                at(211.0f, 82.0f, 0.79f).phone()
                at(239.0f, 43.0f, 0.77f).warning()
            }
            "ill_sec_session_revoked", "ill_sec_revoked_suspicious" -> {
                at(117.0f, 82.0f, 0.82f).device()
                at(174.0f, 78.0f, 0.65f).broken()
                at(218.0f, 82.0f, 0.78f).phone()
                at(241.0f, 42.0f, 0.74f).done()
            }
            "ill_sec_session_alert", "ill_sec_alert" -> {
                at(126.0f, 82.0f, 0.91f).device()
                at(202.0f, 87.0f, 0.71f).phone()
                at(233.0f, 48.0f, 0.91f).warning()
            }
            "ill_sec_activity" -> {
                at(148.0f, 80.0f, 1.08f).timeline()
                at(221.0f, 54.0f, 0.76f).clock()
            }
            "inbox_zero" -> {
                at(149.0f, 86.0f, 1.07f).tray()
                at(232.0f, 48.0f, 1.03f).done()
                at(84.0f, 39.0f, 0.7f).sparkle()
                at(265.0f, 105.0f, 0.5f).sparkle()
            }
            "mail_empty_inbox", "mail_empty_generic" -> {
                at(160.0f, 85.0f, 1.06f).tray()
            }
            "mail_empty_starred" -> {
                at(139.0f, 91.0f, 0.78f).tray()
                at(211.0f, 54.0f, 0.96f).hollowStar()
            }
            "mail_empty_sent" -> {
                at(160.0f, 78.0f, 1.28f).planeRest()
            }
            "mail_empty_drafts" -> {
                at(143.0f, 79.0f, 1.06f).blankPage()
                at(207.0f, 92.0f, 0.86f).pencil()
            }
            "mail_empty_snoozed" -> {
                at(142.0f, 84.0f, 0.98f).mail()
                at(210.0f, 48.0f, 1.04f).clock()
            }
            "mail_empty_scheduled" -> {
                at(145.0f, 81.0f, 0.98f).calendarBlank()
                at(213.0f, 98.0f, 0.92f).clock()
            }
            "mail_empty_archive" -> {
                at(160.0f, 81.0f, 1.21f).archiveBox()
            }
            "mail_empty_spam" -> {
                at(136.0f, 90.0f, 0.8f).tray()
                at(211.0f, 63.0f, 0.67f).shield()
            }
            "mail_empty_trash" -> {
                at(160.0f, 80.0f, 1.12f).emptyBin()
            }
            "mail_empty_screener" -> {
                at(160.0f, 80.0f, 1.18f).gate()
            }
            "mail_empty_others" -> {
                at(176.0f, 59.0f, 0.75f).tray()
                at(147.0f, 91.0f, 0.96f).tray()
            }
            "mail_no_matches" -> {
                at(137.0f, 81.0f, 0.92f).emptyRows()
                at(210.0f, 83.0f, 0.82f).lensEmpty()
            }
            "mail_empty_contacts" -> {
                at(160.0f, 80.0f, 1.1f).blankContacts()
            }
            "mail_contacts_no_matches" -> {
                at(136.0f, 80.0f, 0.93f).blankContacts()
                at(207.0f, 82.0f, 0.73f).lensEmpty()
            }
            "mail_empty_labels" -> {
                at(160.0f, 73.0f, 1.14f).emptyTag()
            }
            "mail_empty_files" -> {
                at(143.0f, 80.0f, 1.04f).blankPage()
                at(211.0f, 80.0f, 0.86f).paperClip()
            }
            "mail_empty_subscriptions" -> {
                at(128.0f, 88.0f, 0.82f).mail()
                at(203.0f, 72.0f, 0.83f).emptyRows()
            }
            "mail_no_mailbox" -> {
                at(135.0f, 89.0f, 0.8f).tray()
                at(216.0f, 54.0f, 0.95f).broken()
            }
            "mail_load_error" -> {
                at(136.0f, 91.0f, 0.8f).tray()
                at(214.0f, 55.0f, 1.01f).warning()
            }
            "state_error" -> {
                at(136.0f, 81.0f, 0.95f).blankPage()
                at(212.0f, 58.0f, 1.05f).warning()
            }
            "state_offline" -> {
                at(160.0f, 81.0f, 1.3f).signalOff()
            }
            "ill_sec_passkeys" -> {
                at(132.0f, 81.0f, 0.99f).phone()
                at(194.0f, 64.0f, 0.92f).fingerprint()
                at(228.0f, 101.0f, 0.65f).key()
            }
            "ill_sec_authenticator" -> {
                at(128.0f, 80.0f, 1.0f).phone()
                at(199.0f, 75.0f, 0.83f).codes()
                at(224.0f, 108.0f, 0.54f).clock()
            }
            "ill_sec_authenticator_enabled" -> {
                at(126.0f, 80.0f, 0.95f).phone()
                at(197.0f, 75.0f, 0.83f).codes()
                at(233.0f, 106.0f, 0.75f).done()
            }
            "ill_sec_delete_account" -> {
                at(131.0f, 89.0f, 0.81f).tray()
                at(216.0f, 83.0f, 0.91f).emptyBin()
                at(242.0f, 43.0f, 0.73f).stop()
            }
            "ill_sec_app_passwords" -> {
                at(125.0f, 81.0f, 1.0f).appTiles()
                at(204.0f, 87.0f, 0.82f).password()
                at(224.0f, 47.0f, 0.56f).key()
            }
            "ill_sec_recovery_email_ok" -> {
                at(145.0f, 82.0f, 1.12f).mail()
                at(222.0f, 47.0f, 1.03f).done()
            }
            "account-recovery-sms" -> {
                at(127.0f, 81.0f, 0.97f).phone()
                at(204.0f, 81.0f, 0.85f).codes()
            }
            "account-reset-link" -> {
                at(143.0f, 81.0f, 1.04f).mail()
                at(215.0f, 58.0f, 0.76f).key()
            }
            "account-recovery-pending" -> {
                at(145.0f, 81.0f, 0.96f).identity()
                at(220.0f, 56.0f, 0.94f).clock()
            }
            "ill_sec_trusted_devices" -> {
                at(127.0f, 82.0f, 0.9f).device()
                at(199.0f, 88.0f, 0.78f).phone()
                at(235.0f, 48.0f, 0.66f).key()
            }
            "ill_sec_notifications" -> {
                at(142.0f, 80.0f, 1.05f).bellSetting()
                at(217.0f, 82.0f, 0.77f).togglePanel()
            }
            "ill_sec_codes_ready" -> {
                at(136.0f, 80.0f, 1.04f).backup()
                at(218.0f, 75.0f, 0.85f).key()
            }
            "ill_sec_secure_review" -> {
                at(132.0f, 80.0f, 0.94f).shield()
                at(211.0f, 80.0f, 0.74f).timeline()
            }
            "ill_sec_activity_empty" -> {
                at(146.0f, 81.0f, 1.02f).emptyRows()
                at(222.0f, 51.0f, 0.76f).clock()
            }
            "ill_sec_load_error" -> {
                at(139.0f, 81.0f, 0.92f).timeline()
                at(215.0f, 54.0f, 0.91f).warning()
            }
            "ill_sec_recovery_options" -> {
                at(128.0f, 78.0f, 1.0f).key()
                at(200.0f, 83.0f, 0.8f).mail()
                at(231.0f, 96.0f, 0.52f).phone()
            }
            "ill_sec_device_proof" -> {
                at(140.0f, 80.0f, 1.05f).phone()
                at(214.0f, 76.0f, 1.02f).fingerprint()
            }
            // Unknown or future names must not falsely depict a successful
            // verification, recovery, or security operation.
            else -> at(160f, 80f, 1.0f).mail()
        }
    }

    private fun mail() {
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
            lineTo(px(7.0f), py(7.0f))
            quadraticBezierTo(px(0.0f), py(12.0f), px(-7.0f), py(7.0f))
            close()
        }
        path("none", "white", 1.6f) {
            moveTo(px(-40.0f), py(-25.0f))
            lineTo(px(-7.0f), py(0.0f))
            quadraticBezierTo(px(0.0f), py(5.0f), px(7.0f), py(0.0f))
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
        rect(-2.0f, 0.0f, 40.0f, 4.0f, 2.0f, "muted", "none", 2.0f)
        rect(-2.0f, 11.0f, 29.0f, 4.0f, 2.0f, "muted", "none", 2.0f)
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
    }

    private fun lock() {
        path("none", "accent", 5.0f) {
            moveTo(px(-18.0f), py(-3.0f))
            lineTo(px(-18.0f), py(-16.0f))
            cubicTo(px(-18.0f), py(-40.0f), px(18.0f), py(-40.0f), px(18.0f), py(-16.0f))
            lineTo(px(18.0f), py(-3.0f))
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
            lineTo(px(18.0f), py(-13.0f))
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
        path("none", "white", 1.7f) {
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
        ellipse(-46.5f, 6.5f, 7.0f, 7.0f, "accent", "none", 2.0f)
        ellipse(-30.5f, 6.5f, 7.0f, 7.0f, "accent", "none", 2.0f)
        ellipse(-14.5f, 6.5f, 7.0f, 7.0f, "accent", "none", 2.0f)
        ellipse(1.5f, 6.5f, 7.0f, 7.0f, "accent", "none", 2.0f)
        ellipse(17.5f, 6.5f, 7.0f, 7.0f, "accent", "none", 2.0f)
        ellipse(33.5f, 6.5f, 7.0f, 7.0f, "accent", "none", 2.0f)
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
        ellipse(-47.1f, 7.4f, 5.2f, 5.2f, "accent", "none", 2.0f)
        rect(-34.0f, 1.0f, 15.0f, 18.0f, 4.0f, "soft", "edge", 1.2f)
        ellipse(-29.1f, 7.4f, 5.2f, 5.2f, "accent", "none", 2.0f)
        rect(-16.0f, 1.0f, 15.0f, 18.0f, 4.0f, "soft", "edge", 1.2f)
        ellipse(-11.1f, 7.4f, 5.2f, 5.2f, "accent", "none", 2.0f)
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
        rect(-43.0f, -43.0f, 86.0f, 94.0f, 9.0f, "soft", "edge", 1.8f)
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
        rect(-27.0f, -18.0f, 24.0f, 4.0f, 2.0f, "muted", "none", 2.0f)
        rect(3.0f, -18.0f, 24.0f, 4.0f, 2.0f, "muted", "none", 2.0f)
        rect(-27.0f, 0.0f, 24.0f, 4.0f, 2.0f, "muted", "none", 2.0f)
        rect(3.0f, 0.0f, 24.0f, 4.0f, 2.0f, "muted", "none", 2.0f)
        rect(-27.0f, 18.0f, 24.0f, 4.0f, 2.0f, "muted", "none", 2.0f)
        rect(3.0f, 18.0f, 24.0f, 4.0f, 2.0f, "muted", "none", 2.0f)
        rect(-27.0f, 35.0f, 24.0f, 4.0f, 2.0f, "muted", "none", 2.0f)
        rect(3.0f, 35.0f, 24.0f, 4.0f, 2.0f, "muted", "none", 2.0f)
    }

    private fun phone() {
        ellipse(-34.0f, 53.0f, 68.0f, 7.0f, "shadow", "none", 2.0f)
        rect(-35.0f, -55.0f, 70.0f, 112.0f, 12.0f, "brand", "accent", 2.0f)
        rect(-29.0f, -47.0f, 58.0f, 94.0f, 8.0f, "paper", "none", 2.0f)
        rect(-11.0f, -51.0f, 22.0f, 3.0f, 1.5f, "white", "none", 2.0f)
        rect(-10.0f, 50.0f, 20.0f, 3.0f, 1.5f, "white", "none", 2.0f)
        rect(-22.0f, -34.0f, 44.0f, 9.0f, 4.0f, "soft", "none", 2.0f)
        rect(-22.0f, -17.0f, 44.0f, 40.0f, 6.0f, "soft", "edge", 1.2f)
        ellipse(-17.8f, -0.7999999999999998f, 7.6f, 7.6f, "accent", "none", 2.0f)
        ellipse(-3.8f, -0.7999999999999998f, 7.6f, 7.6f, "accent", "none", 2.0f)
        ellipse(10.2f, -0.7999999999999998f, 7.6f, 7.6f, "accent", "none", 2.0f)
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
        path("none", "accent", 3.0f) {
            moveTo(px(0.0f), py(-12.0f))
            lineTo(px(0.0f), py(1.0f))
            lineTo(px(10.0f), py(7.0f))
        }
        ellipse(-2.5f, -2.5f, 5.0f, 5.0f, "accent", "none", 2.0f)
    }

    private fun arrow() {
        path("none", "accent", 4.0f) {
            moveTo(px(-22.0f), py(0.0f))
            lineTo(px(20.0f), py(0.0f))
        }
        path("none", "accent", 4.0f) {
            moveTo(px(11.0f), py(-10.0f))
            lineTo(px(22.0f), py(0.0f))
            lineTo(px(11.0f), py(10.0f))
        }
    }

    private fun broken() {
        path("none", "accent", 4.0f) {
            moveTo(px(-20.0f), py(5.0f))
            lineTo(px(-28.0f), py(-3.0f))
            quadraticBezierTo(px(-36.0f), py(-11.0f), px(-28.0f), py(-19.0f))
            quadraticBezierTo(px(-20.0f), py(-27.0f), px(-12.0f), py(-19.0f))
            lineTo(px(-5.0f), py(-12.0f))
        }
        path("none", "accent", 4.0f) {
            moveTo(px(20.0f), py(-5.0f))
            lineTo(px(28.0f), py(3.0f))
            quadraticBezierTo(px(36.0f), py(11.0f), px(28.0f), py(19.0f))
            quadraticBezierTo(px(20.0f), py(27.0f), px(12.0f), py(19.0f))
            lineTo(px(5.0f), py(12.0f))
        }
        path("none", "warn", 3.5f) {
            moveTo(px(-7.0f), py(5.0f))
            lineTo(px(7.0f), py(-5.0f))
        }
    }

    private fun logout() {
        rect(-29.0f, -32.0f, 44.0f, 64.0f, 8.0f, "paper", "accent", 2.5f)
        path("none", "accent", 3.7f) {
            moveTo(px(-7.0f), py(0.0f))
            lineTo(px(32.0f), py(0.0f))
        }
        path("none", "accent", 3.7f) {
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
        rect(-26.0f, -7.0f, 32.0f, 3.0f, 1.5f, "muted", "none", 2.0f)
        ellipse(-43.0f, 5.0f, 10.0f, 10.0f, "accent", "none", 2.0f)
        rect(-26.0f, 5.0f, 47.0f, 4.0f, 2.0f, "accent", "none", 2.0f)
        rect(-26.0f, 12.0f, 35.0f, 3.0f, 1.5f, "muted", "none", 2.0f)
        ellipse(-43.0f, 24.0f, 10.0f, 10.0f, "accent", "none", 2.0f)
        rect(-26.0f, 24.0f, 40.0f, 4.0f, 2.0f, "accent", "none", 2.0f)
        rect(-26.0f, 31.0f, 38.0f, 3.0f, 1.5f, "muted", "none", 2.0f)
    }

    private fun done() {
        ellipse(-24.0f, -22.0f, 48.0f, 48.0f, "shadow", "none", 2.0f)
        ellipse(-24.0f, -24.0f, 48.0f, 48.0f, "paper", "none", 2.0f)
        ellipse(-20.0f, -20.0f, 40.0f, 40.0f, "goodBg", "good", 1.8f)
        path("none", "good", 4.6f) {
            moveTo(px(-9.0f), py(0.0f))
            lineTo(px(-2.0f), py(7.0f))
            lineTo(px(10.0f), py(-8.0f))
        }
    }

    private fun warning() {
        ellipse(-24.0f, -22.0f, 48.0f, 48.0f, "shadow", "none", 2.0f)
        ellipse(-24.0f, -24.0f, 48.0f, 48.0f, "paper", "none", 2.0f)
        ellipse(-20.0f, -20.0f, 40.0f, 40.0f, "warnBg", "warn", 1.8f)
        path("none", "warn", 4.0f) {
            moveTo(px(0.0f), py(-10.0f))
            lineTo(px(0.0f), py(3.0f))
        }
        ellipse(-2.4f, 7.6f, 4.8f, 4.8f, "warn", "none", 2.0f)
    }

    private fun minus() {
        ellipse(-24.0f, -22.0f, 48.0f, 48.0f, "shadow", "none", 2.0f)
        ellipse(-24.0f, -24.0f, 48.0f, 48.0f, "paper", "none", 2.0f)
        ellipse(-20.0f, -20.0f, 40.0f, 40.0f, "warnBg", "warn", 1.8f)
        path("none", "warn", 4.0f) {
            moveTo(px(-10.0f), py(0.0f))
            lineTo(px(10.0f), py(0.0f))
        }
    }

    private fun plus() {
        ellipse(-24.0f, -22.0f, 48.0f, 48.0f, "shadow", "none", 2.0f)
        ellipse(-24.0f, -24.0f, 48.0f, 48.0f, "paper", "none", 2.0f)
        ellipse(-20.0f, -20.0f, 40.0f, 40.0f, "soft", "accent", 1.8f)
        path("none", "accent", 3.5f) {
            moveTo(px(-9.0f), py(0.0f))
            lineTo(px(9.0f), py(0.0f))
        }
        path("none", "accent", 3.5f) {
            moveTo(px(0.0f), py(-9.0f))
            lineTo(px(0.0f), py(9.0f))
        }
    }

    private fun stop() {
        ellipse(-24.0f, -22.0f, 48.0f, 48.0f, "shadow", "none", 2.0f)
        ellipse(-24.0f, -24.0f, 48.0f, 48.0f, "paper", "none", 2.0f)
        ellipse(-20.0f, -20.0f, 40.0f, 40.0f, "badBg", "bad", 1.8f)
        path("none", "bad", 4.0f) {
            moveTo(px(-8.0f), py(-8.0f))
            lineTo(px(8.0f), py(8.0f))
        }
        path("none", "bad", 4.0f) {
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
        path("none", "white", 2.0f) {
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
        rect(-28.0f, -22.0f, 28.0f, 4.0f, 2.0f, "muted", "none", 2.0f)
        rect(-28.0f, -9.0f, 50.0f, 3.0f, 1.5f, "edge", "none", 2.0f)
        rect(-28.0f, 3.0f, 43.0f, 3.0f, 1.5f, "edge", "none", 2.0f)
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
        rect(-43.0f, -7.0f, 14.0f, 14.0f, 4.0f, "soft", "edge", 1.1f)
        rect(-43.0f, 15.0f, 14.0f, 14.0f, 4.0f, "soft", "edge", 1.1f)
        rect(-19.0f, -7.0f, 14.0f, 14.0f, 4.0f, "soft", "edge", 1.1f)
        rect(-19.0f, 15.0f, 14.0f, 14.0f, 4.0f, "soft", "edge", 1.1f)
        rect(5.0f, -7.0f, 14.0f, 14.0f, 4.0f, "soft", "edge", 1.1f)
        rect(5.0f, 15.0f, 14.0f, 14.0f, 4.0f, "soft", "edge", 1.1f)
        rect(29.0f, -7.0f, 14.0f, 14.0f, 4.0f, "soft", "edge", 1.1f)
        rect(29.0f, 15.0f, 14.0f, 14.0f, 4.0f, "soft", "edge", 1.1f)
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
        rect(-45.0f, -48.0f, 90.0f, 8.0f, 4.0f, "soft", "accent", 2.0f)
        rect(-13.0f, -55.0f, 26.0f, 8.0f, 4.0f, "brand", "accent", 1.4f)
    }

    private fun gate() {
        ellipse(-63.0f, 47.0f, 126.0f, 8.0f, "shadow", "none", 2.0f)
        rect(-57.0f, -39.0f, 14.0f, 85.0f, 5.0f, "brand", "none", 2.0f)
        rect(43.0f, -39.0f, 14.0f, 85.0f, 5.0f, "brand", "none", 2.0f)
        rect(-57.0f, -39.0f, 114.0f, 12.0f, 5.0f, "brand", "none", 2.0f)
        rect(-43.0f, -18.0f, 28.0f, 46.0f, 6.0f, "soft", "accent", 1.8f)
        rect(15.0f, -18.0f, 28.0f, 46.0f, 6.0f, "soft", "accent", 1.8f)
        path("none", "edge", 2.4f) {
            moveTo(px(-10.0f), py(36.0f))
            lineTo(px(10.0f), py(36.0f))
        }
        path("none", "edge", 2.4f) {
            moveTo(px(-6.0f), py(43.0f))
            lineTo(px(6.0f), py(43.0f))
        }
        path("none", "accent", 2.0f) {
            moveTo(px(-34.0f), py(3.0f))
            lineTo(px(-24.0f), py(3.0f))
        }
        path("none", "accent", 2.0f) {
            moveTo(px(24.0f), py(3.0f))
            lineTo(px(34.0f), py(3.0f))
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
        ellipse(-16.0f, -34.0f, 52.0f, 52.0f, "soft", "edge", 1.8f)
        ellipse(1.0f, -25.0f, 18.0f, 18.0f, "none", "accent", 2.3f)
        path("none", "accent", 2.3f) {
            moveTo(px(-7.0f), py(7.0f))
            cubicTo(px(-7.0f), py(-5.0f), px(27.0f), py(-5.0f), px(27.0f), py(7.0f))
        }
        rect(-12.0f, 27.0f, 44.0f, 4.0f, 2.0f, "edge", "none", 2.0f)
        rect(-3.0f, 36.0f, 26.0f, 3.0f, 1.5f, "edge", "none", 2.0f)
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
        path("none", "accent", 5.0f) {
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
        path("none", "paper", 10.0f) {
            moveTo(px(-39.0f), py(-40.0f))
            lineTo(px(39.0f), py(40.0f))
        }
        path("none", "warn", 4.5f) {
            moveTo(px(-39.0f), py(-40.0f))
            lineTo(px(39.0f), py(40.0f))
        }
    }

    private fun emptyRows() {
        ellipse(-61.0f, 39.0f, 122.0f, 8.0f, "shadow", "none", 2.0f)
        rect(-61.0f, -41.0f, 122.0f, 82.0f, 12.0f, "paper", "accent", 2.4f)
        rect(-52.0f, -32.0f, 104.0f, 13.0f, 5.0f, "soft", "none", 2.0f)
        ellipse(-49.0f, -11.0f, 8.0f, 8.0f, "none", "edge", 1.4f)
        rect(-34.0f, -9.0f, 64.0f, 4.0f, 2.0f, "edge", "none", 2.0f)
        ellipse(-49.0f, 5.0f, 8.0f, 8.0f, "none", "edge", 1.4f)
        rect(-34.0f, 7.0f, 64.0f, 4.0f, 2.0f, "edge", "none", 2.0f)
        ellipse(-49.0f, 21.0f, 8.0f, 8.0f, "none", "edge", 1.4f)
        rect(-34.0f, 23.0f, 64.0f, 4.0f, 2.0f, "edge", "none", 2.0f)
    }

    private fun fingerprint() {
        ellipse(-39.0f, -39.0f, 78.0f, 78.0f, "paper", "accent", 2.1f)
        path("none", "accent", 2.7f) {
            moveTo(px(-25.0f), py(4.0f))
            lineTo(px(-25.0f), py(-1.0f))
            cubicTo(px(-25.0f), py(-18.0f), px(-14.0f), py(-27.0f), px(0.0f), py(-27.0f))
            cubicTo(px(17.0f), py(-27.0f), px(27.0f), py(-13.0f), px(27.0f), py(4.0f))
            quadraticBezierTo(px(27.0f), py(17.0f), px(21.0f), py(26.0f))
        }
        path("none", "accent", 2.7f) {
            moveTo(px(-17.0f), py(21.0f))
            quadraticBezierTo(px(-13.0f), py(10.0f), px(-13.0f), py(-1.0f))
            cubicTo(px(-13.0f), py(-20.0f), px(15.0f), py(-21.0f), px(16.0f), py(-1.0f))
            quadraticBezierTo(px(18.0f), py(14.0f), px(10.0f), py(29.0f))
        }
        path("none", "accent", 2.7f) {
            moveTo(px(-5.0f), py(30.0f))
            quadraticBezierTo(px(2.0f), py(15.0f), px(2.0f), py(1.0f))
            quadraticBezierTo(px(2.0f), py(-6.0f), px(-2.0f), py(-6.0f))
        }
        path("none", "accent", 2.7f) {
            moveTo(px(-26.0f), py(14.0f))
            quadraticBezierTo(px(-26.0f), py(18.0f), px(-28.0f), py(23.0f))
        }
        path("none", "edge", 2.0f) {
            moveTo(px(-17.0f), py(-30.0f))
            quadraticBezierTo(px(0.0f), py(-39.0f), px(17.0f), py(-30.0f))
        }
    }

    private fun appTiles() {
        ellipse(-57.0f, 47.0f, 114.0f, 8.0f, "shadow", "none", 2.0f)
        rect(-56.0f, -47.0f, 112.0f, 94.0f, 12.0f, "paper", "accent", 2.3f)
        rect(-46.0f, -37.0f, 92.0f, 10.0f, 4.0f, "soft", "none", 2.0f)
        rect(-40.0f, -16.0f, 22.0f, 22.0f, 5.0f, "soft", "edge", 1.4f)
        rect(-40.0f, 14.0f, 22.0f, 22.0f, 5.0f, "soft", "edge", 1.4f)
        rect(-10.0f, -16.0f, 22.0f, 22.0f, 5.0f, "soft", "edge", 1.4f)
        rect(-10.0f, 14.0f, 22.0f, 22.0f, 5.0f, "soft", "edge", 1.4f)
        rect(20.0f, -16.0f, 22.0f, 22.0f, 5.0f, "soft", "edge", 1.4f)
        rect(20.0f, 14.0f, 22.0f, 22.0f, 5.0f, "soft", "edge", 1.4f)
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
        ellipse(22.0f, -27.0f, 10.0f, 10.0f, "white", "none", 2.0f)
        rect(-30.0f, 0.0f, 25.0f, 5.0f, 2.5f, "edge", "none", 2.0f)
        rect(9.0f, -5.0f, 22.0f, 14.0f, 7.0f, "soft", "edge", 1.3f)
        ellipse(11.0f, -3.0f, 10.0f, 10.0f, "muted", "none", 2.0f)
        rect(-30.0f, 21.0f, 35.0f, 4.0f, 2.0f, "edge", "none", 2.0f)
    }
}
