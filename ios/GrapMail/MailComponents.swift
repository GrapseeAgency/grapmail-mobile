import Foundation
import SwiftUI
import UIKit

/// Mailbox sector — the parts every mail screen is assembled from.
///
/// Kept dumb on purpose: none of these fetch, and none hold state that belongs
/// to a screen. The two pieces of logic they do carry are the badge rule and the
/// time format, because both are claims about the data and belong in one place
/// rather than in twenty call sites where they can quietly disagree.
enum MailUI {

    // The avatar disc's colour for a sender, `MailUI.tint(address:display:)`,
    // moved to Avatar.swift in Round 8 (docs/design/round8-spec.md §1.6). It is
    // now GrapMail's own ten-hue ramp (`GM.avatarRamp`, Theme.swift) picked by
    // FNV-1a 32 over the normalised address, mod 10 — the same slot on Android,
    // iOS and web — instead of the old 31-multiplier accumulator, which only
    // the two native apps shared. Nothing here picks a colour of its own, which
    // keeps this file inside the no-literals gate.
}

// ── the badge rule ───────────────────────────────────────────────────────────

/// A count, or nothing.
///
/// `nil` means the server did not answer this box — `/stats` reports exactly five
/// of them (`grapmail.ts:664-668`), so Starred, Archive and All Mail are always
/// `nil`. Drawing `0` there would claim the folder is empty when the truth is
/// that nobody was asked. Same rule that made the security hub's unknown verdict
/// render as "couldn't load" instead of "Off".
struct CountBadge: View {
    let count: Int?
    var max: Int = 99

    var body: some View {
        // A zero is not a count, it is the absence of one, and a row of "0"
        // pills pulls the eye to nothing. Only a positive number earns a badge.
        if let count, count > 0 {
            Text(count > max ? "\(max)+" : "\(count)")
                .gmFont(11, .semibold)
                // Text on a soft fill: the text token, which lifts to the
                // periwinkle in dark (cobalt text on #232327 is under 4.5:1).
                .foregroundColor(GM.primaryText)
                .padding(.horizontal, 7).padding(.vertical, 1)
                .background(Capsule().fill(GM.softFill))
        }
    }
}

/// The unread pill on the Mail tab and the drawer's inbox row.
struct UnreadPill: View {
    let count: Int
    var body: some View {
        if count > 0 {
            Text("\(count)")
                .gmFont(11, .bold)
                .foregroundColor(GM.onPrimary)
                .padding(.horizontal, 7).padding(.vertical, 2)
                .background(Capsule().fill(GM.primarySolid))
        }
    }
}

// ── sender identity ──────────────────────────────────────────────────────────

/// A sender's avatar: their GrapMail photo or verified brand logo when there is
/// one, otherwise their initials on a stable GrapMail hue.
///
/// The drawing is `GMAvatarView` (Avatar.swift, round8-spec §1.6); this keeps
/// the name and the shape every caller already uses. The initials come from
/// the display name when there is one and from the address's local part when
/// there is not — never from the address's first character, which would render
/// every `@grapsee.com` sender under the same letter. Inside a row it is
/// decorative: the row already names the sender.
struct SenderAvatar: View, Equatable {
    let display: String
    let address: String
    var size: CGFloat = 40

    static func == (lhs: SenderAvatar, rhs: SenderAvatar) -> Bool {
        lhs.display == rhs.display && lhs.address == rhs.address && lhs.size == rhs.size
    }

    var body: some View {
        GMAvatarView(name: display, address: address, size: size)
    }
}

// ── time ─────────────────────────────────────────────────────────────────────

enum MailTime {
    /**
     * The row's timestamp, formatted the way the reference does it: a clock time
     * for today, the word "Yesterday" for yesterday, a short date before that.
     *
     * Returns nil when there is no trustworthy instant. A row that cannot know
     * when the message arrived shows no time rather than a plausible one — the
     * list is ordered by time, so an invented timestamp would also invent the
     * order.
     */
    static func short(_ iso: String?, now: Date = Date()) -> String? {
        guard let raw = iso, !raw.isEmpty else { return nil }
        // Mail settings → time zone and date order, when the account chose them;
        // this device's own otherwise.
        let display = MailDisplay.shared
        let zone = display.zone
        let order = display.dateFormat
        let nowMinute = Int(now.timeIntervalSince1970 / 60)
        let key = "\(zone.identifier)\u{0}\(order)\u{0}\(raw)\u{0}\(nowMinute)" as NSString
        if let cached = formattedTimes.object(forKey: key) {
            return cached as String
        }
        guard let date = parse(raw) else { return nil }
        var cal = Calendar.current
        cal.timeZone = zone
        let result: String
        if cal.isDate(date, inSameDayAs: now) {
            result = fmt("h:mm a", date, zone)
        } else if let yesterday = cal.date(byAdding: .day, value: -1, to: now),
           cal.isDate(date, inSameDayAs: yesterday) {
            result = String(localized: "Yesterday")
        } else if cal.component(.year, from: date) == cal.component(.year, from: now) {
            result = fmt(sameYearPattern(order), date, zone)
        } else {
            result = fmt(olderPattern(order), date, zone)
        }
        formattedTimes.setObject(result as NSString, forKey: key)
        return result
    }

    // The three orders Mail settings offers, matching its own examples
    // ("25/10/26", "10/25/26", "2026-10-25") and the website's list.
    private static func sameYearPattern(_ order: String) -> String {
        switch order {
        case "dmy": return "d MMM"
        case "ymd": return "MM-dd"
        default: return "MMM d"
        }
    }

    private static func olderPattern(_ order: String) -> String {
        switch order {
        case "dmy": return "dd/MM/yy"
        case "mdy": return "MM/dd/yy"
        case "ymd": return "yyyy-MM-dd"
        default: return "MMM d, yyyy"
        }
    }

    private static let formattedTimes: NSCache<NSString, NSString> = {
        let cache = NSCache<NSString, NSString>()
        cache.countLimit = 2_048
        return cache
    }()

