import SwiftUI

/// Code-drawn artwork, the iOS half of the same system as Android's
/// `ui/artwork/Artwork.kt`.
///
/// The account and security flows shipped ~42 `ill_*.imageset` PNG folders
/// cropped out of reference designs — including a landscape photograph
/// behind the puzzle slider. The project's own convention is vector shapes
/// drawn in code with programmatic motion; this file is that convention.
///
/// Scene names match Android's dispatch string for string, and the drawing
/// coordinates are fractions of the canvas, so one `Art("welcome")` is
/// correct at 150pt and 460pt and sharp on every display density.
enum Art {
    /// How long the entrance animation runs before the scene holds. Matches
    /// Android's `artSettleSeconds`; the reference SVG cycles are 2-4s, so
    /// this covers a full arrival of every element.
    static let settleSeconds: Double = 3.2
    static let narrativeSeconds: Double = 1.6

    /// A scene at a fixed width, 2:1 like the artwork it replaces.
    /// Unknown names fall back to the welcome scene, the same default
    /// `illRes` had.
    static func view(_ name: String, width: CGFloat) -> some View {
        ArtScene(name: name)
            .frame(width: width, height: width / 2)
            .accessibilityHidden(true)
    }

    /// A scene that takes whatever width the layout offers and keeps the
    /// 2:1 field — the shape the old `Image(…).resizable()
    /// .aspectRatio(.fit)` call sites had, without the raster.
    ///
    /// The height cap is the safety half: at 2:1 an uncapped fill on a wide
    /// or short screen grows tall enough to push the screen's own action
    /// below the fold, which is exactly how Android's compact walk broke
    /// (the skip button moved onto the puzzle slider, verification never
    /// ended, and every frame after it failed). 200pt is what the current
    /// device already renders, so this only bites on screens where the
    /// uncapped version would have been a regression.
    static func fill(_ name: String) -> some View {
        ArtScene(name: name)
            .aspectRatio(2, contentMode: .fit)
            .frame(maxWidth: .infinity)
            .frame(maxHeight: 200)
            .accessibilityHidden(true)
    }

    /// A scene at an exact size, for the one place that is not a 2:1 field:
    /// the puzzle slider's strip, which is wider than tall and clips.
    static func sized(_ name: String, width: CGFloat, height: CGFloat) -> some View {
        ArtScene(name: name)
            .frame(width: width, height: height)
            .clipped()
            .accessibilityHidden(true)
    }
}

private struct ArtScene: View {
    let name: String
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var start: Date?
    @State private var settled = false

    private var duration: Double { name == "puzzle" ? Art.settleSeconds : Art.narrativeSeconds }

    var body: some View {
        TimelineView(.animation(minimumInterval: name == "puzzle" ? 1.0 / 12.0 : 1.0 / 30.0,
                                paused: settled || reduceMotion)) { timeline in
            Canvas { ctx, size in
                let elapsed = reduceMotion || settled ? duration :
                    min(duration, max(0, timeline.date.timeIntervalSince(start ?? timeline.date)))
                if name == "puzzle" {
                    ArtDraw.puzzleScene(ctx, size, .current, elapsed)
                } else {
                    MeaningfulArt.draw(name, ctx, size, progress: CGFloat(elapsed / duration))
                }
            }
        }
        // A cancelled/replaced scene cannot stop the next scene's clock.
        .task(id: name) {
            start = Date()
            settled = reduceMotion
            guard !reduceMotion else { return }
            do {
                try await Task.sleep(nanoseconds: UInt64((duration + 0.05) * 1_000_000_000))
            } catch { return }
            settled = true
        }
        .onChange(of: reduceMotion) { reduced in
            if reduced { settled = true }
        }
    }
}

private struct ArtPalette {
    let infoFill: Color
    let solid: Color
    let softFill: Color
    let bottom: Color
    static var current: ArtPalette {
        ArtPalette(infoFill: GM.infoFill, solid: GM.primarySolid,
                   softFill: GM.softFill, bottom: GM.primaryBottom)
    }
}

private enum ArtDraw {
    static func floatY(_ t: Double, _ amp: Double, _ period: Double = 3.2, _ phase: Double = 0) -> Double {
        amp * sin(2 * .pi * ((t + phase) / period))
    }

    static func puzzleScene(_ ctx: GraphicsContext, _ size: CGSize, _ pal: ArtPalette, _ t: Double) {
        let w = size.width, h = size.height
        ctx.fill(Path(CGRect(origin: .zero, size: size)), with: .color(pal.infoFill))
        var far = Path()
        far.move(to: CGPoint(x: 0, y: h * 0.62))
        let peaks: [(CGFloat, CGFloat)] = [(0.12, 0.34), (0.24, 0.55), (0.38, 0.22), (0.52, 0.58),
                                           (0.66, 0.30), (0.80, 0.56), (0.92, 0.38), (1.0, 0.60)]
        for p in peaks { far.addLine(to: CGPoint(x: w * p.0, y: h * p.1)) }
        far.addLine(to: CGPoint(x: w, y: h * 0.66))
        far.addLine(to: CGPoint(x: 0, y: h * 0.66))
        far.closeSubpath()
        ctx.fill(far, with: .color(pal.solid.opacity(0.55)))
        var snow = Path()
        snow.move(to: CGPoint(x: w * 0.38, y: h * 0.22))
        snow.addLine(to: CGPoint(x: w * 0.42, y: h * 0.32))
        snow.addLine(to: CGPoint(x: w * 0.38, y: h * 0.30))
        snow.addLine(to: CGPoint(x: w * 0.34, y: h * 0.32))
        snow.closeSubpath()
        ctx.fill(snow, with: .color(.white.opacity(0.85)))
        ctx.fill(Path(CGRect(x: 0, y: h * 0.66, width: w, height: h * 0.34)),
                 with: .color(pal.softFill))
        let ripple = floatY(t, 0.004 * Double(h), 2.8)
        for i in 0..<3 {
            let y = h * (0.74 + CGFloat(i) * 0.08) + CGFloat(ripple)
            ctx.stroke(Path { $0.move(to: CGPoint(x: w * 0.1, y: y))
                              $0.addLine(to: CGPoint(x: w * 0.9, y: y)) },
                       with: .color(pal.bottom.opacity(0.25)), lineWidth: h * 0.008)
        }
    }

}

// MARK: - Semantic native artwork

/// Matches Android Artwork.kt: one uniformly fitted 320 x 160 design field.
/// No words, user data, raster images, or network dependencies.
enum MeaningfulArt {
    static func draw(_ name: String, _ ctx: GraphicsContext, _ size: CGSize,
                     progress: CGFloat = 1, clearing: Bool = false) {
        let factor = min(size.width / 320, size.height / 160)
        guard factor > 0 else { return }
        ArtPainter(ctx: ctx, x: (size.width - 320 * factor) / 2,
                   y: (size.height - 160 * factor) / 2, scale: factor,
                   phase: min(1, max(0, progress)), clearing: clearing).scene(name)
    }
}

private func artRange(_ t: CGFloat, _ start: CGFloat, _ end: CGFloat) -> CGFloat {
    min(1, max(0, (t - start) / (end - start)))
}
private func artEase(_ t: CGFloat) -> CGFloat { t * t * (3 - 2 * t) }
private func artStage(_ t: CGFloat, _ start: CGFloat, _ end: CGFloat) -> CGFloat {
    artEase(artRange(t, start, end))
}

private enum ArtCue {
    case base, slide, search, turn, glide, confirm, caution, spark
    case split, separate, lift, trace, swing, stack, transfer, attach
}

private struct ArtPainter {
    let ctx: GraphicsContext
    let x: CGFloat
    let y: CGFloat
    let scale: CGFloat
    let phase: CGFloat
    let clearing: Bool

    private func pt(_ a: CGFloat, _ b: CGFloat) -> CGPoint {
        CGPoint(x: x + a * scale, y: y + b * scale)
    }
    private func at(_ a: CGFloat, _ b: CGFloat, _ s: CGFloat) -> ArtPainter {
        let p = pt(a, b)
        return ArtPainter(ctx: ctx, x: p.x, y: p.y, scale: scale * s,
                          phase: phase, clearing: clearing)
    }

    private func stage(_ start: CGFloat, _ end: CGFloat) -> CGFloat {
        artStage(phase, start, end)
    }

    // Keep action tracks and their settled coordinates identical to Android.
    private func actor(_ a: CGFloat, _ b: CGFloat, _ s: CGFloat,
                       _ start: CGFloat, _ end: CGFloat, _ cue: ArtCue,
                       _ draw: (ArtPainter) -> Void) {
        let t = artRange(phase, start, end)
        guard t > 0 else { return }
        if t >= 1 {
            let p = pt(a, b)
            draw(ArtPainter(ctx: ctx, x: p.x, y: p.y, scale: scale * s,
                            phase: 1, clearing: clearing))
            return
        }
        let rest = 1 - artEase(t)
        let arc = sin(t * .pi)
        let direction: CGFloat = a >= 160 ? 1 : -1
        var dx: CGFloat = 0, dy: CGFloat = 0, zoom: CGFloat = 1, angle: CGFloat = 0
        switch cue {
        case .base: dy = 11 * rest; zoom = 1 - 0.06 * rest
        case .slide: dx = direction * 24 * rest; dy = 6 * rest
        case .search: dx = -43 * arc + 12 * rest; dy = -7 * arc; angle = -9 * arc
        case .turn: dx = 25 * rest; dy = -13 * rest; angle = -26 * rest + 9 * arc
        case .glide: dx = -39 * rest; dy = 15 * rest - 8 * arc; angle = -16 * rest
        case .confirm: zoom = 0.70 + 0.30 * (1 - rest) + 0.045 * arc; dy = 4 * rest
        case .caution: zoom = 0.84 + 0.16 * (1 - rest); dy = -5 * rest
        case .spark: zoom = 0.18 + 0.82 * (1 - rest); angle = -30 * rest
        case .split: zoom = 0.90 + 0.10 * (1 - rest)
        case .separate: dx = -direction * 20 * rest; dy = 3 * rest
        case .lift: dy = 8 * rest; zoom = 0.94 + 0.06 * (1 - rest)
        case .trace: zoom = 0.96 + 0.04 * (1 - rest)
        case .swing: angle = -15 * rest + 8 * arc; dy = -6 * rest
        case .stack: dy = -18 * rest; zoom = 0.94 + 0.06 * (1 - rest)
        case .transfer: dx = -19 * rest
        case .attach: dx = 24 * rest; dy = -18 * rest; angle = 20 * rest
        }
        let p = pt(a + dx, b + dy)
        var layer = ctx
        layer.opacity *= Double(artStage(t, 0, 0.28))
        layer.translateBy(x: p.x, y: p.y)
        layer.rotate(by: .degrees(Double(angle)))
        draw(ArtPainter(ctx: layer, x: 0, y: 0, scale: scale * s * zoom,
                        phase: t, clearing: clearing))
    }

