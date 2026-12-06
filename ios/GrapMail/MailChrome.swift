import SwiftUI
import UIKit

/// The folder drawer, the box tab row, the label strip and the bottom bar.
///
/// These live apart from `MailboxView` for a mechanical reason as much as a
/// design one: SwiftUI type-checks a `body` as one expression, and a screen that
/// nests four custom containers inside it takes minutes to compile and fails
/// with an error that names nothing. The security sector learned that the hard
/// way; a mailbox has more of these than any screen before it.
struct MailDrawer: View {
    let box: MailBox
    /// The folder rows to draw -- `drawerBoxes(state)` from the model, which
    /// inserts Snoozed only when `/stats` answered its count. Hardcoding the
    /// list here would offer a box the server may refuse.
    let boxes: [MailBox]
    let counts: [MailBox: Int?]
    let onSelect: (MailBox) -> Void
    /// Tapping the scrim closes the drawer. Reusing `onSelect` for it would
    /// reload the current box, which is a network call standing in for a gesture.
    let onDismiss: () -> Void
    let onLabels: () -> Void
    let onScreener: () -> Void
    let onSubscriptions: () -> Void
    let onFiles: () -> Void
    /// The two tools the search pill used to carry. The pill is the
    /// reference's own clean "Search in mail": one field, nothing else.
    let onSortFilter: () -> Void
    let onAdvanced: () -> Void
    let onSettings: () -> Void
    let onSecurity: () -> Void
    let onHelp: () -> Void
    let onSignOut: () -> Void

    @ScaledMetric(relativeTo: .body) private var drawerWidth: CGFloat = 312
    @Environment(\.dynamicTypeSize) private var textSize

    var body: some View {
        GeometryReader { window in
            drawerBody(width: min(drawerWidth, 420, max(0, window.size.width - 40)),
                       scrollsFooter: window.size.height < 490 || textSize >= .xxLarge)
        }
    }

    private func drawerBody(width: CGFloat, scrollsFooter: Bool) -> some View {
        HStack(spacing: 0) {
            VStack(alignment: .leading, spacing: 6) {
                ScrollView {
                    VStack(alignment: .leading, spacing: 0) {
                        Wordmark()
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(15)
                            .background(GM.softFill, in: RoundedRectangle(cornerRadius: 22))
                            .padding(.horizontal, 14)
                            .padding(.vertical, 8)

                        section("Folders")
                        ForEach(boxes) { box in
                            DrawerRow(label: box.titleResource, icon: drawerIcon(box),
                                      count: counts[box] ?? nil, selected: box == self.box) {
                                onSelect(box)
                            }
                        }
                        section("Mail")
                        DrawerRow(label: "Subscriptions", icon: .subscription, onClick: onSubscriptions)
                        DrawerRow(label: "Files", icon: .folder, onClick: onFiles)

                        section("Search")
                        DrawerRow(label: "Sort & filter", icon: .filter, onClick: onSortFilter)
                        DrawerRow(label: "Advanced search", icon: .search, onClick: onAdvanced)

                        section("Sender review")
                        DrawerRow(label: "Pending approval", icon: .lock, onClick: onScreener)

                        section("Labels")
                        DrawerRow(label: "Manage labels", icon: .label, onClick: onLabels)
                        if scrollsFooter { accountActions.padding(.top, 8) }
                    }
                }
                if !scrollsFooter { accountActions }
            }
            .padding(.bottom, 8)
            .frame(width: width)
            .frame(maxHeight: .infinity)
            .background(GM.bgTinted)
            .accessibilityAddTraits(.isModal)
            .accessibilityAction(.escape) { onDismiss() }

            GM.scrim
                .contentShape(Rectangle())
                .onTapGesture(perform: onDismiss)
                .accessibilityLabel("Close folders")
                .accessibilityAddTraits(.isButton)
        }
        .background {
            Button("Close folders", action: onDismiss)
                .keyboardShortcut(.cancelAction)
                .mailShortcutCarrier()
        }
    }