    /// The full date a message body needs. Falls back to the raw string rather
    /// than a fabricated date: showing "Jan 1, 1970" for an unparseable instant
    /// would present a wrong date as a fact about someone's mail.
    static func full(_ iso: String?) -> String? {
        guard let raw = iso, !raw.isEmpty else { return nil }
        guard let date = parse(raw) else { return raw }
        let display = MailDisplay.shared
        if display.dateFormat.isEmpty {
            return fmt("EEEE, MMMM d, yyyy 'at' h:mm a", date, display.zone)
        }
        // The chosen date order, then the clock in the person's own 12/24-hour
        // form -- no English "at" spliced between them.
        let clock = DateFormatter.dateFormat(fromTemplate: "jmm", options: 0, locale: .autoupdatingCurrent) ?? "HH:mm"
        return fmt(olderPattern(display.dateFormat) + " " + clock, date, display.zone)
    }

    private static let parsers = [
            "yyyy-MM-dd'T'HH:mm:ss.SSSZZZZZ", "yyyy-MM-dd'T'HH:mm:ssZZZZZ",
            "yyyy-MM-dd'T'HH:mm:ss'Z'", "yyyy-MM-dd'T'HH:mm:ssZ",
            "yyyy-MM-dd HH:mm:ss",
    ].map { makeFormatter($0, lenient: true) }

    /// Display formatters, keyed by the pattern names used above. They speak
    /// the person's language (month names, AM/PM words, digits) and follow
    /// their 12/24-hour choice; only the parsers stay on the fixed POSIX locale.
    private static let formatters = Dictionary(uniqueKeysWithValues: [
        "h:mm a", "MMM d", "MMM d, yyyy", "EEEE, MMMM d, yyyy 'at' h:mm a",
    ].map { ($0, makeDisplayFormatter($0, zone: .autoupdatingCurrent)) })

    private static let parsedDates: NSCache<NSString, NSDate> = {
        let cache = NSCache<NSString, NSDate>()
        cache.countLimit = 1_024
        return cache
    }()

    private static func parse(_ iso: String?) -> Date? {
        guard let iso, !iso.isEmpty else { return nil }
        // Zone-less timestamps are parsed in the current local zone.
        let key = "\(TimeZone.current.identifier)\u{0}\(iso)" as NSString
        if let cached = parsedDates.object(forKey: key) { return cached as Date }
        for parser in parsers {
            if let date = parser.date(from: iso) {
                parsedDates.setObject(date as NSDate, forKey: key)
                return date
            }
        }
        let iso8601 = ISO8601DateFormatter()
        iso8601.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        let date = iso8601.date(from: iso) ?? ISO8601DateFormatter().date(from: iso)
        if let date { parsedDates.setObject(date as NSDate, forKey: key) }
        return date
    }

    private static func makeFormatter(_ pattern: String, lenient: Bool = false) -> DateFormatter {
        let f = DateFormatter()
        // Fixed-format parsing: POSIX, so the device's 12/24-hour override and
        // calendar can never change how a server timestamp is read.
        f.locale = Locale(identifier: "en_US_POSIX")
        f.dateFormat = pattern
        f.timeZone = .autoupdatingCurrent
        f.isLenient = lenient
        return f
    }

    /// A formatter for SHOWING a date. The default patterns become locale
    /// templates (so Arabic, Japanese, German... get their own order and
    /// words, and a 24-hour phone gets 24-hour times); an explicit order the
    /// person picked in Mail settings keeps its order, with localized names.
    private static func makeDisplayFormatter(_ pattern: String, zone: TimeZone) -> DateFormatter {
        let f = DateFormatter()
        f.locale = .autoupdatingCurrent
        f.timeZone = zone
        switch pattern {
        case "h:mm a": f.setLocalizedDateFormatFromTemplate("jmm")
        case "MMM d": f.setLocalizedDateFormatFromTemplate("MMMd")
        case "MMM d, yyyy": f.setLocalizedDateFormatFromTemplate("yMMMd")
        case "EEEE, MMMM d, yyyy 'at' h:mm a":
            f.dateStyle = .full
            f.timeStyle = .short
        default: f.dateFormat = pattern
        }
        return f
    }

    private static let zonedFormatters: NSCache<NSString, DateFormatter> = {
        let cache = NSCache<NSString, DateFormatter>()
        cache.countLimit = 64
        return cache
    }()

    private static func fmt(_ pattern: String, _ date: Date, _ zone: TimeZone = .autoupdatingCurrent) -> String {
        if zone == .autoupdatingCurrent {
            return (formatters[pattern] ?? makeDisplayFormatter(pattern, zone: zone)).string(from: date)
        }
        let key = "\(zone.identifier)\u{0}\(pattern)" as NSString
        let formatter = zonedFormatters.object(forKey: key) ?? {
            let f = makeDisplayFormatter(pattern, zone: zone)
            zonedFormatters.setObject(f, forKey: key)
            return f
        }()
        return formatter.string(from: date)
    }
}

// ── the row ──────────────────────────────────────────────────────────────────

