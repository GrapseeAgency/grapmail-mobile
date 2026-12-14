import SwiftUI

enum GrapIconTone {
    case blue, mint, amber, neutral

    var fill: Color {
        switch self {
        case .blue: return GM.infoFill
        case .mint: return GM.successChipBg
        case .amber: return GM.warnChipBg
        case .neutral: return GM.cardAlt
        }
    }

    var ink: Color {
        switch self {
        case .blue: return GM.primaryText
        case .mint: return GM.successInk
        case .amber: return GM.warnInk
        case .neutral: return GM.textSecondary
        }
    }
}

struct GrapIconBadge: View {
    let glyph: GrapGlyph
    let tone: GrapIconTone
    var compact = false

    var body: some View {
        GrapSymbol(glyph, size: compact ? 17 : 23)
            .foregroundStyle(tone.ink)
            .frame(width: compact ? 32 : 44, height: compact ? 32 : 44)
            .background(tone.fill, in: RoundedRectangle(cornerRadius: compact ? 11 : 15))
            .accessibilityHidden(true)
    }
}

enum SettingsPage: String, CaseIterable, Identifiable {
    case home, account, mail, notifications, privacy, device, tools, help
    var id: String { rawValue }
    var title: String {
        switch self {
        case .home: return String(localized: "Settings")
        case .account: return String(localized: "Account")
        case .mail: return String(localized: "Mail")
        case .notifications: return String(localized: "Notifications")
        case .privacy: return String(localized: "Privacy & security")
        case .device: return String(localized: "This device")
        case .tools: return String(localized: "Mail tools")
        case .help: return String(localized: "Help & Support")
        }
    }
    var hints: String {
        switch self {
        case .home: return ""
        case .account: return String(localized: "Profile, addresses and plan")
        case .mail: return String(localized: "Inbox, signature and connected mailboxes")
        case .notifications: return String(localized: "Alerts, previews and quiet hours")
        case .privacy: return String(localized: "Password, app lock and encryption")
        case .device: return String(localized: "Error reports")
        case .tools: return String(localized: "Notes, tasks and smart features")
        case .help: return String(localized: "Get help or send feedback")
        }
    }
    var tint: Color {
        switch self {
        case .mail: return GM.color(light: 0xDBE5FF, dark: 0x192748)
        case .notifications: return GM.color(light: 0xFFF4CF, dark: 0x372B12)
        case .privacy: return GM.color(light: 0xDDF9F1, dark: 0x10362E)
        case .device: return GM.color(light: 0xEAE4FF, dark: 0x302449)
        default: return GM.infoFill
        }
    }
}

struct SettingsCanvas<Content: View>: View {
    let page: SettingsPage
    let back: () -> Void
    var search: (() -> Void)? = nil
    @ViewBuilder var content: Content

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 8) {
                Button(action: back) {
                    GrapSymbol(.back, size: 22).frame(width: 44, height: 44).contentShape(Rectangle())
                }.accessibilityLabel("Back")
                Text(page == .home ? page.title : "GrapMail")
                    .gmFont(page == .home ? 27 : 17, .bold)
                Spacer()
                if let search {
                    Button(action: search) {
                        GrapSymbol(.search, size: 24).frame(width: 44, height: 44).contentShape(Rectangle())
                    }.accessibilityLabel("Search settings")
                }
            }
            .buttonStyle(.plain).padding(.horizontal, 8).padding(.vertical, 5)
            GMOfflineBanner()
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    if page != .home {
                        HStack(spacing: 2) {
                            Text(page.title)
                                .gmFont(page.title.count > 11 ? 30 : 36, .bold)
                                .fixedSize(horizontal: false, vertical: true)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .accessibilityAddTraits(.isHeader)
                            Image("gm_fold_" + page.rawValue).resizable().scaledToFit()
                                .frame(maxWidth: 116, maxHeight: 88).accessibilityHidden(true)
                        }.padding(.leading, 6)
                    }
                    content
                }
                .padding(.horizontal, 14).padding(.top, 8).padding(.bottom, 26)
            }.id(page)
        }
        .foregroundColor(GM.textPrimary)
        .gmMaxWidth(GMLayout.form)
        .background(GM.color(light: page == .home ? 0xF5F8FF : 0xECF2FC, dark: 0x0A0A0C).ignoresSafeArea())
        .accessibilityIdentifier("gm-mail-\(page.title)")
    }
}

struct SettingsProfile: View {
    let name: String?
    let address: String
    let photo: Data?
    var linked = false
    @Environment(\.dynamicTypeSize) private var typeSize
    private var title: String {
        if let name, !name.isEmpty { return name }
        return String(address.prefix { $0 != "@" })
    }
    var body: some View {
        HStack(spacing: 12) {
            AccountAvatar(photo: photo, name: title, address: address, size: linked ? 58 : 64)
                .id(address)
            VStack(alignment: .leading, spacing: 3) {
                Text(title).gmFont(21, .bold)
                Text(address).gmFont(14).foregroundColor(GM.textSecondary)
            }
            .fixedSize(horizontal: false, vertical: true)
            .frame(maxWidth: .infinity, alignment: .leading)
            if linked {
                if !typeSize.isAccessibilitySize {
                    Image("gm_tile_plane").resizable().scaledToFit().frame(width: 58).accessibilityHidden(true)
                }
                Image(systemName: "arrow.up.right").foregroundColor(GM.primaryText)
                    .frame(minHeight: 54, alignment: .top).accessibilityHidden(true)
            }
        }
        .padding(.horizontal, linked ? 12 : 6).padding(.vertical, 12)
        .background(linked ? GM.infoFill : Color.clear, in: RoundedRectangle(cornerRadius: 22))
    }
}