    private var accountActions: some View {
        VStack(spacing: 0) {
            DrawerRow(label: "Settings", icon: .settings, onClick: onSettings)
            DrawerRow(label: "Security", icon: .shield, onClick: onSecurity)
            DrawerRow(label: "Help & Support", icon: .help, onClick: onHelp)
            DrawerRow(label: "Sign out", icon: .signOut, destructive: true, onClick: onSignOut)
        }
        .padding(.vertical, 5)
        .background(GM.cardAlt, in: RoundedRectangle(cornerRadius: 20))
        .padding(.horizontal, 10)
    }

    private func section(_ title: LocalizedStringResource) -> some View {
        Text(title)
            .font(.footnote.weight(.semibold))
            .foregroundColor(GM.textSecondary)
            .padding(.leading, 22)
            .padding(.top, 12)
            .padding(.bottom, 4)
    }
}

private struct DrawerRow: View {
    let label: LocalizedStringResource
    let icon: GrapGlyph
    var count: Int? = nil
    var selected = false
    var destructive = false
    let onClick: () -> Void

    private var tone: GrapIconTone {
        if selected { return .blue }
        switch icon {
        case .star, .clock, .spam: return .amber
        case .send, .archive, .shield: return .mint
        default: return .neutral
        }
    }

    var body: some View {
        Button(action: onClick) {
            HStack(spacing: 10) {
                GrapIconBadge(glyph: icon, tone: tone, compact: true)
                Text(label)
                    .font(.subheadline.weight(selected ? .semibold : .regular))
                    .foregroundStyle(destructive ? GM.error : selected ? GM.primaryText : GM.textPrimary)
                    .fixedSize(horizontal: false, vertical: true)
                Spacer(minLength: 0)
                CountBadge(count: count)
                if selected {
                    GrapSymbol(.check, size: 15)
                        .foregroundStyle(GM.primaryText)
                        .accessibilityHidden(true)
                }
            }
            .padding(.horizontal, 9)
            .padding(.vertical, 5)
            .frame(minHeight: 46)
            .background(selected ? GM.infoFill : Color.clear, in: RoundedRectangle(cornerRadius: 14))
            .contentShape(RoundedRectangle(cornerRadius: 14))
            .hoverEffect(.highlight)
            .padding(.horizontal, 10)
            .padding(.vertical, 1)
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(selected ? .isSelected : [])
        .accessibilityIdentifier(destructive ? "sign-out" : "mail-drawer-\(label.key)")
    }
}

private func drawerIcon(_ box: MailBox) -> GrapGlyph {
    switch box {
    case .inbox: return .inbox
    case .starred: return .star
    case .sent: return .send
    case .drafts: return .draft
    case .archive: return .archive
    case .spam: return .spam
    case .trash: return .trash
    case .screener: return .lock
    case .others: return .allMail
    case .snoozed: return .clock
    }
}

/// The real labels from `GET /grapmail/labels`. The reference's `All / Personal
/// / Work / +2` chips are not rendered because that axis does not exist
/// server-side; this row shows only what the account actually created, and
/// disappears entirely when it has created none.
///
/// The pills take no tap, and the reason written here before was false: it
/// claimed the listing's rows carry no label field and nothing per-row is
/// readable, so there would be nothing to filter with. `GET /labels/assignments`
/// returns every `(messageId, labelId)` pair for the account in one sweep — the
/// call this sector wired for the Label sheet, and what the web client filters
/// with (`page.tsx:778,2262`). The strip is display-only because the plan asked
/// for a strip, not a filter; if one is ever wanted it narrows the LOADED rows
/// the way `unread` does and prints its scope the way the sort sheet prints
/// `sortedCount`.
///
/// `query` and `filter` exist for one reason: the Inbox pill is the only pill
/// here with a state to mirror, and it was drawn `selected: true` unconditionally
/// — highlighted through a search term and through the Unread filter, claiming a
/// list state it had not been given. Android reads the same two fields
/// (`MailboxScreen.kt`'s strip), so the comparison is against that and nothing
/// else.
struct LabelStrip: View {
    let labels: [MailLabel]
    let unread: Int?
    let query: String
    let filter: MailFilter