/// One message in the list.
///
/// The unread dot, the star and the attachment glyph all come from `publicRow`;
/// none is inferred. `isE2eEncrypted` is shown too, because a lock is the only
/// honest signal that the body will not open here.
struct MessageRow: View, Equatable {
    let message: MailMessage
    let selecting: Bool
    let selected: Bool
    let onSelect: () -> Void
    let onOpen: () -> Void
    let onStar: () -> Void
    /// Mail settings → list density and date display. Observed, so the row redraws
    /// the moment either changes rather than on the next scroll.
    // Internal, not private: a private stored property would make the
    // memberwise initializer private and break every caller in other files.
    @ObservedObject var display = MailDisplay.shared
    /// Whether a long press picks the row. The mailbox list turns it off while
    /// nothing is picked, because there the long press opens the row's context
    /// menu (MailRowPreview.swift), whose "Select" item is the way into
    /// multi-select. Defaulted, so every other caller keeps today's behaviour.
    var longPressSelects = true
    /// A fresh sign-in code in this message (MailboxInsights.freshCode: the
    /// last 60 minutes, never sealed mail), drawn as a "Copy 482913" chip
    /// beside the preview. nil -- the default for every other caller -- draws
    /// nothing. The caller decides freshness so the row stays dumb.
    var signInCode: String? = nil
    /// The chip's copy. Runs instead of opening the message.
    var onCopyCode: (() -> Void)? = nil
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    static func == (lhs: MessageRow, rhs: MessageRow) -> Bool {
        lhs.message.id == rhs.message.id &&
        lhs.message.isRead == rhs.message.isRead &&
        lhs.message.isStarred == rhs.message.isStarred &&
        lhs.message.hasAttachments == rhs.message.hasAttachments &&
        lhs.message.isE2eEncrypted == rhs.message.isE2eEncrypted &&
        lhs.message.readReceiptStatus == rhs.message.readReceiptStatus &&
        lhs.message.from?.display == rhs.message.from?.display &&
        lhs.message.from?.address == rhs.message.from?.address &&
        lhs.message.subject == rhs.message.subject &&
        lhs.message.snippet == rhs.message.snippet &&
        lhs.message.createdAt == rhs.message.createdAt &&
        lhs.selecting == rhs.selecting && lhs.selected == rhs.selected &&
        lhs.longPressSelects == rhs.longPressSelects &&
        lhs.signInCode == rhs.signInCode
    }

    private var unread: Bool { !message.isRead }

    /// Keep the sender disc aligned to the original compact mail-row geometry.
    private let avatarSize: CGFloat = 44
    /// iPad / Mac pointer over the row: the same `selectedRow` tint the web
    /// uses for a hovered row (round8-spec §1.4).
    @State private var hovering = false

    var body: some View {
        rowLayout
        .padding(.horizontal, 12).padding(.vertical, display.compact ? 4 : 6)
        // The multi-select row tint (round8-spec §1.4 `selectedRow`).
        .background(selected || hovering ? GM.selectedRow : Color.clear)
        .contentShape(Rectangle())
        .onHover { hovering = $0 }
        .onTapGesture { selecting ? onSelect() : onOpen() }
        // No gesture at all (nil) when the context menu owns the long press:
        // an attached long-press gesture would fire alongside it or swallow it.
        .gesture(longPressSelects ? LongPressGesture().onEnded { _ in onSelect() } : nil)
        .accessibilityIdentifier(selecting ? "mail-row-select" : "mail-row")
    }

    @ViewBuilder private var rowLayout: some View {
        // Only the available width can force the alternate layout.
        ViewThatFits(in: .horizontal) {
            inlineRow.frame(minWidth: 264, idealWidth: 264, maxWidth: .infinity)
            narrowInlineRow.frame(minWidth: 220, idealWidth: 220, maxWidth: .infinity)
            stackedRow
        }
    }

    private var avatar: some View {
        SenderAvatar(display: message.from?.display ?? "",
                     address: message.from?.address ?? "",
                     size: min(avatarSize, 60))
    }

    private var inlineRow: some View {
        HStack(alignment: .top, spacing: 10) {
            selectBox
            avatar
            textColumn(stacked: false)
            VStack(alignment: .trailing, spacing: 0) {
                timeLine.frame(maxWidth: 82, alignment: .trailing)
                attachmentAndStar
            }
            .frame(minWidth: 44, alignment: .trailing)
        }
    }

    private var narrowInlineRow: some View {
        HStack(alignment: .top, spacing: 5) {
            selectBox
            SenderAvatar(display: message.from?.display ?? "",
                         address: message.from?.address ?? "",
                         size: 36)
            textColumn(stacked: false)
            VStack(alignment: .trailing, spacing: 0) {
                timeLine.frame(maxWidth: 64, alignment: .trailing)
                attachmentAndStar
            }
            .frame(minWidth: 44, alignment: .trailing)
        }
    }