    private func faded(_ opacity: CGFloat) -> ArtPainter {
        var layer = ctx
        layer.opacity *= Double(min(1, max(0, opacity)))
        return ArtPainter(ctx: layer, x: x, y: y, scale: scale, phase: phase, clearing: clearing)
    }

    private func maskedDot(_ cx: CGFloat, _ cy: CGFloat, _ radius: CGFloat,
                           _ start: CGFloat, _ end: CGFloat) {
        let p = stage(start, end)
        guard p > 0 else { return }
        let r = radius * (0.55 + 0.45 * p)
        faded(p).ellipse(cx - r, cy - r, r * 2, r * 2, "accent", "none", 2)
    }

    private func clearedMailTrail() {
        guard clearing, phase > 0.08, phase < 0.66 else { return }
        let t = artRange(phase, 0.08, 0.66)
        let opacity = stage(0.08, 0.18) * (1 - stage(0.46, 0.66))
        let p = pt(145 + 137 * t * t, 70 - 48 * t - 9 * sin(t * .pi))
        var layer = ctx
        layer.opacity *= Double(opacity)
        layer.translateBy(x: p.x, y: p.y)
        layer.rotate(by: .degrees(Double(-19 + 9 * t)))
        ArtPainter(ctx: layer, x: 0, y: 0, scale: scale * (0.29 - 0.10 * t),
                   phase: 1, clearing: false).planeRest()
    }

    private func color(_ tone: String) -> Color {
        switch tone {
        case "accent": return GM.primarySolid
        case "paper": return GM.card
        case "soft": return GM.infoFill
        case "edge": return GM.primarySolid.opacity(0.36)
        case "muted": return GM.textSecondary.opacity(0.60)
        case "white": return .white
        case "whiteLow": return .white.opacity(0.55)
        case "good": return GM.successInk
        case "goodBg": return GM.successChipBg
        case "warn": return GM.warnInk
        case "warnBg": return GM.warnChipBg
        case "bad": return GM.error
        case "badBg": return GM.errorContainer
        case "halo": return GM.infoFill.opacity(0.46)
        case "shadow": return GM.textPrimary.opacity(0.075)
        default: return .clear
        }
    }
    private func brush(_ tone: String) -> GraphicsContext.Shading {
        if tone == "brand" {
            return .linearGradient(Gradient(colors: [GM.primaryTop, GM.primaryBottom]),
                                   startPoint: pt(-55, -55), endPoint: pt(55, 55))
        }
        return .color(color(tone))
    }
    private func draw(_ path: Path, _ fill: String, _ edge: String, _ sw: CGFloat) {
        if fill != "none" { ctx.fill(path, with: brush(fill)) }
        if edge != "none" {
            ctx.stroke(path, with: .color(color(edge)),
                       style: StrokeStyle(lineWidth: sw * scale, lineCap: .round, lineJoin: .round))
        }
    }
    private func rect(_ a: CGFloat, _ b: CGFloat, _ w: CGFloat, _ h: CGFloat,
                      _ r: CGFloat, _ fill: String, _ edge: String, _ sw: CGFloat) {
        let box = CGRect(origin: pt(a, b), size: CGSize(width: w * scale, height: h * scale))
        draw(Path(roundedRect: box, cornerRadius: r * scale), fill, edge, sw)
    }
    private func ellipse(_ a: CGFloat, _ b: CGFloat, _ w: CGFloat, _ h: CGFloat,
                         _ fill: String, _ edge: String, _ sw: CGFloat) {
        let box = CGRect(origin: pt(a, b), size: CGSize(width: w * scale, height: h * scale))
        draw(Path(ellipseIn: box), fill, edge, sw)
    }
    private func path(_ fill: String, _ edge: String, _ sw: CGFloat,
                      trace: CGFloat = 1, _ build: (inout Path) -> Void) {
        var p = Path()
        build(&p)
        if fill != "none" { ctx.fill(p, with: brush(fill)) }
        guard edge != "none", trace > 0 else { return }
        let stroke = trace >= 1 ? p : p.trimmedPath(from: 0, to: trace)
        ctx.stroke(stroke, with: .color(color(edge)),
                   style: StrokeStyle(lineWidth: sw * scale, lineCap: .round, lineJoin: .round))
    }

