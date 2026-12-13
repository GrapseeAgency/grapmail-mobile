import SwiftUI

// MARK: - Inbox Zero
//
// The primary Inbox with no messages after a load that answered -- never
// while loading, never over an error, never offline (MailboxView decides
// when; every other empty folder keeps MailStateBlock's own wording).
//
// The shared native vector scene depicts a visibly empty inbox tray and a
// completion mark, without messages, unrelated suns, or indefinite motion.
//
// Motion: one finite 1.6 s narrative and then the timeline pauses for good,
// the same "arrive, then hold" rule ArtScene follows. Under Reduce Motion
// the final frame is drawn at once. The confetti is the first Inbox Zero of
// the day only (per account), only when something was handled today (N > 0),
// never under Reduce Motion, and is part of the same entrance, so it is gone
// when the scene holds. An Inbox Zero that cannot celebrate (N == 0, Reduce
// Motion) does not use up the day's confetti.

struct InboxZeroView: View {
    /// Messages archived / trashed / reported / snoozed today on this device.
    let handledToday: Int
    /// Whose day it is (the once-a-day confetti is per account).
    var account: String? = nil

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var arrived = false
    @State private var confetti = false
    /// 260 pt wide at the default text size, growing a little with it.
    @ScaledMetric(relativeTo: .title2) private var artWidth: CGFloat = 260

    private var detail: String {
        switch handledToday {
        case 0: return String(localized: "Nothing waiting for you.", comment: "Inbox Zero detail when nothing was handled today")
        case 1: return String(localized: "You handled 1 email today.", comment: "Inbox Zero detail")
        default: return String(localized: "You handled \(handledToday) emails today.", comment: "Inbox Zero detail; number of emails archived, deleted or moved today")
        }
    }

    var body: some View {
        // As designed when it fits; scrolls at the accessibility sizes or in
        // a short window (landscape phone, Split View) instead of clipping.
        ViewThatFits(in: .vertical) {
            content
            ScrollView { content }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .onAppear {
            if reduceMotion {
                arrived = true
                confetti = false
            } else {
                // `&&` short-circuits: nothing handled means the day's
                // confetti is not taken.
                confetti = handledToday > 0 && MailHandledToday.takeConfetti(account: account)
                withAnimation(GMMotion.emphasizedDecelerate(0.45)) { arrived = true }
            }
        }
    }

    private var content: some View {
        let width = min(artWidth, 340)
        return VStack(spacing: 12) {
            InboxZeroArt(confetti: confetti && !reduceMotion, clearing: handledToday > 0)
                .frame(width: width, height: width / 2)
                .accessibilityHidden(true)
            Text("All clear", comment: "Inbox Zero headline")
                .gmFont(22, .bold)
                .foregroundColor(GM.textPrimary)
                .multilineTextAlignment(.center)
                .fixedSize(horizontal: false, vertical: true)
                .accessibilityAddTraits(.isHeader)
            Text(detail)
                .gmFont(15)
                .foregroundColor(GM.textSecondary)
                .multilineTextAlignment(.center)
                .fixedSize(horizontal: false, vertical: true)
        }
        .opacity(arrived ? 1 : 0)
        .scaleEffect(arrived ? 1 : 0.96)
        .offset(y: arrived ? 0 : 10)
        .frame(maxWidth: 380)
        .padding(.horizontal, 24)
        .padding(.top, 16)
        // Clear of the floating bottom controls.
        .padding(.bottom, 16 + MailBottomControls.clearance / 2)
        .frame(maxWidth: .infinity)
        .accessibilityElement(children: .combine)
        .accessibilityIdentifier("mail-inbox-zero")
    }
}

// MARK: - The illustration

private struct InboxZeroArt: View {
    let confetti: Bool
    let clearing: Bool

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var start: Date?
    @State private var settled = false

    static let settle: Double = Art.narrativeSeconds

    var body: some View {
        TimelineView(.animation(minimumInterval: 1.0 / 30.0, paused: settled || reduceMotion)) { timeline in
            Canvas { ctx, size in
                let elapsed: Double = {
                    if reduceMotion || settled { return Self.settle }
                    guard let start else { return 0 }
                    return min(Self.settle, max(0, timeline.date.timeIntervalSince(start)))
                }()
                InboxZeroDraw.scene(ctx, size, elapsed, confetti: confetti && !reduceMotion,
                                    clearing: clearing, pal: InboxZeroPalette.current)
            }
        }
        .task {
            start = Date()
            settled = reduceMotion
            guard !reduceMotion else { return }
            do { try await Task.sleep(nanoseconds: UInt64((Self.settle + 0.05) * 1_000_000_000)) }
            catch { return }
            settled = true
        }
        .onChange(of: reduceMotion) { reduced in
            if reduced { settled = true }
        }
    }
}

private struct InboxZeroPalette {
    let top: Color
    let bottom: Color
    let solid: Color
    let card: Color
    let infoFill: Color
    let successInk: Color
    let star: Color
    let danger: Color

    static var current: InboxZeroPalette {
        InboxZeroPalette(top: GM.primaryTop, bottom: GM.primaryBottom, solid: GM.primarySolid,
                         card: GM.card, infoFill: GM.infoFill, successInk: GM.successInk,
                         star: GM.star, danger: GM.error)
    }
}

private enum InboxZeroDraw {
    static func scene(_ ctx: GraphicsContext, _ size: CGSize, _ t: Double, confetti: Bool,
                      clearing: Bool, pal: InboxZeroPalette) {
        let w = size.width, h = size.height
        let progress = min(1, max(0, t / InboxZeroArt.settle))
        MeaningfulArt.draw("inbox_zero", ctx, size, progress: CGFloat(progress), clearing: clearing)

        // First Inbox Zero of the day: a light fall of confetti that is gone
        // by the time the scene holds.
        guard confetti else { return }
        let fall = t / InboxZeroArt.settle
        guard fall < 1 else { return }
        let colors = [pal.solid, pal.successInk, pal.star, pal.danger.opacity(0.7)]
        for i in 0..<14 {
            let seed = Double(i)
            let x = w * CGFloat(0.06 + (seed * 0.0714).truncatingRemainder(dividingBy: 0.9))
                + CGFloat(sin(fall * 6 + seed)) * w * 0.015
            let speed = 0.75 + (seed * 0.37).truncatingRemainder(dividingBy: 0.45)
            let y = -h * 0.08 + h * 1.1 * CGFloat(min(1, fall * speed))
            let s = h * 0.03
            var piece = ctx
            piece.opacity = max(0, 1 - fall * fall)
            piece.translateBy(x: x, y: y)
            piece.rotate(by: .radians(fall * 5 + seed))
            let rect = CGRect(x: -s / 2, y: -s / 3, width: s, height: s * 0.66)
            if i % 2 == 0 {
                piece.fill(Path(roundedRect: rect, cornerRadius: s * 0.2), with: .color(colors[i % colors.count]))
            } else {
                piece.fill(Path(ellipseIn: rect), with: .color(colors[i % colors.count]))
            }
        }
    }
}