    private var stackedRow: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(alignment: .center, spacing: 10) {
                selectBox
                avatar
                Spacer(minLength: 8)
                timeLine
                attachmentAndStar
            }
            textColumn(stacked: true)
                .frame(maxWidth: .infinity, alignment: .leading)
        }
    }

    @ViewBuilder private var selectBox: some View {
        if selecting {
            GrapInterfaceIcon(selected ? "checkmark.square.fill" : "square")
                .foregroundColor(selected ? GM.primaryText : GM.textTertiary)
                .gmFont(20, maxSize: 32)

                // Spoken as a state, not as "checkmark square fill".
                .accessibilityLabel(selected
                    ? Text("Selected",
                           comment: "VoiceOver: this message is picked in multi-select")
                    : Text("Not selected",
                           comment: "VoiceOver: this message is not picked in multi-select"))
        }
    }

    /// The code chip is offered only where the preview line is drawn (the
    /// compact density hides it), never while picking rows, and never on
    /// sealed mail.
    private var chipCode: String? {
        guard let signInCode, onCopyCode != nil, !display.compact, !selecting,
              !message.isE2eEncrypted else { return nil }
        return signInCode
    }

    private func textColumn(stacked: Bool) -> some View {
        VStack(alignment: .leading, spacing: 1) {
            HStack(alignment: .firstTextBaseline) {
                // `display` is non-optional on MailPerson — the type already
                // folds name-over-address — so the question is whether it
                // said anything at all, not whether the field exists.
                Text(message.from.flatMap { $0.display.nilIfBlank() } ?? String(localized: "Unknown sender"))
                    .font(.subheadline.weight(unread ? .semibold : .medium))
                    .foregroundColor(GM.textPrimary)
                    .lineLimit(1)
                Spacer(minLength: 8)
            }
            Text(message.subjectOrNone)
                .gmFont(14, unread ? .medium : .regular)
                .foregroundColor(GM.textPrimary)
                .lineLimit(1)
            let previewLayout = stacked
                ? AnyLayout(VStackLayout(alignment: .leading, spacing: 4))
                : AnyLayout(HStackLayout(alignment: .center, spacing: 4))
            previewLayout {
                // Compact drops the preview line, so more messages fit.
                if !display.compact, let snippet = message.snippet, !snippet.isEmpty {
                    Text(snippet).gmFont(13).foregroundColor(GM.textSecondary)
                        .lineLimit(1)
                }
                if let code = chipCode {
                    codeChip(code)
                }
                if message.isE2eEncrypted {
                    Text("· encrypted").gmFont(11).foregroundColor(GM.successInk).lineLimit(1)
                }
                // Server read-receipt status, present only on sent-list rows (routes/grapmail-sent-receipts.ts).
                if message.direction == "outbound", message.readReceiptStatus == "read" {
                    Text("· read").gmFont(11).foregroundColor(GM.successInk).lineLimit(1)
                } else if message.direction == "outbound", message.readReceiptStatus == "requested" {
                    Text("· receipt requested").gmFont(11).foregroundColor(GM.textTertiary).lineLimit(1)
                }
            }
        }
    }

    /// "Copy 482913": a Button, so a tap lands here and never reaches the
    /// row's open gesture. The copy goes through SignInCodePasteboard (local
    /// only, expiring, with its success haptic) in the caller.
    private func codeChip(_ code: String) -> some View {
        Button {
            onCopyCode?()
        } label: {
            HStack(spacing: 4) {
                GrapInterfaceIcon("doc.on.doc", size: 10, maximumSize: 18)
                    .accessibilityHidden(true)
                Text("Copy \(code)", comment: "Inbox row chip that copies a sign-in code; the argument is the code")
                    .monospacedDigit()
                    .gmFont(12, .semibold)
                    .lineLimit(1)
            }
            .foregroundColor(GM.primaryText)
            .padding(.horizontal, 9).padding(.vertical, 4)
            .background(Capsule().fill(GM.softFill))
            .overlay(Capsule().strokeBorder(GM.primaryText.opacity(0.35)))
            .fixedSize()
            .padding(.vertical, 2)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .layoutPriority(1)
        .accessibilityLabel(Text("Copy sign-in code", comment: "VoiceOver label of the inbox row's code chip"))
        .accessibilityIdentifier("mail-row-code")
    }

    private var timeLine: some View {
        HStack(spacing: 5) {
            if unread {
                // Fades and shrinks out when the message is read, and
                // back in when it is marked unread (Motion.swift).
                Circle().fill(GM.primarySolid).frame(width: 6, height: 6)
                    .transition(.opacity.combined(with: .scale(scale: 0.4)))
            }
            if let time = MailTime.short(message.createdAt) {
                Text(time).gmFont(12).foregroundColor(GM.textTertiary)
                    .lineLimit(1)
            }
        }
        // Keyed on `unread`, so only a real read/unread change on a row
        // already on screen animates -- never a first appearance or a
        // row scrolling in.
        .animation(GMMotion.gated(GMMotion.standard(GMMotion.medium), reduced: reduceMotion), value: unread)
    }

    private var attachmentAndStar: some View {
        HStack(spacing: 5) {
            if message.hasAttachments {
                GrapInterfaceIcon("paperclip", size: 12, maximumSize: 20)
                    .foregroundColor(GM.textTertiary)
            }
            Button(action: onStar) {
                RowStarGlyph(starred: message.isStarred)
                    .frame(width: 44, height: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            // Two Texts, not a ternary of literals: a ternary is a plain
            // String, which VoiceOver would read untranslated.
            .accessibilityLabel(message.isStarred ? Text("Unstar") : Text("Star"))
        }
    }
}

/// The row's star glyph. Starring pops it 1 → 1.3 → 1 (120 ms out, a settle
/// spring back) while the colour fades in over 220 ms; un-starring dips it to
/// 0.85 and back (110 + 170 ms). Android's `Mail.kt` star, same numbers.
///
/// Only a real toggle moves it: `onChange` never fires on first appearance,
/// and a row scrolling into view is a fresh view with its own resting state.
/// Reduce Motion shows the end state at once.
private struct RowStarGlyph: View {
    let starred: Bool
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var scale: CGFloat = 1

    var body: some View {
        ZStack {
            GrapInterfaceIcon("star")
                .foregroundColor(GM.textSecondary)
                .opacity(starred ? 0 : 1)
            GrapInterfaceIcon("star.fill")
                .foregroundColor(GM.star)
                .opacity(starred ? 1 : 0)
        }
        // Capped: the glyph sits in a fixed 44 pt hit square.
        .gmFont(16, maxSize: 26)
        .scaleEffect(scale)
        .animation(GMMotion.gated(GMMotion.standard(GMMotion.medium), reduced: reduceMotion), value: starred)
        .onChange(of: starred) { now in
            guard !reduceMotion else { scale = 1; return }
            if now {
                GMMotion.twoStep(GMMotion.emphasizedDecelerate(0.12), after: 0.12, { scale = 1.3 },
                                 then: GMMotion.settle) { scale = 1 }
            } else {
                GMMotion.twoStep(GMMotion.standard(0.11), after: 0.11, { scale = 0.85 },
                                 then: GMMotion.standard(0.17)) { scale = 1 }
            }
        }
    }
}

// ── header pieces ────────────────────────────────────────────────────────────

// The time-of-day greeting view lived here and was removed: nothing composed
// it — the home header is the drawer menu, the search field and the account
// avatar, which is the whole Gmail pattern and all the chrome a mail list
// needs. Decorative filler above the list pushes every row down on a screen
// the user opens to read mail. If a greeting is ever wanted again it must earn
// its place with content, not take it by default.
//
// It came back on those terms: `InboxBriefCard` (InboxBriefCard.swift) is a
// greeting that carries content -- what needs a reply, what is arriving, which
// codes are fresh -- scrolls away with the list, and can be dismissed.

/// A pill in the label strip. Selected pills take the label's own colour, which
/// is why the server stores it rather than the client picking one.
///
/// Not a control, and deliberately so — the same rule Android applies in
/// `Mail.kt`. A label cannot filter this list: the rows the listing returns
/// carry no label field (`MailMessage`), and the route takes no label query
/// beyond `box`, `q`, `page`, `pageSize`. Drawing a chip that asks to be tapped
/// and then doing nothing is the failure this sector was told not to ship, so
/// the chip reports what is real — the name and the unread count — and takes no
/// tap.
struct LabelChip: View {
    let label: String
    let count: Int?
    let color: Color
    let selected: Bool

    var body: some View {
        HStack(spacing: 7) {
            Circle().fill(color).frame(width: 8, height: 8)
            Text(label).gmFont(13, .medium)
                .foregroundColor(selected ? color : GM.textPrimary)
                .lineLimit(1)
            if let count {
                Text("\(count)").gmFont(12).foregroundColor(GM.textSecondary)
            }
        }
        .padding(.horizontal, 12).padding(.vertical, 7)
        .background(Capsule().fill(selected ? color.opacity(0.16) : GM.softFill))
        .overlay(Capsule().strokeBorder(selected ? color : Color.clear, lineWidth: 1))
    }
}

/// The floating compose button. Its identifier is what the CI walk taps — a
/// floating button found by coordinates is a walk that breaks whenever the list
/// scrolls.
///
/// Its fill is the signature gradient (round8-spec §1.3 — one of the few brand
/// moments) with the cobalt-tinted level-2 shadow in light and none in dark
/// (§1.9). The shape and size are unchanged.
struct MailFab: View {
    let onClick: () -> Void
    var expanded = true

    var body: some View {
        Button(action: onClick) {
            ViewThatFits(in: .horizontal) {
                if expanded {
                    label(showTitle: true)
                }
                label(showTitle: false)
            }
            .background(RoundedRectangle(cornerRadius: 24, style: .continuous).fill(Color.signatureGradient))
            .gmElevation(.level2Brand)
        }
        .buttonStyle(.plain)
        .accessibilityLabel("Compose")
        .accessibilityShowsLargeContentViewer {
            Label { Text("Compose") } icon: { GrapInterfaceIcon("pencil") }
        }
        .accessibilityIdentifier("mail-compose")
    }

    private func label(showTitle: Bool) -> some View {
        HStack(spacing: 10) {
            GrapInterfaceIcon("pencil", size: 17, maximumSize: 24).frame(minWidth: 20)
            if showTitle {
                Text("Compose").gmFont(16, .semibold, maxSize: 24)
                    .fixedSize(horizontal: true, vertical: false)
            }
        }
        .foregroundColor(GM.onPrimary)
        .padding(.horizontal, showTitle ? 20 : 14)
        .frame(minHeight: 48)
    }
}

// ── selection toolbar ────────────────────────────────────────────────────────

/// One action in the selection toolbar: glyph above its own word, as the
/// reference draws it.
struct ToolAction: View {
    let icon: String
    /// A resource so the literal at each call site is extracted into the
    /// String Catalog (`label: "Mark read"` reads exactly as before).
    let label: LocalizedStringResource
    let onClick: () -> Void

    @Environment(\.dynamicTypeSize) private var dts

    var body: some View {
        Button(action: onClick) {
            VStack(spacing: 4) {
                GrapInterfaceIcon(icon, size: 18, maximumSize: 28).foregroundColor(GM.textPrimary)
                Text(label).gmFont(11, maxSize: 22).foregroundColor(GM.textPrimary)
                    // One line: when the words do not all fit across, the bar
                    // scrolls (SelectionToolbar) instead of breaking a word.
                    .lineLimit(1)
            }
            .frame(maxWidth: .infinity)
            // In the scrolling bar of the accessibility sizes each action keeps
            // a width its word can sit in.
            .frame(minWidth: dts.isAccessibilitySize ? 84 : 44)
            .padding(.vertical, 8)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityShowsLargeContentViewer {
            Label { Text(label) } icon: { GrapInterfaceIcon(icon) }
        }
    }
}

/// The bar that replaces the header while messages are picked.
struct SelectionToolbar: View {
    let count: Int
    let onClose: () -> Void
    let onArchive: () -> Void
    let onDelete: () -> Void
    let onMove: () -> Void
    let onLabel: () -> Void
    /// Selection-scoped read state, the web's bulk-bar pair. The model's act()
    /// and applyLocally already handled `.read`/`.unread` — only the buttons
    /// were missing, which made the unread count a one-way number.
    let onMarkRead: () -> Void
    let onMarkUnread: () -> Void
    let onMore: () -> Void
    /// Whether every row on screen is picked, and the control that flips it.
    /// `MailboxModel.selectAll()` existed with no caller, so picking a whole
    /// folder - empty Trash above all - meant tapping every row.
    let allSelected: Bool
    let onSelectAll: () -> Void
    /// The "Sender" action, offered only while the screener queue is open — the
    /// same rule Android applies in `Mail.kt`. Every other box's mail has already
    /// been delivered, so deciding its sender would be a rule about a message that
    /// needs none, and a toolbar item that opens a sheet of inapplicable actions is
    /// a control aimed at nothing.
    var onSender: (() -> Void)? = nil

    @Environment(\.dynamicTypeSize) private var dts

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 12) {
                Button(action: onClose) {
                    GrapInterfaceIcon("xmark", size: 16, maximumSize: 26)
                        .foregroundColor(GM.textPrimary)
                        .frame(minWidth: 44, minHeight: 44)
                        .contentShape(Rectangle())
                }.buttonStyle(.plain)
                .accessibilityLabel(Text("Close"))
                Text("\(count) selected")
                    .gmFont(16, .semibold).foregroundColor(GM.textPrimary)
                    .fixedSize(horizontal: false, vertical: true)
                Spacer()
                Button(action: onSelectAll) {
                    Text(allSelected ? "Deselect all" : "Select all")
                        .gmFont(14, .semibold).foregroundColor(GM.primary)
                        .frame(minHeight: 44)
                        .contentShape(Rectangle())
                }.buttonStyle(.plain)
            }
            .padding(.horizontal, 6).padding(.vertical, 2)

            // Seven or eight actions share one row. When their words no longer
            // fit side by side -- the accessibility sizes, a 320 pt phone, a
            // Slide Over column, a long translation -- the row scrolls.
            if dts.isAccessibilitySize {
                ScrollView(.horizontal, showsIndicators: false) {
                    actions(spacing: 0).padding(.horizontal, 8)
                }
            } else {
                ViewThatFits(in: .horizontal) {
                    actions(spacing: 0)
                    ScrollView(.horizontal, showsIndicators: false) {
                        actions(spacing: 12).padding(.horizontal, 8)
                    }
                }
            }
        }
        .background(GM.card)
        .accessibilityIdentifier("mail-selection-bar")
    }

    /// `spacing` is 0 when the actions share the bar's width, and a gap when
    /// the bar scrolls, so neighbouring words never touch.
    private func actions(spacing: CGFloat) -> some View {
            HStack(spacing: spacing) {
                ToolAction(icon: "archivebox", label: "Archive", onClick: onArchive)
                ToolAction(icon: "trash", label: "Delete", onClick: onDelete)
                ToolAction(icon: "arrow.right.doc.on.clipboard", label: "Move", onClick: onMove)
                ToolAction(icon: "tag", label: "Label", onClick: onLabel)
                ToolAction(icon: "envelope.open", label: "Mark read", onClick: onMarkRead)
                ToolAction(icon: "envelope.badge", label: "Mark unread", onClick: onMarkUnread)
                if let onSender {
                    ToolAction(icon: "person.badge.plus", label: "Sender", onClick: onSender)
                }
                ToolAction(icon: "ellipsis", label: "More", onClick: onMore)
            }
    }
}