    func scene(_ name: String) {
        ellipse(46, 13, 228, 134, "halo", "none", 2)
        ellipse(68, 126, 184, 12, "shadow", "none", 2)
        // Legacy account-screen names must resolve to their actual scene.
        let sceneName = name.hasPrefix("ill_account_")
            ? "account-" + String(name.dropFirst("ill_account_".count)).replacingOccurrences(of: "_", with: "-")
            : name
        switch sceneName {
        case "welcome", "hero":
            actor(144, 78, 1.1, 0, 0.62, .base) { $0.mail() }
            actor(218, 84, 0.67, 0.24, 0.87, .slide) { $0.shield() }
        case "step1_name":
            actor(152, 79, 1.15, 0, 0.62, .base) { $0.identity() }
            actor(231, 46, 0.76, 0.58, 0.98, .confirm) { $0.plus() }
        case "verify":
            actor(138, 80, 1.08, 0, 0.92, .trace) { $0.scan() }
            actor(218, 79, 0.66, 0.24, 0.87, .slide) { $0.shield() }
        case "created_a":
            actor(145, 78, 1.12, 0, 0.62, .base) { $0.mail() }
            actor(217, 48, 0.94, 0.58, 0.98, .confirm) { $0.done() }
            actor(91, 33, 0.75, 0.8, 1, .spark) { $0.sparkle() }
            actor(236, 113, 0.55, 0.84, 1, .spark) { $0.sparkle() }
        case "created_b":
            actor(158, 78, 1.12, 0, 0.62, .base) { $0.mail() }
            actor(222, 45, 0.84, 0.58, 0.98, .confirm) { $0.done() }
        case "account-2fa":
            actor(121, 80, 0.92, 0, 0.62, .base) { $0.phone() }
            actor(196, 82, 0.83, 0.24, 0.87, .slide) { $0.codes() }
        case "account-backup":
            actor(123, 79, 0.94, 0, 0.62, .base) { $0.backup() }
            actor(199, 81, 0.78, 0.24, 0.87, .slide) { $0.codes() }
        case "account-forgot":
            actor(120, 78, 1.08, 0, 0.62, .base) { $0.lock() }
            actor(207, 78, 0.96, 0.23, 0.9, .turn) { $0.key() }
        case "account-recovery-code":
            actor(115, 82, 0.84, 0, 0.62, .base) { $0.mail() }
            actor(195, 78, 0.91, 0.24, 0.87, .slide) { $0.codes() }
        case "account-new-password":
            actor(146, 80, 1.03, 0, 0.62, .base) { $0.password() }
            actor(226, 48, 0.64, 0.23, 0.9, .turn) { $0.key() }
        case "account-reset-ok":
            actor(150, 82, 1.03, 0, 0.62, .base) { $0.password() }
            actor(224, 46, 0.93, 0.58, 0.98, .confirm) { $0.done() }
        case "account-pending":
            actor(141, 81, 1.12, 0, 0.62, .base) { $0.mail() }
            actor(218, 47, 0.92, 0.24, 0.87, .slide) { $0.clock() }
        case "account-find-address":
            actor(132, 79, 0.91, 0, 0.62, .base) { $0.identity() }
            actor(217, 81, 0.86, 0.18, 0.96, .search) { $0.magnify() }
        case "account-address-found":
            actor(150, 82, 1.08, 0, 0.62, .base) { $0.identity() }
            actor(226, 45, 0.91, 0.58, 0.98, .confirm) { $0.done() }
        case "account-phone", "ill_sec_phone":
            actor(127, 79, 0.99, 0, 0.62, .base) { $0.phone() }
            actor(202, 81, 0.79, 0.24, 0.87, .slide) { $0.codes() }
        case "account-phone-ok":
            actor(146, 79, 1.03, 0, 0.62, .base) { $0.phone() }
            actor(207, 49, 0.91, 0.58, 0.98, .confirm) { $0.done() }
        case "ill_sec_recovery_email":
            actor(145, 82, 1.1, 0, 0.62, .base) { $0.mail() }
            actor(219, 48, 0.9, 0.58, 0.98, .confirm) { $0.plus() }
        case "ill_sec_email_code":
            actor(115, 83, 0.84, 0, 0.62, .base) { $0.mail() }
            actor(197, 79, 0.94, 0.24, 0.87, .slide) { $0.codes() }
        case "ill_sec_hub":
            actor(160, 79, 1.06, 0, 0.88, .base) { $0.shield() }
        case "ill_sec_hub_secure", "ill_sec_secure":
            actor(146, 79, 1.07, 0, 0.62, .base) { $0.shield() }
            actor(216, 99, 0.88, 0.58, 0.98, .confirm) { $0.done() }
        case "ill_sec_2fa":
            actor(116, 80, 0.78, 0, 0.62, .base) { $0.shield() }
            actor(171, 78, 0.55, 0.26, 0.86, .transfer) { $0.arrow() }
            actor(215, 80, 0.82, 0.32, 0.87, .slide) { $0.phone() }
        case "ill_sec_2fa_on":
            actor(123, 79, 0.77, 0, 0.62, .base) { $0.shield() }
            actor(200, 78, 0.82, 0.24, 0.87, .slide) { $0.phone() }
            actor(230, 113, 0.72, 0.58, 0.98, .confirm) { $0.done() }
        case "ill_sec_2fa_off":
            actor(145, 80, 1.28, 0, 0.62, .base) { $0.openLock() }
            actor(218, 82, 0.91, 0.58, 0.98, .caution) { $0.minus() }
        case "ill_sec_2fa_off_confirm":
            actor(142, 80, 0.96, 0, 0.62, .base) { $0.shield() }
            actor(221, 78, 0.91, 0.58, 0.98, .caution) { $0.minus() }
        case "ill_sec_password":
            actor(150, 81, 1.04, 0, 0.62, .base) { $0.password() }
            actor(225, 51, 0.62, 0.24, 0.87, .slide) { $0.lock() }
        case "ill_sec_password_confirm":
            actor(147, 82, 1.02, 0, 0.62, .base) { $0.password() }
            actor(225, 49, 0.64, 0.23, 0.9, .turn) { $0.key() }
        case "ill_sec_password_ok", "ill_sec_password_updated":
            actor(149, 82, 1.04, 0, 0.62, .base) { $0.password() }
            actor(225, 46, 0.93, 0.58, 0.98, .confirm) { $0.done() }
        case "ill_sec_password_after":
            actor(147, 82, 1.02, 0, 0.62, .base) { $0.password() }
            actor(225, 46, 0.9, 0.58, 0.98, .caution) { $0.warning() }
        case "ill_sec_backup_generate":
            actor(143, 79, 1.02, 0, 0.62, .base) { $0.backup() }
            actor(218, 66, 0.91, 0.58, 0.98, .confirm) { $0.plus() }
        case "ill_sec_backup_saved":
            actor(145, 79, 1.04, 0, 0.62, .base) { $0.backup() }
            actor(215, 65, 0.91, 0.58, 0.98, .confirm) { $0.done() }
        case "ill_sec_signout_all":
            actor(121, 83, 0.88, 0, 0.62, .base) { $0.device() }
            actor(168, 95, 0.68, 0.14, 0.76, .separate) { $0.phone() }
            actor(225, 77, 0.85, 0.26, 0.86, .transfer) { $0.logout() }
        case "ill_sec_signout_all_ok":
            actor(119, 83, 0.85, 0, 0.62, .base) { $0.device() }
            actor(169, 96, 0.66, 0.14, 0.76, .separate) { $0.phone() }
            actor(219, 77, 0.72, 0.26, 0.86, .transfer) { $0.logout() }
            actor(242, 43, 0.66, 0.58, 0.98, .confirm) { $0.done() }
        case "ill_sec_sessions":
            actor(131, 81, 0.99, 0, 0.62, .base) { $0.device() }
            actor(216, 87, 0.78, 0.24, 0.87, .slide) { $0.phone() }
        case "ill_sec_session_revoke":
            actor(117, 82, 0.83, 0, 0.62, .base) { $0.device() }
            actor(174, 78, 0.68, 0.33, 0.88, .split) { $0.broken() }
            actor(220, 82, 0.82, 0.14, 0.76, .separate) { $0.phone() }
        case "ill_sec_revoke_confirm":
            actor(117, 82, 0.83, 0, 0.62, .base) { $0.device() }
            actor(211, 82, 0.79, 0.24, 0.87, .slide) { $0.phone() }
            actor(239, 43, 0.77, 0.58, 0.98, .caution) { $0.warning() }
        case "ill_sec_session_revoked", "ill_sec_revoked_suspicious":
            actor(117, 82, 0.82, 0, 0.62, .base) { $0.device() }
            actor(174, 78, 0.65, 0.33, 0.88, .split) { $0.broken() }
            actor(218, 82, 0.78, 0.14, 0.76, .separate) { $0.phone() }
            actor(241, 42, 0.74, 0.58, 0.98, .confirm) { $0.done() }
        case "ill_sec_session_alert", "ill_sec_alert":
            actor(126, 82, 0.91, 0, 0.62, .base) { $0.device() }
            actor(202, 87, 0.71, 0.24, 0.87, .slide) { $0.phone() }
            actor(233, 48, 0.91, 0.58, 0.98, .caution) { $0.warning() }
        case "ill_sec_activity":
            actor(148, 80, 1.08, 0, 0.62, .base) { $0.timeline() }
            actor(221, 54, 0.76, 0.24, 0.87, .slide) { $0.clock() }
        case "inbox_zero":
            actor(149, 86, 1.07, 0, 0.62, .base) { $0.tray() }
            clearedMailTrail()
            actor(232, 48, 1.03, 0.64, 0.98, .confirm) { $0.done() }
            actor(84, 39, 0.7, 0.8, 1, .spark) { $0.sparkle() }
            actor(265, 105, 0.5, 0.84, 1, .spark) { $0.sparkle() }
        case "mail_empty_inbox", "mail_empty_generic":
            actor(160, 85, 1.06, 0, 0.88, .base) { $0.tray() }
        case "mail_empty_starred":
            actor(139, 91, 0.78, 0, 0.62, .base) { $0.tray() }
            actor(211, 54, 0.96, 0.25, 0.9, .swing) { $0.hollowStar() }
        case "mail_empty_sent":
            actor(160, 78, 1.28, 0, 0.9, .glide) { $0.planeRest() }
        case "mail_empty_drafts":
            actor(143, 79, 1.06, 0, 0.62, .base) { $0.blankPage() }
            actor(207, 92, 0.86, 0.23, 0.9, .attach) { $0.pencil() }
        case "mail_empty_snoozed":
            actor(142, 84, 0.98, 0, 0.62, .base) { $0.mail() }
            actor(210, 48, 1.04, 0.24, 0.87, .slide) { $0.clock() }
        case "mail_empty_scheduled":
            actor(145, 81, 0.98, 0, 0.62, .base) { $0.calendarBlank() }
            actor(213, 98, 0.92, 0.24, 0.87, .slide) { $0.clock() }
        case "mail_empty_archive":
            actor(160, 81, 1.21, 0, 0.9, .lift) { $0.archiveBox() }
        case "mail_empty_spam":
            actor(136, 90, 0.8, 0, 0.62, .base) { $0.tray() }
            actor(211, 63, 0.67, 0.24, 0.87, .slide) { $0.shield() }
        case "mail_empty_trash":
            actor(160, 80, 1.12, 0, 0.9, .lift) { $0.emptyBin() }
        case "mail_empty_screener":
            actor(160, 80, 1.18, 0, 0.9, .lift) { $0.gate() }
        case "mail_empty_others":
            actor(176, 59, 0.75, 0, 0.65, .stack) { $0.tray() }
            actor(147, 91, 0.96, 0.22, 0.85, .stack) { $0.tray() }
        case "mail_no_matches":
            actor(137, 81, 0.92, 0, 0.62, .base) { $0.emptyRows() }
            actor(210, 83, 0.82, 0.18, 0.96, .search) { $0.lensEmpty() }
        case "mail_empty_contacts":
            actor(160, 80, 1.1, 0, 0.88, .base) { $0.blankContacts() }
        case "mail_contacts_no_matches":
            actor(136, 80, 0.93, 0, 0.62, .base) { $0.blankContacts() }
            actor(207, 82, 0.73, 0.18, 0.96, .search) { $0.lensEmpty() }
        case "mail_empty_labels":
            actor(160, 73, 1.14, 0, 0.9, .swing) { $0.emptyTag() }
        case "mail_empty_files":
            actor(143, 80, 1.04, 0, 0.62, .base) { $0.blankPage() }
            actor(211, 80, 0.86, 0.23, 0.9, .attach) { $0.paperClip() }
        case "mail_empty_subscriptions":
            actor(128, 88, 0.82, 0, 0.62, .base) { $0.mail() }
            actor(203, 72, 0.83, 0.24, 0.87, .slide) { $0.emptyRows() }
        case "mail_no_mailbox":
            actor(135, 89, 0.8, 0, 0.62, .base) { $0.tray() }
            actor(216, 54, 0.95, 0.33, 0.88, .split) { $0.broken() }
        case "mail_load_error":
            actor(136, 91, 0.8, 0, 0.62, .base) { $0.tray() }
            actor(214, 55, 1.01, 0.58, 0.98, .caution) { $0.warning() }
        case "state_error":
            actor(136, 81, 0.95, 0, 0.62, .base) { $0.blankPage() }
            actor(212, 58, 1.05, 0.58, 0.98, .caution) { $0.warning() }
        case "state_offline":
            actor(160, 81, 1.3, 0, 0.92, .trace) { $0.signalOff() }
        case "ill_sec_passkeys":
            actor(132, 81, 0.99, 0, 0.62, .base) { $0.phone() }
            actor(194, 64, 0.92, 0.18, 0.92, .trace) { $0.fingerprint() }
            actor(228, 101, 0.65, 0.23, 0.9, .turn) { $0.key() }
        case "ill_sec_authenticator":
            actor(128, 80, 1, 0, 0.62, .base) { $0.phone() }
            actor(199, 75, 0.83, 0.24, 0.87, .slide) { $0.codes() }
            actor(224, 108, 0.54, 0.32, 0.87, .slide) { $0.clock() }
        case "ill_sec_authenticator_enabled":
            actor(126, 80, 0.95, 0, 0.62, .base) { $0.phone() }
            actor(197, 75, 0.83, 0.24, 0.87, .slide) { $0.codes() }
            actor(233, 106, 0.75, 0.58, 0.98, .confirm) { $0.done() }
        case "ill_sec_delete_account":
            actor(131, 89, 0.81, 0, 0.62, .base) { $0.tray() }
            actor(216, 83, 0.91, 0.25, 0.9, .lift) { $0.emptyBin() }
            actor(242, 43, 0.73, 0.58, 0.98, .caution) { $0.stop() }
        case "ill_sec_app_passwords":
            actor(125, 81, 1, 0, 0.62, .base) { $0.appTiles() }
            actor(204, 87, 0.82, 0.24, 0.87, .slide) { $0.password() }
            actor(224, 47, 0.56, 0.23, 0.9, .turn) { $0.key() }
        case "ill_sec_recovery_email_ok":
            actor(145, 82, 1.12, 0, 0.62, .base) { $0.mail() }
            actor(222, 47, 1.03, 0.58, 0.98, .confirm) { $0.done() }
        case "account-recovery-sms":
            actor(127, 81, 0.97, 0, 0.62, .base) { $0.phone() }
            actor(204, 81, 0.85, 0.24, 0.87, .slide) { $0.codes() }
        case "account-reset-link":
            actor(143, 81, 1.04, 0, 0.62, .base) { $0.mail() }
            actor(215, 58, 0.76, 0.23, 0.9, .turn) { $0.key() }
        case "account-recovery-pending":
            actor(145, 81, 0.96, 0, 0.62, .base) { $0.identity() }
            actor(220, 56, 0.94, 0.24, 0.87, .slide) { $0.clock() }
        case "ill_sec_trusted_devices":
            actor(127, 82, 0.9, 0, 0.62, .base) { $0.device() }
            actor(199, 88, 0.78, 0.24, 0.87, .slide) { $0.phone() }
            actor(235, 48, 0.66, 0.23, 0.9, .turn) { $0.key() }
        case "ill_sec_notifications":
            actor(142, 80, 1.05, 0, 0.9, .swing) { $0.bellSetting() }
            actor(217, 82, 0.77, 0.24, 0.87, .slide) { $0.togglePanel() }
        case "ill_sec_codes_ready":
            actor(136, 80, 1.04, 0, 0.62, .base) { $0.backup() }
            actor(218, 75, 0.85, 0.23, 0.9, .turn) { $0.key() }
        case "ill_sec_secure_review":
            actor(132, 80, 0.94, 0, 0.62, .base) { $0.shield() }
            actor(211, 80, 0.74, 0.24, 0.87, .slide) { $0.timeline() }
        case "ill_sec_activity_empty":
            actor(146, 81, 1.02, 0, 0.62, .base) { $0.emptyRows() }
            actor(222, 51, 0.76, 0.24, 0.87, .slide) { $0.clock() }
        case "ill_sec_load_error":
            actor(139, 81, 0.92, 0, 0.62, .base) { $0.timeline() }
            actor(215, 54, 0.91, 0.58, 0.98, .caution) { $0.warning() }
        case "ill_sec_recovery_options":
            actor(128, 78, 1, 0.02, 0.9, .turn) { $0.key() }
            actor(200, 83, 0.8, 0.24, 0.87, .slide) { $0.mail() }
            actor(231, 96, 0.52, 0.32, 0.87, .slide) { $0.phone() }
        case "ill_sec_device_proof":
            actor(140, 80, 1.05, 0, 0.62, .base) { $0.phone() }
            actor(214, 76, 1.02, 0.18, 0.92, .trace) { $0.fingerprint() }
        default:
            at(160, 80, 1).mail()
        }
    }