    var body: some View {
        if labels.isEmpty {
            EmptyView()
        } else {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    // The text token: the chip draws its word in this colour,
                    // and cobalt text on a dark chip is under 4.5:1.
                    LabelChip(label: MailBox.inbox.title, count: unread, color: GM.primaryText,
                              selected: query.isEmpty && filter == .all)
                    ForEach(labels) { l in
                        // The server's palette key, resolved to a swatch. The old
                        // `l.color?.hexColor` could never parse a colour name, so
                        // every chip drew the same grey whatever the label carried.
                        LabelChip(label: l.name, count: l.unread,
                                  color: labelSwatch(l.color),
                                  selected: false)
                    }
                }
                .padding(.vertical, 2)
            }
        }
    }
}

/// The home's top chrome: the menu, the wide search pill and the account
/// avatar, over the box's own name. Extracted from `MailboxView` so the
/// snapshot host photographs the control the live screen draws rather than a
/// look-alike built for the camera.
struct MailHomeTopBar<Search: View>: View {
    let boxTitle: String
    let accountName: String?
    let accountAddress: String?
    let onMenu: () -> Void
    let onProfile: () -> Void
    let onSettings: () -> Void
    let onSignOut: () -> Void
    var onAddAccount: () -> Void = {}
    var onSwitchAccount: (String) -> Void = { _ in }
    var accountPhoto: Data? = nil
    @State private var accountOpen = false
    @Environment(\.dynamicTypeSize) private var dts
    @ViewBuilder let search: () -> Search

    var body: some View {
        VStack(spacing: 0) {
            MailSearchHeaderLayout(minimumFieldWidth: max(155, GMType.scaledSize(14, for: dts) * 11)) {
                Button(action: onMenu) {
                    GrapInterfaceIcon("line.3.horizontal", size: 19, maximumSize: 28)
                        .foregroundColor(GM.textPrimary)
                        .frame(width: 44, height: 44)
                        // First-time tip (FeatureTips.swift): the Screener queue
                        // lives in the drawer this button opens.
                        .featureTip(.screener)
                }
                .accessibilityLabel("Open folders")
                .accessibilityIdentifier("mail-menu")

                search()

                Button { FeatureTips.used(.accounts); accountOpen.toggle() } label: {
                    Group {
                        if accountPhoto != nil || accountName?.nilIfBlank() != nil || accountAddress?.nilIfBlank() != nil {
                            AccountAvatar(photo: accountPhoto, name: accountName ?? "",
                                          address: accountAddress ?? "", size: 36)
                        } else {
                            GrapInterfaceIcon("person.crop.circle", size: 30, maximumSize: 36)
                                .foregroundColor(GM.textSecondary)
                        }
                    }
                    .frame(width: 44, height: 44)
                    // First-time tip: switching and adding accounts. On the
                    // label, so it never shares a view with the switcher popover.
                    .featureTip(.accounts)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Account")
                .popover(isPresented: $accountOpen, attachmentAnchor: .rect(.bounds), arrowEdge: .top) {
                    AccountSwitcher(
                        activeAddress: accountAddress, accountName: accountName, accountPhoto: accountPhoto,
                        onClose: { accountOpen = false },
                        onSwitch: { accountOpen = false; onSwitchAccount($0) },
                        onAdd: { accountOpen = false; onAddAccount() },
                        onProfile: { accountOpen = false; onProfile() },
                        onSettings: { accountOpen = false; onSettings() },
                        onSignOut: { accountOpen = false; onSignOut() }
                    )
                    .accountSwitcherPresentation()
                }
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 8)

            Text(boxTitle)
                .gmFont(13, .medium)
                .foregroundColor(GM.textSecondary)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal, 16)
                .padding(.bottom, 8)
        }
    }
}