// ── the honest states ────────────────────────────────────────────────────────

/**
 * The four non-list states, kept apart because they are four different facts.
 *
 * Collapsing them is how a mailbox lies: a failed load drawn as an empty inbox
 * tells the person they have no mail, and a missing mailbox drawn as a failed
 * load tells them their mail is unreachable when it was never there. The hub in
 * this app shipped the same family of bug — a refresh failure that blanked good
 * data and disabled its own control — so the distinction is structural here
 * rather than left to each caller.
 */
struct MailStateBlock<Content: View>: View {
    let loading: Bool
    let failed: Bool
    let noMailbox: Bool
    let empty: Bool
    var filtered: Bool = false
    let boxTitle: String
    var boxArtKey: String = ""
    let onRetry: () -> Void
    @ViewBuilder let content: Content

    private var folderArtwork: String {
        switch boxArtKey {
        case "inbox": return "mail_empty_inbox"
        case "starred": return "mail_empty_starred"
        case "sent": return "mail_empty_sent"
        case "drafts": return "mail_empty_drafts"
        case "snoozed": return "mail_empty_snoozed"
        case "archive": return "mail_empty_archive"
        case "spam": return "mail_empty_spam"
        case "trash": return "mail_empty_trash"
        case "screener": return "mail_empty_screener"
        case "others": return "mail_empty_others"
        default: return "mail_empty_generic"
        }
    }