    private func mail() {
        let flap = stage(0.15, 0.92)
        ellipse(-48, 29, 96, 8, "shadow", "none", 2)
        rect(-51, -33, 102, 66, 10, "paper", "accent", 2.5)
        path("soft", "none", 0) { p in
            p.move(to: pt(-49, 26))
            p.addLine(to: pt(-8, -3))
            p.addQuadCurve(to: pt(8, -3), control: pt(0, -9))
            p.addLine(to: pt(49, 26))
            p.addQuadCurve(to: pt(41, 31), control: pt(47, 31))
            p.addLine(to: pt(-41, 31))
            p.addQuadCurve(to: pt(-49, 26), control: pt(-47, 31))
            p.closeSubpath()
        }
        path("none", "edge", 1.8) { p in
            p.move(to: pt(-49, 26))
            p.addLine(to: pt(-8, -3))
            p.move(to: pt(49, 26))
            p.addLine(to: pt(8, -3))
        }
        path("brand", "none", 0) { p in
            p.move(to: pt(-49, -24))
            p.addQuadCurve(to: pt(-41, -31), control: pt(-49, -31))
            p.addLine(to: pt(41, -31))
            p.addQuadCurve(to: pt(49, -24), control: pt(49, -31))
            p.addLine(to: pt(7, -24 + 31 * flap))
            p.addQuadCurve(to: pt(-7, -24 + 31 * flap), control: pt(0, -24 + 36 * flap))
            p.closeSubpath()
        }
        path("none", "white", 1.6) { p in
            p.move(to: pt(-40, -25))
            p.addLine(to: pt(-7, -24 + 24 * flap))
            p.addQuadCurve(to: pt(7, -24 + 24 * flap), control: pt(0, -24 + 29 * flap))
            p.addLine(to: pt(40, -25))
        }
    }

    private func person() {
        ellipse(-11, -26, 22, 22, "accent", "none", 2)
        path("brand", "none", 0) { p in
            p.move(to: pt(-23, 24))
            p.addLine(to: pt(-23, 18))
            p.addCurve(to: pt(0, 0), control1: pt(-23, 5), control2: pt(-13, 0))
            p.addCurve(to: pt(23, 18), control1: pt(13, 0), control2: pt(23, 5))
            p.addLine(to: pt(23, 24))
            p.closeSubpath()
        }
    }

    private func identity() {
        ellipse(-60, 35, 120, 8, "shadow", "none", 2)
        rect(-64, -39, 128, 78, 12, "paper", "accent", 2.3)
        rect(-58, -33, 116, 14, 5, "soft", "none", 2)
        rect(-53, -14, 43, 42, 8, "soft", "none", 2)
        at(-31, 7, 0.69).person()
        rect(-2, -13, 49, 5, 2.5, "accent", "none", 2)
        faded(stage(0.12, 0.46)).rect(-2, 0, 40, 4, 2, "muted", "none", 2)
        faded(stage(0.195, 0.535)).rect(-2, 11, 29, 4, 2, "muted", "none", 2)
        ellipse(45, 22, 6, 6, "accent", "none", 2)
    }

    private func scan() {
        ellipse(-48, -48, 96, 96, "soft", "edge", 1.5)
        at(0, 0, 1.35).person()
        path("none", "accent", 3.5) { p in
            p.move(to: pt(-42, -23))
            p.addLine(to: pt(-42, -42))
            p.addLine(to: pt(-23, -42))
        }
        path("none", "accent", 3.5) { p in
            p.move(to: pt(23, -42))
            p.addLine(to: pt(42, -42))
            p.addLine(to: pt(42, -23))
        }
        path("none", "accent", 3.5) { p in
            p.move(to: pt(42, 23))
            p.addLine(to: pt(42, 42))
            p.addLine(to: pt(23, 42))
        }
        path("none", "accent", 3.5) { p in
            p.move(to: pt(-23, 42))
            p.addLine(to: pt(-42, 42))
            p.addLine(to: pt(-42, 23))
        }
        path("none", "accent", 2) { p in
            p.move(to: pt(-34, 0))
            p.addLine(to: pt(-24, 0))
        }
        path("none", "accent", 2) { p in
            p.move(to: pt(24, 0))
            p.addLine(to: pt(34, 0))
        }
        if phase > 0.10 && phase < 0.90 {
            let opacity = stage(0.10, 0.23) * (1 - stage(0.77, 0.90))
            let y = -27 + 54 * stage(0.10, 0.90)
            faded(opacity * 0.75).path("none", "accent", 1.8) { p in
                p.move(to: pt(-31, y))
                p.addLine(to: pt(31, y))
            }
        }
    }

    private func lock() {
        path("none", "accent", 5) { p in
            p.move(to: pt(-18, -3))
            p.addLine(to: pt(-18, -16))
            p.addCurve(to: pt(18, -16), control1: pt(-18, -40), control2: pt(18, -40))
            p.addLine(to: pt(18, -13 + 10 * stage(0.18, 0.93)))
        }
        rect(-28, -5, 56, 43, 9, "brand", "none", 2)
        ellipse(-5, 6, 10, 10, "white", "none", 2)
        rect(-2.5, 12, 5, 13, 2, "white", "none", 2)
    }

    private func openLock() {
        path("none", "accent", 5) { p in
            p.move(to: pt(-18, -3))
            p.addLine(to: pt(-18, -16))
            p.addCurve(to: pt(18, -16), control1: pt(-18, -40), control2: pt(18, -40))
            p.addLine(to: pt(18, -3 - 10 * stage(0.18, 0.93)))
        }
        rect(-28, -5, 56, 43, 9, "soft", "accent", 2.5)
        ellipse(-5, 6, 10, 10, "accent", "none", 2)
        rect(-2.5, 12, 5, 13, 2, "accent", "none", 2)
    }