/// Keeps the search field mounted while the toolbar reflows around it.
private struct MailSearchHeaderLayout: Layout {
    let minimumFieldWidth: CGFloat

    private func measure(_ proposal: ProposedViewSize, _ subviews: Subviews)
        -> (width: CGFloat, height: CGFloat, menu: CGSize, field: CGSize, account: CGSize, stacked: Bool) {
        let menu = subviews[0].sizeThatFits(.unspecified)
        let account = subviews[2].sizeThatFits(.unspecified)
        let width = proposal.width.flatMap { $0.isFinite ? $0 : nil } ?? menu.width + account.width + minimumFieldWidth + 12
        let inlineWidth = max(0, width - menu.width - account.width - 12)
        let stacked = inlineWidth < minimumFieldWidth
        let field = subviews[1].sizeThatFits(ProposedViewSize(width: stacked ? width : inlineWidth, height: nil))
        let controlsHeight = max(menu.height, account.height)
        return (width, stacked ? controlsHeight + 4 + field.height : max(controlsHeight, field.height),
                menu, field, account, stacked)
    }

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let row = measure(proposal, subviews)
        return CGSize(width: row.width, height: row.height)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        let row = measure(ProposedViewSize(width: bounds.width, height: proposal.height), subviews)
        let controlsHeight = row.stacked ? max(row.menu.height, row.account.height) : row.height
        subviews[0].place(at: CGPoint(x: bounds.minX, y: bounds.minY + (controlsHeight - row.menu.height) / 2),
                          anchor: .topLeading, proposal: ProposedViewSize(row.menu))
        subviews[2].place(at: CGPoint(x: bounds.maxX - row.account.width, y: bounds.minY + (controlsHeight - row.account.height) / 2),
                          anchor: .topLeading, proposal: ProposedViewSize(row.account))
        let fieldWidth = row.stacked ? row.width : max(0, row.width - row.menu.width - row.account.width - 12)
        subviews[1].place(
            at: CGPoint(x: bounds.minX + (row.stacked ? 0 : row.menu.width + 6),
                        y: bounds.minY + (row.stacked ? controlsHeight + 4 : (row.height - row.field.height) / 2)),
            anchor: .topLeading, proposal: ProposedViewSize(width: fieldWidth, height: nil))
    }
}

struct AccountAvatar: View {
    let photo: Data?
    let name: String
    let address: String
    let size: CGFloat
    @State private var image: CGImage?

    var body: some View {
        Group {
            if let image {
                Image(uiImage: UIImage(cgImage: image))
                    .resizable().scaledToFill().frame(width: size, height: size).clipShape(Circle())
            } else {
                SenderAvatar(display: name, address: address, size: size)
            }
        }
        .accessibilityHidden(true)
        .task(id: photo) {
            image = nil
            guard let photo, let decoded = await AvatarThumbnail.decode(photo), !Task.isCancelled else { return }
            image = decoded
        }
    }
}

private struct MailListShape: Shape {
    func path(in rect: CGRect) -> Path {
        Path(UIBezierPath(roundedRect: rect, byRoundingCorners: [.topLeft, .topRight],
                          cornerRadii: CGSize(width: 28, height: 28)).cgPath)
    }
}

extension View {
    func mailListSurface() -> some View {
        let shape = MailListShape()
        return background(GM.cardAlt)
            .clipShape(shape)
            .overlay(shape.stroke(GM.border, lineWidth: 1).allowsHitTesting(false))
            .padding(.horizontal, 12)
    }
}

struct MailBottomControls: View {
    static let clearance: CGFloat = 76