    var body: some View {
        Group {
            if !failed && !noMailbox && !empty {
                content
            } else if loading {
                // First load only (content wins above whenever rows exist).
                GMSkeletonList(rows: 8)
            } else if noMailbox {
                CenteredState(
                    title: "No GrapMail mailbox on this account",
                    detail: "The account you signed in with has no mailbox provisioned, so there is nothing to list. This is not a connection problem.",
                    artwork: "mail_no_mailbox")
            } else if failed {
                CenteredState(
                    title: "Couldn't load \(boxTitle)",
                    detail: "Your mailbox could not be reached. Nothing has been deleted.",
                    action: ("Try again", onRetry), artwork: "mail_load_error")
                    .padding(.bottom, 142)
            } else if empty && (boxArtKey == "inbox" || (boxArtKey.isEmpty && boxTitle == MailBox.inbox.title)) && !filtered {
                CenteredState(title: "Welcome home to GrapMail",
                              detail: "Your inbox is fresh, quiet, and completely protected.", artwork: "mail_empty_inbox")
            } else {
                CenteredState(title: filtered ? "No matching messages" : "\(boxTitle) is empty",
                              detail: filtered ? "Try changing your search or filters." : "No messages here yet.",
                              artwork: filtered ? "mail_no_matches" : folderArtwork)
            }
        }
    }
}

/// `detail`, never `body`: a stored property called `body` in a `View` shadows
/// the protocol's own requirement, and the compiler reports the conformance
/// against the String instead of the view. This bit the security sector once.
///
/// `LocalizedStringResource`, not `String`: every caller passes a literal (or
/// an interpolated literal), which the String Catalog then extracts.
struct CenteredState: View {
    let title: LocalizedStringResource
    var detail: LocalizedStringResource? = nil
    var action: (LocalizedStringResource, () -> Void)? = nil
    var artwork: String? = nil

    var body: some View {
        // As designed (centred) when it fits; scrolls when a short window
        // (phone landscape, Split View) or the largest text sizes leave less
        // height than the words and the button need, so nothing is cut off.
        ViewThatFits(in: .vertical) {
            stack
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            ScrollView {
                stack
                    .frame(maxWidth: .infinity)
            }
        }
    }

    private var stack: some View {
        VStack(spacing: 8) {
            if let artwork {
                Art.view(artwork, width: 208)
            }
            Text(title).font(.headline)
                .foregroundColor(GM.textPrimary).multilineTextAlignment(.center)
                .fixedSize(horizontal: false, vertical: true)
            if let detail {
                Text(detail).font(.subheadline).foregroundColor(GM.textSecondary)
                    .multilineTextAlignment(.center)
                    .fixedSize(horizontal: false, vertical: true)
            }
            if let action {
                OutlineActionButton(title: String(localized: action.0), action: action.1)
                    .padding(.top, 8)
            }
        }
        .frame(maxWidth: 340)
        .padding(.horizontal, 20)
        .padding(.vertical, 12)
    }
}