    private func shield() {
        ellipse(-42, 45, 84, 8, "shadow", "none", 2)
        path("brand", "accent", 2) { p in
            p.move(to: pt(0, -53))
            p.addCurve(to: pt(48, -37), control1: pt(15, -42), control2: pt(28, -39))
            p.addLine(to: pt(48, -2))
            p.addCurve(to: pt(0, 53), control1: pt(48, 24), control2: pt(28, 43))
            p.addCurve(to: pt(-48, -2), control1: pt(-28, 43), control2: pt(-48, 24))
            p.addLine(to: pt(-48, -37))
            p.addCurve(to: pt(0, -53), control1: pt(-28, -39), control2: pt(-15, -42))
            p.closeSubpath()
        }
        path("none", "white", 1.7, trace: stage(0.08, 0.9)) { p in
            p.move(to: pt(0, -44))
            p.addCurve(to: pt(39, -29), control1: pt(13, -35), control2: pt(27, -31))
            p.addLine(to: pt(39, -2))
            p.addCurve(to: pt(0, 44), control1: pt(39, 19), control2: pt(21, 35))
        }
        path("none", "white", 4) { p in
            p.move(to: pt(-11, -5))
            p.addLine(to: pt(-11, -15))
            p.addCurve(to: pt(11, -15), control1: pt(-11, -31), control2: pt(11, -31))
            p.addLine(to: pt(11, -5))
        }
        rect(-19, -6, 38, 30, 6, "white", "none", 2)
        ellipse(-3.8, 2.2, 7.6, 7.6, "accent", "none", 2)
        rect(-2, 6, 4, 9, 1.8, "accent", "none", 2)
    }

    private func key() {
        path("brand", "accent", 1.5) { p in
            p.move(to: pt(-17, -28))
            p.addCurve(to: pt(-39, -4), control1: pt(-31, -28), control2: pt(-39, -16))
            p.addCurve(to: pt(-14, 22), control1: pt(-39, 11), control2: pt(-28, 22))
            p.addCurve(to: pt(3, 14), control1: pt(-7, 22), control2: pt(-2, 19))
            p.addLine(to: pt(31, 14))
            p.addLine(to: pt(31, 4))
            p.addLine(to: pt(42, 4))
            p.addLine(to: pt(42, -8))
            p.addLine(to: pt(6, -8))
            p.addCurve(to: pt(-17, -28), control1: pt(2, -20), control2: pt(-4, -28))
            p.closeSubpath()
        }
        ellipse(-25, -11, 16, 16, "paper", "none", 2)
        path("none", "white", 1.8) { p in
            p.move(to: pt(7, -3))
            p.addLine(to: pt(36, -3))
        }
    }

    private func password() {
        ellipse(-64, 27, 128, 8, "shadow", "none", 2)
        rect(-65, -30, 130, 60, 11, "paper", "accent", 2.4)
        rect(-56, -21, 112, 16, 6, "soft", "none", 2)
        rect(-56, 1, 112, 19, 6, "soft", "edge", 1.2)
        maskedDot(-43, 10, 3.5, 0.14, 0.32)
        maskedDot(-27, 10, 3.5, 0.235, 0.415)
        maskedDot(-11, 10, 3.5, 0.33, 0.51)
        maskedDot(5, 10, 3.5, 0.425, 0.605)
        maskedDot(21, 10, 3.5, 0.52, 0.7)
        maskedDot(37, 10, 3.5, 0.615, 0.795)
        path("none", "accent", 2) { p in
            p.move(to: pt(48, 5))
            p.addLine(to: pt(48, 15))
        }
        rect(-50, -15, 44, 4, 2, "muted", "none", 2)
    }

    private func codes() {
        ellipse(-62, 30, 124, 7, "shadow", "none", 2)
        rect(-63, -32, 126, 64, 11, "paper", "accent", 2.4)
        rect(-52, -23, 50, 4, 2, "accent", "none", 2)
        rect(-52, -14, 36, 3, 1.5, "muted", "none", 2)
        rect(-52, 1, 15, 18, 4, "soft", "accent", 2)
        maskedDot(-44.5, 10, 2.6, 0.22, 0.45)
        rect(-34, 1, 15, 18, 4, "soft", "edge", 1.2)
        maskedDot(-26.5, 10, 2.6, 0.4, 0.63)
        rect(-16, 1, 15, 18, 4, "soft", "edge", 1.2)
        maskedDot(-8.5, 10, 2.6, 0.58, 0.81)
        rect(2, 1, 15, 18, 4, "soft", "edge", 1.2)
        rect(20, 1, 15, 18, 4, "soft", "edge", 1.2)
        rect(38, 1, 15, 18, 4, "soft", "edge", 1.2)
        path("none", "muted", 1.5) { p in
            p.move(to: pt(35, -21))
            p.addLine(to: pt(49, -21))
        }
    }

    private func backup() {
        ellipse(-40, 49, 80, 7, "shadow", "none", 2)
        faded(stage(0.12, 0.46)).rect(-43, -43, 86, 94, 9, "soft", "edge", 1.8)
        path("paper", "accent", 2.3) { p in
            p.move(to: pt(-39, -51))
            p.addLine(to: pt(19, -51))
            p.addLine(to: pt(42, -28))
            p.addLine(to: pt(42, 43))
            p.addQuadCurve(to: pt(35, 50), control: pt(42, 50))
            p.addLine(to: pt(-32, 50))
            p.addQuadCurve(to: pt(-39, 43), control: pt(-39, 50))
            p.closeSubpath()
        }
        path("soft", "accent", 1.6) { p in
            p.move(to: pt(19, -51))
            p.addLine(to: pt(19, -28))
            p.addLine(to: pt(42, -28))
            p.closeSubpath()
        }
        rect(-27, -39, 31, 5, 2, "accent", "none", 2)
        faded(stage(0.195, 0.535)).rect(-27, -18, 24, 4, 2, "muted", "none", 2)
        faded(stage(0.27, 0.61)).rect(3, -18, 24, 4, 2, "muted", "none", 2)
        faded(stage(0.345, 0.685)).rect(-27, 0, 24, 4, 2, "muted", "none", 2)
        faded(stage(0.42, 0.76)).rect(3, 0, 24, 4, 2, "muted", "none", 2)
        faded(stage(0.495, 0.835)).rect(-27, 18, 24, 4, 2, "muted", "none", 2)
        faded(stage(0.57, 0.91)).rect(3, 18, 24, 4, 2, "muted", "none", 2)
        faded(stage(0.6, 0.94)).rect(-27, 35, 24, 4, 2, "muted", "none", 2)
        faded(stage(0.6, 0.94)).rect(3, 35, 24, 4, 2, "muted", "none", 2)
    }

    private func phone() {
        ellipse(-34, 53, 68, 7, "shadow", "none", 2)
        rect(-35, -55, 70, 112, 12, "brand", "accent", 2)
        rect(-29, -47, 58, 94, 8, "paper", "none", 2)
        rect(-11, -51, 22, 3, 1.5, "white", "none", 2)
        rect(-10, 50, 20, 3, 1.5, "white", "none", 2)
        rect(-22, -34, 44, 9, 4, "soft", "none", 2)
        rect(-22, -17, 44, 40, 6, "soft", "edge", 1.2)
        maskedDot(-14, 3, 3.8, 0.25, 0.47)
        maskedDot(0, 3, 3.8, 0.39, 0.61)
        maskedDot(14, 3, 3.8, 0.53, 0.75)
        rect(-16, 31, 32, 5, 2.5, "accent", "none", 2)
    }

    private func device() {
        ellipse(-62, 38, 124, 8, "shadow", "none", 2)
        rect(-61, -44, 122, 78, 10, "brand", "accent", 2)
        rect(-54, -37, 108, 59, 5, "paper", "none", 2)
        rect(-46, -29, 92, 8, 3, "soft", "none", 2)
        rect(-46, -14, 20, 25, 4, "soft", "none", 2)
        rect(-18, -13, 54, 4, 2, "accent", "none", 2)
        rect(-18, -2, 42, 4, 2, "muted", "none", 2)
        rect(-18, 9, 32, 4, 2, "muted", "none", 2)
        path("soft", "accent", 2) { p in
            p.move(to: pt(-18, 34))
            p.addLine(to: pt(18, 34))
            p.addLine(to: pt(23, 42))
            p.addLine(to: pt(36, 42))
            p.addQuadCurve(to: pt(39, 46), control: pt(39, 42))
            p.addLine(to: pt(-39, 46))
            p.addQuadCurve(to: pt(-36, 42), control: pt(-39, 42))
            p.addLine(to: pt(-23, 42))
            p.closeSubpath()
        }
    }

    private func magnify() {
        ellipse(-36, -36, 72, 72, "paper", "accent", 4)
        path("none", "accent", 8) { p in
            p.move(to: pt(25, 25))
            p.addLine(to: pt(47, 47))
        }
        path("none", "edge", 2) { p in
            p.move(to: pt(-25, -7))
            p.addQuadCurve(to: pt(-6, -25), control: pt(-23, -24))
        }
        at(0, 0, 0.43).mail()
    }

    private func clock() {
        ellipse(-29, -29, 58, 58, "paper", "accent", 2.5)
        ellipse(-23, -23, 46, 46, "soft", "none", 2)
        ellipse(-1.8, -19.8, 3.6, 3.6, "muted", "none", 2)
        ellipse(16.2, -1.8, 3.6, 3.6, "muted", "none", 2)
        ellipse(-1.8, 16.2, 3.6, 3.6, "muted", "none", 2)
        ellipse(-19.8, -1.8, 3.6, 3.6, "muted", "none", 2)
        let angle = -1.85 * (1 - stage(0.12, 0.98))
        let ca = cos(angle), sa = sin(angle)
        path("none", "accent", 3) { p in
            p.move(to: pt(13 * sa, 1 - 13 * ca))
            p.addLine(to: pt(0, 1))
            p.addLine(to: pt(10 * ca - 6 * sa, 1 + 10 * sa + 6 * ca))
        }
        ellipse(-2.5, -2.5, 5, 5, "accent", "none", 2)
    }