struct SettingsTiles: View {
    let open: (SettingsPage) -> Void
    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 8),
                                 count: typeSize.isAccessibilitySize ? 1 : 2), spacing: 8) {
            ForEach([SettingsPage.mail, .notifications, .privacy, .device]) { page in
                Button { open(page) } label: {
                    VStack(spacing: 5) {
                        HStack(alignment: .top, spacing: 3) {
                            Text(page.title).gmFont(page == .privacy ? 15 : 16, .bold)
                                .fixedSize(horizontal: false, vertical: true)
                                .frame(maxWidth: .infinity, alignment: .leading)
                            Image(systemName: "arrow.up.right").foregroundColor(GM.primaryText).accessibilityHidden(true)
                        }
                        Image("gm_tile_" + page.id).resizable().scaledToFit().frame(height: 102).accessibilityHidden(true)
                    }
                    .padding(12).frame(maxWidth: .infinity, maxHeight: .infinity)
                    .background(page.tint, in: RoundedRectangle(cornerRadius: 18))
                    .contentShape(Rectangle())
                }.accessibilityIdentifier("mail-settings-group-" + page.id)
            }
        }.buttonStyle(.plain).multilineTextAlignment(.leading)
    }
}

struct SettingsCard<Content: View>: View {
    var heading: LocalizedStringKey? = nil
    @ViewBuilder var content: Content
    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            if let heading {
                Text(heading).gmFont(15, .semibold).foregroundColor(GM.textSecondary)
                    .padding(.leading, 6).accessibilityAddTraits(.isHeader)
            }
            VStack(alignment: .leading, spacing: 0) { content }
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(GM.card, in: RoundedRectangle(cornerRadius: 16))
        }
    }
}

struct SettingsLink: View {
    let glyph: GrapGlyph
    let title: String
    var detail = ""
    var external = false
    var destructive = false
    let action: (() -> Void)?
    var body: some View {
        Button { action?() } label: {
            HStack(spacing: 12) {
                GrapSymbol(glyph, size: 22).foregroundColor(destructive ? GM.error : GM.primaryText)
                    .accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 3) {
                    Text(title).gmFont(16, .semibold).foregroundColor(destructive ? GM.error : GM.textPrimary)
                    if !detail.isEmpty { Text(detail).gmFont(13).foregroundColor(GM.textSecondary) }
                }.fixedSize(horizontal: false, vertical: true).frame(maxWidth: .infinity, alignment: .leading)
                if !destructive && action != nil {
                    Image(systemName: external ? "arrow.up.right.square" : "chevron.forward")
                        .font(.footnote).foregroundColor(GM.textSecondary).accessibilityHidden(true)
                }
            }.padding(.horizontal, 16).padding(.vertical, 12)
                .frame(minHeight: 48).contentShape(Rectangle())
        }.buttonStyle(.plain).multilineTextAlignment(.leading)
            .disabled(action == nil)
    }
}

struct SettingsDetail: View {
    let title: LocalizedStringKey
    let value: String
    var body: some View {
        HStack(spacing: 6) {
            Text(title).gmFont(15)
            Spacer()
            if value.lowercased() == "active" {
                Circle().fill(GM.success).frame(width: 8, height: 8)
            }
            Text(value).gmFont(14).foregroundColor(GM.textSecondary)
        }.padding(.horizontal, 16).padding(.vertical, 12)
    }
}

struct SettingsArtHeader: View {
    let title: LocalizedStringKey
    let art: String

    var body: some View {
        HStack(spacing: 4) {
            Text(title).gmFont(31, .bold)
                .fixedSize(horizontal: false, vertical: true)
                .frame(maxWidth: .infinity, alignment: .leading)
                .accessibilityAddTraits(.isHeader)
            Image("gm_detail_" + art).resizable().scaledToFit()
                .frame(width: 92, height: 92).accessibilityHidden(true)
        }
        .foregroundColor(GM.textPrimary)
        .padding(.leading, 6)
    }
}

struct SettingsSheet<Content: View>: View {
    let title: LocalizedStringKey
    let art: String
    let onBack: () -> Void
    var scroll = true
    @ViewBuilder var content: Content

    @Environment(\.verticalSizeClass) private var heightClass
    @Environment(\.dynamicTypeSize) private var textSize
    private var compact: Bool { !scroll && (heightClass == .compact || textSize.isAccessibilitySize) }

    private var page: some View {
        VStack(alignment: .leading, spacing: 10) {
            if !compact { SettingsArtHeader(title: title, art: art) }
            content
        }.padding(.horizontal, 14).padding(.bottom, 24)
    }

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 8) {
                Button(action: onBack) {
                    GrapSymbol(.back, size: 22).frame(width: 44, height: 44).contentShape(Rectangle())
                }.buttonStyle(.plain).accessibilityLabel("Back")
                Text(compact ? title : "GrapMail").gmFont(17, .bold)
                Spacer()
            }.padding(.horizontal, 8).padding(.vertical, 5)
            GMOfflineBanner()
            if scroll {
                ScrollView { page }.scrollDismissesKeyboard(.interactively)
            } else {
                page.frame(maxHeight: .infinity, alignment: .top)
            }
        }
        .foregroundColor(GM.textPrimary)
        .gmMaxWidth(GMLayout.form)
        .background(GM.color(light: 0xECF2FC, dark: 0x0A0A0C).ignoresSafeArea())
    }
}

struct SettingsPanel<Content: View>: View {
    var heading: LocalizedStringKey? = nil
    @ViewBuilder var content: Content

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            if let heading {
                Text(heading).gmFont(17, .semibold).foregroundColor(GM.textPrimary)
                    .accessibilityAddTraits(.isHeader)
            }
            content
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(16)
        .background(GM.card, in: RoundedRectangle(cornerRadius: 18))
        .padding(.bottom, 12)
    }
}