// ── label colours ────────────────────────────────────────────────────────────

/// The eight colour keys the label route accepts (`LABEL_COLOURS`,
/// `grapmail-labels.ts:39`), in the order the picker shows them. The value stored
/// on a label is one of these WORDS — never a colour value — exactly as the web
/// client treats it (`src/app/(mail)/mail/page.tsx:84`).
let labelColourKeys = ["slate", "red", "amber", "green", "teal", "blue", "violet", "pink"]

/// A label's swatch from its palette key, light and dark.
///
/// This replaces `String.hexColor`, which parsed the field as a hex value. That
/// could never succeed: the route's `normaliseColour` rejects anything outside the
/// eight words and stores `slate`, so the parse returned nil for every label and
/// each dot fell back to a neutral grey. The create screen then sent a hex of its
/// own and the route answered 201 while storing `slate`, so the colour a user
/// picked was never the colour the label received.
///
/// The values are the web theme's own `--gm-label-*` pair for each key
/// (`src/styles/grapmail.css`), resolved through `GM.color(light:dark:)`, so the
/// swatch follows the trait the rest of the app does and all three clients show one
/// colour for one key. An unknown key becomes slate — the server's own fallback —
/// rather than a colour nobody chose.
func labelSwatch(_ key: String?) -> Color {
    switch key {
    case "red":    return GM.color(light: 0xD93025, dark: 0xF2857D)
    case "amber":  return GM.color(light: 0xF29900, dark: 0xFDD663)
    case "green":  return GM.color(light: 0x188038, dark: 0x6DD58C)
    case "teal":   return GM.color(light: 0x0D9488, dark: 0x5EEAD4)
    case "blue":   return GM.color(light: 0x1A73E8, dark: 0x8AB4F8)
    case "violet": return GM.color(light: 0x7C3AED, dark: 0xC4B5FD)
    case "pink":   return GM.color(light: 0xC01A7A, dark: 0xF7A8D8)
    default:       return GM.color(light: 0x5F6368, dark: 0x9AA0A6)   // slate
    }
}

/// The sender's List-Unsubscribe offer as the mail service PARSES it —
/// `{ offers: [{ url, oneClick }], oneClickAdvertised }`, the same record the
/// web's `normalizeUnsubscribe` reads (`src/app/lib/subscriptions.ts:61-81`).
/// Decoding it as a raw header String nil-ed the object on every real
/// message — the `e2eEnvelope` defect class again, one shape-drift and the
/// door silently never appears. The bare-string legacy shape is kept in
/// `raw` so the header parser below still has something to read.
struct MailUnsubscribeOffer: Codable {
    var url = ""
    var oneClick = false

    private enum CodingKeys: String, CodingKey { case url, oneClick }
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        url = c.lenient(.url, "")
        oneClick = c.lenient(.oneClick, false)
    }
    init(url: String, oneClick: Bool) { self.url = url; self.oneClick = oneClick }
}

struct MailUnsubscribe: Codable {
    var offers: [MailUnsubscribeOffer] = []
    var oneClickAdvertised = false
    /// The parsed record's mailto door. The server filters `offers` to HTTPS
    /// before storing (`grapmail.ts:271`), so this field is the ONLY place a
    /// mailto offer can arrive — dropping it at decode made the row's email
    /// handoff a dead control on every real message. Android's twin decodes
    /// the same key.
    var mailtoOneClick: String?
    var raw: String?

    private enum CodingKeys: String, CodingKey {
        case offers, oneClickAdvertised, mailtoOneClick, raw
    }
    init(from decoder: Decoder) throws {
        // The wire is EITHER the parsed record (an object) or the legacy
        // header text (a string); a number or null under the key is no offer
        // at all, and stays an empty record rather than becoming a guess.
        if let s = try? decoder.singleValueContainer().decode(String.self) {
            raw = s.isEmpty ? nil : s
            return
        }
        // The keyed read is guarded: a record whose shape the app does not
        // know is "no offer", not a row that fails to decode — the whole
        // mailbox must not drop off the list because one sender wrote a
        // header the service passed through in an unexpected shape.
        if let c = try? decoder.container(keyedBy: CodingKeys.self) {
            offers = c.lenient(.offers, [])
            oneClickAdvertised = c.lenient(.oneClickAdvertised, false)
            // JSON null is "no door": decodeIfPresent answers nil for both
            // an absent key and an explicit null, which is exactly right.
            mailtoOneClick = try? c.decodeIfPresent(String.self, forKey: .mailtoOneClick)
        }
    }
    init(offers: [MailUnsubscribeOffer], oneClickAdvertised: Bool,
         mailtoOneClick: String? = nil, raw: String?) {
        self.offers = offers
        self.oneClickAdvertised = oneClickAdvertised
        self.mailtoOneClick = mailtoOneClick
        self.raw = raw
    }
}

/// The one unsubscribe address worth offering, or nil.
///
/// `List-Unsubscribe` is the sender's own claim about a URL and arrives in the
/// message's header text (`publicRow.unsubscribe`, `grapmail.ts:594`), so it is
/// untrusted input, and it commonly arrives as a comma-separated pair:
/// `<https://x.example/u?id=7>, <mailto:u@x.example>`.
///
/// Angle brackets are read FIRST, because the header's separator is a comma and a
/// comma is legal inside a query (`?t=abc,def`, RFC 3986). Inside `<…>` the whole run
/// is one address and cannot be cut short; splitting first would return the truncated
/// half and open a different request than the sender wrote. The plain split stays as
/// the fallback for headers that omit the brackets, which the format also permits.
/// Android's `parseUnsubscribe` applies the same rules.
func parseUnsubscribe(_ raw: String?) -> String? {
    guard let raw, !raw.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return nil }
    // `NSRegularExpression` under `try?`, the same shape the HTML stripper in
    // `MailReaderViews.swift` uses. There is no `String.matches(in:)` in the
    // standard library — writing one here is a compile error, not a shortcut.
    if let re = try? NSRegularExpression(pattern: "<([^>]+)>") {
        let ns = raw as NSString
        for match in re.matches(in: raw, range: NSRange(location: 0, length: ns.length)) {
            guard match.numberOfRanges > 1 else { continue }
            let candidate = ns.substring(with: match.range(at: 1))
                .trimmingCharacters(in: .whitespacesAndNewlines)
            let lowered = candidate.lowercased()
            if lowered.hasPrefix("https://") || lowered.hasPrefix("http://") { return candidate }
        }
    }
    for part in raw.split(separator: ",") {
        let candidate = part.trimmingCharacters(in: .whitespacesAndNewlines)
            .trimmingCharacters(in: CharacterSet(charactersIn: "<>"))
            .trimmingCharacters(in: .whitespacesAndNewlines)
        let lowered = candidate.lowercased()
        if lowered.hasPrefix("https://") || lowered.hasPrefix("http://") { return candidate }
    }
    return nil
}