    private func arrow() {
        path("none", "accent", 4, trace: stage(0.08, 0.96)) { p in
            p.move(to: pt(-22, 0))
            p.addLine(to: pt(20, 0))
        }
        path("none", "accent", 4, trace: stage(0.4, 0.96)) { p in
            p.move(to: pt(11, -10))
            p.addLine(to: pt(22, 0))
            p.addLine(to: pt(11, 10))
        }
    }

    private func broken() {
        let gap = 11 * (1 - stage(0.08, 0.87))
        path("none", "accent", 4) { p in
            p.move(to: pt(-20 + gap, 5))
            p.addLine(to: pt(-28 + gap, -3))
            p.addQuadCurve(to: pt(-28 + gap, -19), control: pt(-36 + gap, -11))
            p.addQuadCurve(to: pt(-12 + gap, -19), control: pt(-20 + gap, -27))
            p.addLine(to: pt(-5 + gap, -12))
        }
        path("none", "accent", 4) { p in
            p.move(to: pt(20 - gap, -5))
            p.addLine(to: pt(28 - gap, 3))
            p.addQuadCurve(to: pt(28 - gap, 19), control: pt(36 - gap, 11))
            p.addQuadCurve(to: pt(12 - gap, 19), control: pt(20 - gap, 27))
            p.addLine(to: pt(5 - gap, 12))
        }
        path("none", "warn", 3.5, trace: stage(0.43, 0.96)) { p in
            p.move(to: pt(-7, 5))
            p.addLine(to: pt(7, -5))
        }
    }

    private func logout() {
        rect(-29, -32, 44, 64, 8, "paper", "accent", 2.5)
        path("none", "accent", 3.7, trace: stage(0.08, 0.96)) { p in
            p.move(to: pt(-7, 0))
            p.addLine(to: pt(32, 0))
        }
        path("none", "accent", 3.7, trace: stage(0.4, 0.96)) { p in
            p.move(to: pt(22, -10))
            p.addLine(to: pt(33, 0))
            p.addLine(to: pt(22, 10))
        }
        ellipse(-19, 2, 4, 4, "muted", "none", 2)
    }

    private func timeline() {
        ellipse(-55, 46, 110, 6, "shadow", "none", 2)
        rect(-57, -46, 114, 92, 11, "paper", "accent", 2.3)
        rect(-47, -36, 94, 12, 4, "soft", "none", 2)
        path("none", "edge", 2) { p in
            p.move(to: pt(-38, -9))
            p.addLine(to: pt(-38, 29))
        }
        ellipse(-43, -14, 10, 10, "accent", "none", 2)
        rect(-26, -14, 54, 4, 2, "accent", "none", 2)
        faded(stage(0.12, 0.46)).rect(-26, -7, 32, 3, 1.5, "muted", "none", 2)
        ellipse(-43, 5, 10, 10, "accent", "none", 2)
        rect(-26, 5, 47, 4, 2, "accent", "none", 2)
        faded(stage(0.195, 0.535)).rect(-26, 12, 35, 3, 1.5, "muted", "none", 2)
        ellipse(-43, 24, 10, 10, "accent", "none", 2)
        rect(-26, 24, 40, 4, 2, "accent", "none", 2)
        faded(stage(0.27, 0.61)).rect(-26, 31, 38, 3, 1.5, "muted", "none", 2)
    }

    private func done() {
        ellipse(-24, -22, 48, 48, "shadow", "none", 2)
        ellipse(-24, -24, 48, 48, "paper", "none", 2)
        ellipse(-20, -20, 40, 40, "goodBg", "good", 1.8)
        path("none", "good", 4.6, trace: stage(0.22, 0.98)) { p in
            p.move(to: pt(-9, 0))
            p.addLine(to: pt(-2, 7))
            p.addLine(to: pt(10, -8))
        }
    }

    private func warning() {
        ellipse(-24, -22, 48, 48, "shadow", "none", 2)
        ellipse(-24, -24, 48, 48, "paper", "none", 2)
        ellipse(-20, -20, 40, 40, "warnBg", "warn", 1.8)
        path("none", "warn", 4, trace: stage(0.12, 0.82)) { p in
            p.move(to: pt(0, -10))
            p.addLine(to: pt(0, 3))
        }
        ellipse(-2.4, 7.6, 4.8, 4.8, "warn", "none", 2)
    }

    private func minus() {
        ellipse(-24, -22, 48, 48, "shadow", "none", 2)
        ellipse(-24, -24, 48, 48, "paper", "none", 2)
        ellipse(-20, -20, 40, 40, "warnBg", "warn", 1.8)
        path("none", "warn", 4, trace: stage(0.15, 0.92)) { p in
            p.move(to: pt(-10, 0))
            p.addLine(to: pt(10, 0))
        }
    }

    private func plus() {
        ellipse(-24, -22, 48, 48, "shadow", "none", 2)
        ellipse(-24, -24, 48, 48, "paper", "none", 2)
        ellipse(-20, -20, 40, 40, "soft", "accent", 1.8)
        path("none", "accent", 3.5, trace: stage(0.12, 0.9)) { p in
            p.move(to: pt(-9, 0))
            p.addLine(to: pt(9, 0))
        }
        path("none", "accent", 3.5, trace: stage(0.28, 0.9)) { p in
            p.move(to: pt(0, -9))
            p.addLine(to: pt(0, 9))
        }
    }

    private func stop() {
        ellipse(-24, -22, 48, 48, "shadow", "none", 2)
        ellipse(-24, -24, 48, 48, "paper", "none", 2)
        ellipse(-20, -20, 40, 40, "badBg", "bad", 1.8)
        path("none", "bad", 4, trace: stage(0.12, 0.95)) { p in
            p.move(to: pt(-8, -8))
            p.addLine(to: pt(8, 8))
        }
        path("none", "bad", 4, trace: stage(0.25, 0.95)) { p in
            p.move(to: pt(8, -8))
            p.addLine(to: pt(-8, 8))
        }
    }

    private func tray() {
        ellipse(-79, 41, 158, 12, "shadow", "none", 2)
        path("brand", "accent", 2.5) { p in
            p.move(to: pt(-76, -25))
            p.addLine(to: pt(-50, -52))
            p.addQuadCurve(to: pt(-43, -55), control: pt(-48, -55))
            p.addLine(to: pt(43, -55))
            p.addQuadCurve(to: pt(50, -52), control: pt(48, -55))
            p.addLine(to: pt(76, -25))
            p.addLine(to: pt(76, 28))
            p.addQuadCurve(to: pt(65, 39), control: pt(76, 39))
            p.addLine(to: pt(-65, 39))
            p.addQuadCurve(to: pt(-76, 28), control: pt(-76, 39))
            p.closeSubpath()
        }
        path("soft", "accent", 2) { p in
            p.move(to: pt(-59, -23))
            p.addLine(to: pt(-41, -43))
            p.addLine(to: pt(41, -43))
            p.addLine(to: pt(59, -23))
            p.addLine(to: pt(45, 9))
            p.addLine(to: pt(-45, 9))
            p.closeSubpath()
        }
        path("paper", "edge", 1.8) { p in
            p.move(to: pt(-45, 9))
            p.addLine(to: pt(-59, -23))
            p.addLine(to: pt(-41, -43))
            p.addLine(to: pt(-32, -19))
            p.addLine(to: pt(32, -19))
            p.addLine(to: pt(41, -43))
            p.addLine(to: pt(59, -23))
            p.addLine(to: pt(45, 9))
            p.closeSubpath()
        }
        path("brand", "accent", 2.2) { p in
            p.move(to: pt(-76, -25))
            p.addLine(to: pt(-27, -25))
            p.addQuadCurve(to: pt(-17, -18), control: pt(-21, -25))
            p.addQuadCurve(to: pt(0, -7), control: pt(-11, -7))
            p.addQuadCurve(to: pt(17, -18), control: pt(11, -7))
            p.addQuadCurve(to: pt(27, -25), control: pt(21, -25))
            p.addLine(to: pt(76, -25))
            p.addLine(to: pt(76, 28))
            p.addQuadCurve(to: pt(65, 39), control: pt(76, 39))
            p.addLine(to: pt(-65, 39))
            p.addQuadCurve(to: pt(-76, 28), control: pt(-76, 39))
            p.closeSubpath()
        }
        path("none", "white", 2, trace: stage(0.16, 0.92)) { p in
            p.move(to: pt(-67, -23))
            p.addLine(to: pt(-27, -23))
            p.addQuadCurve(to: pt(-18, -16), control: pt(-22, -23))
            p.addQuadCurve(to: pt(0, -6), control: pt(-11, -6))
            p.addQuadCurve(to: pt(18, -16), control: pt(11, -6))
            p.addQuadCurve(to: pt(27, -23), control: pt(22, -23))
            p.addLine(to: pt(67, -23))
        }
        rect(-18, 18, 36, 5, 2.5, "whiteLow", "none", 2)
    }

    private func sparkle() {
        path("accent", "none", 0) { p in
            p.move(to: pt(0, -8))
            p.addQuadCurve(to: pt(8, 0), control: pt(1, -1))
            p.addQuadCurve(to: pt(0, 8), control: pt(1, 1))
            p.addQuadCurve(to: pt(-8, 0), control: pt(-1, 1))
            p.addQuadCurve(to: pt(0, -8), control: pt(-1, -1))
            p.closeSubpath()
        }
    }