    let inboxSelected: Bool
    let unread: Int?
    let onMail: () -> Void
    let onCompose: () -> Void
    let onContacts: () -> Void
    var visible = true

    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        ZStack(alignment: .bottomTrailing) {
            if visible {
                MailBottomBar(inboxSelected: inboxSelected, unread: unread, onMail: onMail, onContacts: onContacts)
                    .transition(reduceMotion ? .opacity : .move(edge: .bottom).combined(with: .opacity))
            }
            MailFab(onClick: onCompose, expanded: visible)
                .padding(.trailing, 20)
                .padding(.bottom, visible ? 96 : 20)
        }
        .frame(maxWidth: .infinity, alignment: .bottomTrailing)
        .animation(reduceMotion ? nil : .spring(response: 0.35, dampingFraction: 0.82), value: visible)
    }
}

struct MailBottomBar: View {
    let inboxSelected: Bool
    let unread: Int?
    let onMail: () -> Void
    let onContacts: () -> Void
    var overList = true

    var body: some View {
        HStack(spacing: 0) {
            item(icon: "envelope.fill", label: "Mail", active: inboxSelected,
                 unread: unread, action: inboxSelected && overList ? nil : onMail)
            item(icon: "person.crop.rectangle", label: "Contacts", action: onContacts)
        }
        .background(GM.card, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .padding(.bottom, 12)
        .frame(maxWidth: .infinity, alignment: .center)
        .background(alignment: .bottom) {
            if overList {
                LinearGradient(colors: [.clear, GM.cardAlt], startPoint: .top, endPoint: .bottom)
                    .frame(height: MailBottomControls.clearance)
                    .padding(.horizontal, 13)
                    .allowsHitTesting(false)
                    .accessibilityHidden(true)
            }
        }
        .accessibilityIdentifier("mail-tabs")
    }

    @ViewBuilder private func item(
        icon: String, label: LocalizedStringResource, active: Bool = false, unread: Int? = nil,
        action: (() -> Void)?
    ) -> some View {
        let badgeCount = unread.flatMap { $0 > 0 ? $0 : nil }
        let name = String(localized: label)
        // The glyph is capped like the system tab bar's: the bar's height is
        // the list's bottom clearance. At the accessibility sizes a long
        // press shows the large-content viewer instead (below).
        let visual = GrapInterfaceIcon(icon, size: 22, maximumSize: 28)
            .foregroundColor(active ? GM.textPrimary : GM.textSecondary)
            .frame(width: 84, height: 46)
            .overlay(alignment: .top) {
                if let badgeCount {
                    Text(badgeCount > 99 ? "99+" : String(badgeCount))
                        .gmFont(10, .semibold, maxSize: 15)
                        .foregroundColor(GM.onPrimary)
                        .padding(.horizontal, 5)
                        .padding(.vertical, 1)
                        // The unread badge token (round8-spec §1.12 `errorFill`):
                        // white on it is 4.8:1 in both themes.
                        .background(GM.errorFill, in: Capsule())
                        .offset(x: 14, y: 2)
                        .allowsHitTesting(false)
                        .accessibilityHidden(true)
                }
            }
            .contentShape(Rectangle())

        Group {
            if let action {
                Button(action: action) { visual }.buttonStyle(.plain)
            } else {
                visual.accessibilityAddTraits(.isSelected)
            }
        }
        .accessibilityLabel(badgeCount.map { String(localized: "\(name), \($0) unread", comment: "Tab bar item: tab name, unread count") } ?? name)
        // Capped glyph, no visible word: the large-content viewer shows the
        // tab's icon and name big on a long press at the accessibility sizes.
        .accessibilityShowsLargeContentViewer {
            Label { Text(name) } icon: { GrapInterfaceIcon(icon) }
        }
        // The English key, so the identifier does not change with the language.
        .accessibilityIdentifier("mail-tab-\(label.key)")
    }
}