/// The address a tap on "Unsubscribe" opens, from the server's parsed offer:
/// the first HTTPS offer wins, exactly as the web's `normalizeUnsubscribe`
/// does — `subscriptions.ts:74` tests `/^https:\/\//i` and nothing else, so a
/// plain-http offer is no door on any Grapsee client. Handing the person a
/// `http://` page would put a sender-chosen, interceptable site one tap from
/// their browser; the claim in the old comment here was wrong about the web
/// it cited. With no https offer the legacy header string still parses
/// through `parseUnsubscribe`. nil means no door — the thread shows no
/// unsubscribe control, and the subscriptions row says nothing was offered.
/// Android's `unsubscribeTarget` applies the same rules.
func unsubscribeTarget(_ u: MailUnsubscribe?) -> String? {
    guard let u else { return nil }
    if let offer = u.offers.first(where: { $0.url.lowercased().hasPrefix("https://") }) {
        return offer.url
    }
    return parseUnsubscribe(u.raw)
}

/// The sender's mailto: offer, kept apart from the web target: opening a
/// compose window addressed to it is a different handoff, and the
/// subscriptions row says which one it is doing.
func unsubscribeMailto(_ u: MailUnsubscribe?) -> String? {
    guard let u else { return nil }
    // The parsed record's own mailto field — `sanitiseUnsubscribe` filters
    // the offers list to https before storing, so scanning offers for a
    // mailto: prefix could never answer on a real message. Android's
    // `unsubscribeMailto` reads the same field.
    if let m = u.mailtoOneClick {
        return m.lowercased().hasPrefix("mailto:") ? String(m.dropFirst(7)) : m
    }
    if let raw = u.raw, let re = try? NSRegularExpression(pattern: "<([^>]+)>") {
        let ns = raw as NSString
        for match in re.matches(in: raw, range: NSRange(location: 0, length: ns.length)) {
            guard match.numberOfRanges > 1 else { continue }
            let candidate = ns.substring(with: match.range(at: 1))
                .trimmingCharacters(in: .whitespacesAndNewlines)
            if candidate.lowercased().hasPrefix("mailto:") {
                return String(candidate.dropFirst("mailto:".count))
            }
        }
    }
    return nil
}

/// The host a link will take the user to, for the confirmation line. Written on the
/// string rather than on `URL` because the confirmation must be able to name the
/// destination even for an address this device cannot open.
///
/// Any `user:pass@` prefix is dropped, because it is not part of where the request
/// goes: a sender writes `List-Unsubscribe: <https://grapsee.com@evil.example/u>`, the
/// browser goes to `evil.example`, and printing the raw authority would put our own
/// domain at the head of the one sentence whose job is to name the stranger the tap is
/// about to contact. The last `@` is the boundary — userinfo may not carry an
/// unencoded `@`. An address that is nothing but an `@` returns nil, which falls back
/// to the sheet's generic "the sender's server" wording instead of inventing a host.
func urlHost(_ raw: String) -> String? {
    guard let range = raw.range(of: "://") else { return nil }
    var host = Substring(raw[range.upperBound...])
    // `: Character`, because `firstIndex(of:)` on a Substring wants the
    // element type and an unannotated literal array here infers `[String]` --
    // "cannot convert value of type 'String' to expected argument type
    // 'Substring.Element' (aka 'Character')", named by the compiler at this line.
    for stop: Character in ["/", "?", "#"] {
        if let cut = host.firstIndex(of: stop) { host = host[host.startIndex..<cut] }
    }
    if let at = host.lastIndex(of: "@") { host = host[host.index(after: at)...] }
    return host.isEmpty ? nil : String(host)
}

/// Human-readable size, so a 1.4 MB report does not read as "1415732".
func humanBytes(_ n: Int) -> String {
    if n < 1024 { return String(localized: "\(n) B", comment: "File size in bytes") }
    if n < 1024 * 1024 { return String(format: String(localized: "%.0f KB", comment: "File size in kilobytes"), Double(n) / 1024.0) }
    return String(format: String(localized: "%.1f MB", comment: "File size in megabytes"), Double(n) / (1024.0 * 1024.0))
}

/// "Subscriber" next to a sender's name when the server says their account
/// pays for GrapMail. Deliberately not a check mark: paying is not verification.
struct SenderBadges: View {
    let address: String
    @State private var badges: [String] = []

    var body: some View {
        Group {
            if badges.contains("subscriber") {
                Text("Subscriber")
                    .gmFont(10, .semibold)
                    .foregroundColor(GM.primaryText)
                    .padding(.horizontal, 6).padding(.vertical, 1)
                    .overlay(Capsule().strokeBorder(GM.primaryText.opacity(0.5)))
                    .lineLimit(1)
                    .fixedSize()
                    .accessibilityLabel("Subscriber: this sender supports GrapMail with a paid plan")
            }
        }
        .task(id: address) {
            badges = address.isEmpty ? [] : await SenderPhotos.shared.badges(for: address)
        }
    }
}