    private func hollowStar() {
        path("soft", "accent", 3.2) { p in
            p.move(to: pt(0, -37))
            p.addLine(to: pt(11, -13))
            p.addLine(to: pt(37, -10))
            p.addLine(to: pt(18, 8))
            p.addLine(to: pt(23, 34))
            p.addLine(to: pt(0, 21))
            p.addLine(to: pt(-23, 34))
            p.addLine(to: pt(-18, 8))
            p.addLine(to: pt(-37, -10))
            p.addLine(to: pt(-11, -13))
            p.closeSubpath()
        }
    }

    private func planeRest() {
        path("brand", "accent", 2) { p in
            p.move(to: pt(-51, -30))
            p.addLine(to: pt(54, -3))
            p.addLine(to: pt(-45, 37))
            p.addLine(to: pt(-30, 3))
            p.closeSubpath()
        }
        path("soft", "accent", 1.8) { p in
            p.move(to: pt(-30, 3))
            p.addLine(to: pt(54, -3))
            p.addLine(to: pt(-10, 14))
            p.addLine(to: pt(-20, 30))
            p.closeSubpath()
        }
        path("none", "white", 1.7) { p in
            p.move(to: pt(-42, -23))
            p.addLine(to: pt(41, -4))
        }
        path("none", "edge", 2) { p in
            p.move(to: pt(-58, 44))
            p.addLine(to: pt(-15, 44))
        }
        path("none", "edge", 2) { p in
            p.move(to: pt(0, 44))
            p.addLine(to: pt(24, 44))
        }
    }

    private func blankPage() {
        ellipse(-39, 46, 78, 7, "shadow", "none", 2)
        path("paper", "accent", 2.2) { p in
            p.move(to: pt(-40, -48))
            p.addLine(to: pt(16, -48))
            p.addLine(to: pt(40, -24))
            p.addLine(to: pt(40, 43))
            p.addQuadCurve(to: pt(33, 48), control: pt(40, 48))
            p.addLine(to: pt(-33, 48))
            p.addQuadCurve(to: pt(-40, 41), control: pt(-40, 48))
            p.closeSubpath()
        }
        path("soft", "accent", 1.8) { p in
            p.move(to: pt(16, -48))
            p.addLine(to: pt(16, -24))
            p.addLine(to: pt(40, -24))
            p.closeSubpath()
        }
        faded(stage(0.12, 0.46)).rect(-28, -22, 28, 4, 2, "muted", "none", 2)
        faded(stage(0.195, 0.535)).rect(-28, -9, 50, 3, 1.5, "edge", "none", 2)
        faded(stage(0.27, 0.61)).rect(-28, 3, 43, 3, 1.5, "edge", "none", 2)
    }

    private func pencil() {
        path("brand", "accent", 1.8) { p in
            p.move(to: pt(-30, 24))
            p.addLine(to: pt(-23, 8))
            p.addLine(to: pt(19, -34))
            p.addQuadCurve(to: pt(29, -34), control: pt(24, -39))
            p.addLine(to: pt(36, -27))
            p.addQuadCurve(to: pt(36, -17), control: pt(41, -22))
            p.addLine(to: pt(-6, 25))
            p.addLine(to: pt(-30, 32))
            p.closeSubpath()
        }
        path("paper", "accent", 1.5) { p in
            p.move(to: pt(-30, 32))
            p.addLine(to: pt(-23, 8))
            p.addLine(to: pt(-6, 25))
            p.closeSubpath()
        }
        path("accent", "none", 0) { p in
            p.move(to: pt(-30, 32))
            p.addLine(to: pt(-27, 20))
            p.addLine(to: pt(-18, 29))
            p.closeSubpath()
        }
        path("none", "white", 2) { p in
            p.move(to: pt(-18, 8))
            p.addLine(to: pt(24, -34))
        }
    }

    private func calendarBlank() {
        ellipse(-58, 43, 116, 7, "shadow", "none", 2)
        rect(-57, -42, 114, 88, 12, "paper", "accent", 2.4)
        rect(-57, -42, 114, 26, 11, "brand", "none", 2)
        rect(-57, -25, 114, 9, 0, "brand", "none", 2)
        rect(-35, -52, 7, 17, 3.5, "accent", "none", 2)
        rect(28, -52, 7, 17, 3.5, "accent", "none", 2)
        faded(stage(0.12, 0.46)).rect(-43, -7, 14, 14, 4, "soft", "edge", 1.1)
        faded(stage(0.195, 0.535)).rect(-43, 15, 14, 14, 4, "soft", "edge", 1.1)
        faded(stage(0.27, 0.61)).rect(-19, -7, 14, 14, 4, "soft", "edge", 1.1)
        faded(stage(0.345, 0.685)).rect(-19, 15, 14, 14, 4, "soft", "edge", 1.1)
        faded(stage(0.42, 0.76)).rect(5, -7, 14, 14, 4, "soft", "edge", 1.1)
        faded(stage(0.495, 0.835)).rect(5, 15, 14, 14, 4, "soft", "edge", 1.1)
        faded(stage(0.57, 0.91)).rect(29, -7, 14, 14, 4, "soft", "edge", 1.1)
        faded(stage(0.6, 0.94)).rect(29, 15, 14, 14, 4, "soft", "edge", 1.1)
    }

    private func archiveBox() {
        ellipse(-60, 42, 120, 8, "shadow", "none", 2)
        path("soft", "accent", 2.3) { p in
            p.move(to: pt(-59, -22))
            p.addLine(to: pt(-39, -40))
            p.addLine(to: pt(39, -40))
            p.addLine(to: pt(59, -22))
            p.addLine(to: pt(48, 4))
            p.addLine(to: pt(-48, 4))
            p.closeSubpath()
        }
        path("paper", "edge", 1.5) { p in
            p.move(to: pt(-48, 4))
            p.addLine(to: pt(-59, -22))
            p.addLine(to: pt(-39, -40))
            p.addLine(to: pt(-30, -21))
            p.addLine(to: pt(30, -21))
            p.addLine(to: pt(39, -40))
            p.addLine(to: pt(59, -22))
            p.addLine(to: pt(48, 4))
            p.closeSubpath()
        }
        path("brand", "accent", 2) { p in
            p.move(to: pt(-59, -22))
            p.addLine(to: pt(59, -22))
            p.addLine(to: pt(53, 34))
            p.addQuadCurve(to: pt(44, 41), control: pt(52, 41))
            p.addLine(to: pt(-44, 41))
            p.addQuadCurve(to: pt(-53, 34), control: pt(-52, 41))
            p.closeSubpath()
        }
        rect(-22, -7, 44, 13, 5, "paper", "none", 2)
        path("none", "accent", 2) { p in
            p.move(to: pt(-12, 0))
            p.addLine(to: pt(12, 0))
        }
    }

    private func emptyBin() {
        ellipse(-42, 45, 84, 8, "shadow", "none", 2)
        path("brand", "accent", 2.3) { p in
            p.move(to: pt(-42, -23))
            p.addLine(to: pt(-34, 37))
            p.addQuadCurve(to: pt(-24, 45), control: pt(-33, 45))
            p.addLine(to: pt(24, 45))
            p.addQuadCurve(to: pt(34, 37), control: pt(33, 45))
            p.addLine(to: pt(42, -23))
            p.closeSubpath()
        }
        path("soft", "accent", 2) { p in
            p.move(to: pt(-44, -23))
            p.addQuadCurve(to: pt(44, -23), control: pt(0, -39))
            p.addQuadCurve(to: pt(-44, -23), control: pt(0, -9))
            p.closeSubpath()
        }
        path("paper", "edge", 1.6) { p in
            p.move(to: pt(-33, -23))
            p.addQuadCurve(to: pt(33, -23), control: pt(0, -32))
            p.addQuadCurve(to: pt(-33, -23), control: pt(0, -15))
            p.closeSubpath()
        }
        path("none", "white", 2.3) { p in
            p.move(to: pt(-16, -6))
            p.addLine(to: pt(-12, 32))
        }
        path("none", "white", 2.3) { p in
            p.move(to: pt(16, -6))
            p.addLine(to: pt(12, 32))
        }
        path("none", "white", 2.3) { p in
            p.move(to: pt(0, -5))
            p.addLine(to: pt(0, 34))
        }
        let lid = 22 * (1 - stage(0.18, 0.95))
        rect(-45, -48 + lid, 90, 8, 4, "soft", "accent", 2)
        rect(-13, -55 + lid, 26, 8, 4, "brand", "accent", 1.4)
    }

    private func gate() {
        ellipse(-63, 47, 126, 8, "shadow", "none", 2)
        rect(-57, -39, 14, 85, 5, "brand", "none", 2)
        rect(43, -39, 14, 85, 5, "brand", "none", 2)
        rect(-57, -39, 114, 12, 5, "brand", "none", 2)
        let door = 15 * (1 - stage(0.18, 0.95))
        rect(-43 + door, -18, 28, 46, 6, "soft", "accent", 1.8)
        rect(15 - door, -18, 28, 46, 6, "soft", "accent", 1.8)
        path("none", "edge", 2.4) { p in
            p.move(to: pt(-10, 36))
            p.addLine(to: pt(10, 36))
        }
        path("none", "edge", 2.4) { p in
            p.move(to: pt(-6, 43))
            p.addLine(to: pt(6, 43))
        }
        path("none", "accent", 2) { p in
            p.move(to: pt(-34 + door, 3))
            p.addLine(to: pt(-24 + door, 3))
        }
        path("none", "accent", 2) { p in
            p.move(to: pt(24 - door, 3))
            p.addLine(to: pt(34 - door, 3))
        }
    }

    private func lensEmpty() {
        ellipse(-39, -39, 78, 78, "paper", "accent", 4)
        ellipse(-31, -31, 62, 62, "soft", "none", 2)
        path("none", "accent", 8) { p in
            p.move(to: pt(28, 28))
            p.addLine(to: pt(50, 50))
        }
        path("none", "edge", 2.5) { p in
            p.move(to: pt(-14, 0))
            p.addLine(to: pt(14, 0))
        }
        path("none", "edge", 2) { p in
            p.move(to: pt(-24, -8))
            p.addQuadCurve(to: pt(-7, -25), control: pt(-22, -23))
        }
    }

    private func blankContacts() {
        ellipse(-62, 45, 124, 8, "shadow", "none", 2)
        rect(-53, -48, 106, 96, 12, "paper", "accent", 2.3)
        rect(-53, -48, 19, 96, 9, "brand", "none", 2)
        rect(-63, -32, 22, 6, 3, "accent", "none", 2)
        rect(-63, -3, 22, 6, 3, "accent", "none", 2)
        rect(-63, 26, 22, 6, 3, "accent", "none", 2)
        faded(stage(0.12, 0.46)).ellipse(-16, -34, 52, 52, "soft", "edge", 1.8)
        ellipse(1, -25, 18, 18, "none", "accent", 2.3)
        path("none", "accent", 2.3) { p in
            p.move(to: pt(-7, 7))
            p.addCurve(to: pt(27, 7), control1: pt(-7, -5), control2: pt(27, -5))
        }
        faded(stage(0.195, 0.535)).rect(-12, 27, 44, 4, 2, "edge", "none", 2)
        faded(stage(0.27, 0.61)).rect(-3, 36, 26, 3, 1.5, "edge", "none", 2)
    }

    private func emptyTag() {
        path("paper", "accent", 2.6) { p in
            p.move(to: pt(-45, -33))
            p.addLine(to: pt(0, -33))
            p.addLine(to: pt(47, 12))
            p.addQuadCurve(to: pt(47, 21), control: pt(51, 16))
            p.addLine(to: pt(20, 47))
            p.addQuadCurve(to: pt(12, 47), control: pt(16, 51))
            p.addLine(to: pt(-45, -10))
            p.addQuadCurve(to: pt(-49, -19), control: pt(-49, -14))
            p.addLine(to: pt(-49, -28))
            p.addQuadCurve(to: pt(-45, -33), control: pt(-49, -33))
            p.closeSubpath()
        }
        ellipse(-34, -21, 12, 12, "soft", "none", 2)
        ellipse(-34, -21, 12, 12, "none", "accent", 2)
        path("none", "edge", 2) { p in
            p.move(to: pt(-10, -3))
            p.addLine(to: pt(17, 24))
        }
        path("none", "edge", 2) { p in
            p.move(to: pt(-2, -12))
            p.addLine(to: pt(24, 14))
        }
    }

    private func paperClip() {
        path("none", "accent", 5, trace: stage(0.12, 0.95)) { p in
            p.move(to: pt(-11, 24))
            p.addLine(to: pt(19, -6))
            p.addCurve(to: pt(-5, -30), control1: pt(36, -23), control2: pt(11, -46))
            p.addLine(to: pt(-34, -1))
            p.addCurve(to: pt(-7, 28), control1: pt(-53, 18), control2: pt(-25, 47))
            p.addLine(to: pt(21, 0))
            p.addCurve(to: pt(12, -9), control1: pt(27, -6), control2: pt(18, -15))
            p.addLine(to: pt(-14, 17))
        }
    }

    private func signalOff() {
        path("none", "accent", 4) { p in
            p.move(to: pt(-52, -15))
            p.addQuadCurve(to: pt(52, -15), control: pt(0, -57))
        }
        path("none", "accent", 4) { p in
            p.move(to: pt(-36, 2))
            p.addQuadCurve(to: pt(36, 2), control: pt(0, -27))
        }
        path("none", "accent", 4) { p in
            p.move(to: pt(-19, 20))
            p.addQuadCurve(to: pt(19, 20), control: pt(0, 4))
        }
        ellipse(-5, 27, 10, 10, "accent", "none", 2)
        path("none", "paper", 10, trace: stage(0.02, 0.86)) { p in
            p.move(to: pt(-39, -40))
            p.addLine(to: pt(39, 40))
        }
        path("none", "warn", 4.5, trace: stage(0.02, 0.86)) { p in
            p.move(to: pt(-39, -40))
            p.addLine(to: pt(39, 40))
        }
    }

    private func emptyRows() {
        ellipse(-61, 39, 122, 8, "shadow", "none", 2)
        rect(-61, -41, 122, 82, 12, "paper", "accent", 2.4)
        rect(-52, -32, 104, 13, 5, "soft", "none", 2)
        faded(stage(0.12, 0.46)).ellipse(-49, -11, 8, 8, "none", "edge", 1.4)
        faded(stage(0.195, 0.535)).rect(-34, -9, 64, 4, 2, "edge", "none", 2)
        faded(stage(0.27, 0.61)).ellipse(-49, 5, 8, 8, "none", "edge", 1.4)
        faded(stage(0.345, 0.685)).rect(-34, 7, 64, 4, 2, "edge", "none", 2)
        faded(stage(0.42, 0.76)).ellipse(-49, 21, 8, 8, "none", "edge", 1.4)
        faded(stage(0.495, 0.835)).rect(-34, 23, 64, 4, 2, "edge", "none", 2)
    }

    private func fingerprint() {
        ellipse(-39, -39, 78, 78, "paper", "accent", 2.1)
        path("none", "accent", 2.7, trace: stage(0.06, 1)) { p in
            p.move(to: pt(-25, 4))
            p.addLine(to: pt(-25, -1))
            p.addCurve(to: pt(0, -27), control1: pt(-25, -18), control2: pt(-14, -27))
            p.addCurve(to: pt(27, 4), control1: pt(17, -27), control2: pt(27, -13))
            p.addQuadCurve(to: pt(21, 26), control: pt(27, 17))
        }
        path("none", "accent", 2.7, trace: stage(0.17, 1)) { p in
            p.move(to: pt(-17, 21))
            p.addQuadCurve(to: pt(-13, -1), control: pt(-13, 10))
            p.addCurve(to: pt(16, -1), control1: pt(-13, -20), control2: pt(15, -21))
            p.addQuadCurve(to: pt(10, 29), control: pt(18, 14))
        }
        path("none", "accent", 2.7, trace: stage(0.28, 1)) { p in
            p.move(to: pt(-5, 30))
            p.addQuadCurve(to: pt(2, 1), control: pt(2, 15))
            p.addQuadCurve(to: pt(-2, -6), control: pt(2, -6))
        }
        path("none", "accent", 2.7, trace: stage(0.39, 1)) { p in
            p.move(to: pt(-26, 14))
            p.addQuadCurve(to: pt(-28, 23), control: pt(-26, 18))
        }
        path("none", "edge", 2, trace: stage(0.5, 1)) { p in
            p.move(to: pt(-17, -30))
            p.addQuadCurve(to: pt(17, -30), control: pt(0, -39))
        }
    }

    private func appTiles() {
        ellipse(-57, 47, 114, 8, "shadow", "none", 2)
        rect(-56, -47, 112, 94, 12, "paper", "accent", 2.3)
        rect(-46, -37, 92, 10, 4, "soft", "none", 2)
        faded(stage(0.12, 0.46)).rect(-40, -16, 22, 22, 5, "soft", "edge", 1.4)
        faded(stage(0.195, 0.535)).rect(-40, 14, 22, 22, 5, "soft", "edge", 1.4)
        faded(stage(0.27, 0.61)).rect(-10, -16, 22, 22, 5, "soft", "edge", 1.4)
        faded(stage(0.345, 0.685)).rect(-10, 14, 22, 22, 5, "soft", "edge", 1.4)
        faded(stage(0.42, 0.76)).rect(20, -16, 22, 22, 5, "soft", "edge", 1.4)
        faded(stage(0.495, 0.835)).rect(20, 14, 22, 22, 5, "soft", "edge", 1.4)
        rect(-10, -16, 22, 22, 5, "brand", "none", 2)
        rect(20, 14, 22, 22, 5, "brand", "none", 2)
    }

    private func bellSetting() {
        ellipse(-43, 44, 86, 7, "shadow", "none", 2)
        path("brand", "accent", 2.1) { p in
            p.move(to: pt(0, -42))
            p.addCurve(to: pt(-32, -9), control1: pt(-21, -42), control2: pt(-32, -27))
            p.addLine(to: pt(-32, 4))
            p.addQuadCurve(to: pt(-45, 27), control: pt(-33, 18))
            p.addLine(to: pt(45, 27))
            p.addQuadCurve(to: pt(32, 4), control: pt(33, 18))
            p.addLine(to: pt(32, -9))
            p.addCurve(to: pt(0, -42), control1: pt(32, -27), control2: pt(21, -42))
            p.closeSubpath()
        }
        path("none", "white", 2) { p in
            p.move(to: pt(-21, -8))
            p.addQuadCurve(to: pt(-4, -32), control: pt(-21, -29))
        }
        ellipse(-12, 29, 24, 16, "accent", "none", 2)
        rect(-5, -50, 10, 11, 5, "accent", "none", 2)
    }

    private func togglePanel() {
        rect(-42, -36, 84, 72, 11, "paper", "accent", 2.1)
        rect(-30, -24, 30, 5, 2.5, "edge", "none", 2)
        rect(9, -29, 22, 14, 7, "brand", "none", 2)
        ellipse(22 - 11 * (1 - stage(0.18, 0.66)), -27, 10, 10, "white", "none", 2)
        rect(-30, 0, 25, 5, 2.5, "edge", "none", 2)
        rect(9, -5, 22, 14, 7, "soft", "edge", 1.3)
        ellipse(11 + 11 * (1 - stage(0.38, 0.95)), -3, 10, 10, "muted", "none", 2)
        rect(-30, 21, 35, 4, 2, "edge", "none", 2)
    }
}
