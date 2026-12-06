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

struct GrapSettingsIdentity: View {
    let address: String
    var body: some View {
        HStack(spacing: 10) {
            GrapIconBadge(glyph: .mail, tone: .blue)
            VStack(alignment: .leading, spacing: 2) {
                Text("GrapMail address").font(.footnote).foregroundStyle(GM.textSecondary)
                    .lineLimit(1).minimumScaleFactor(0.85)
                Text(address).font(.headline).foregroundStyle(GM.textPrimary)
                    .lineLimit(1).minimumScaleFactor(0.85)
                    .textSelection(.enabled)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .padding(16)
        .background(GM.softFill, in: RoundedRectangle(cornerRadius: 24))
        .overlay { RoundedRectangle(cornerRadius: 24).strokeBorder(GM.borderSoft).allowsHitTesting(false) }
    }
}

struct GrapSettingsGroup<Content: View>: View {
    let id: String
    let glyph: GrapGlyph
    let tone: GrapIconTone
    let title: LocalizedStringKey
    let detail: LocalizedStringKey
    @ViewBuilder let content: () -> Content
    @State private var expanded = false
    @Environment(\.dynamicTypeSize) private var dts

    var body: some View {
        VStack(spacing: 0) {
            Button {
                expanded.toggle()
            } label: {
                HStack(spacing: dts >= .xxLarge ? 8 : 12) {
                    GrapIconBadge(glyph: glyph, tone: tone, compact: dts >= .xxLarge)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(title).font(.headline).foregroundStyle(GM.textPrimary)
                            .lineLimit(1).minimumScaleFactor(0.85)
                        Text(detail).font(.footnote).foregroundStyle(GM.textSecondary)
                            .lineLimit(1).minimumScaleFactor(0.85)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    GrapSymbol(.expand, size: 17)
                        .rotationEffect(.degrees(expanded ? 180 : 0))
                        .foregroundStyle(GM.textSecondary)
                        .accessibilityHidden(true)
                }
                .padding(.horizontal, 14)
                .padding(.vertical, 12)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityValue(expanded ? Text("Expanded") : Text("Collapsed"))
            .accessibilityIdentifier("mail-settings-group-\(id)")

            if expanded {
                Divider().overlay(GM.borderSoft).padding(.horizontal, 14)
                VStack(spacing: 0, content: content).padding(.vertical, 4)
            }
        }
        .background(GM.card, in: RoundedRectangle(cornerRadius: 20))
        .overlay { RoundedRectangle(cornerRadius: 20).strokeBorder(GM.borderSoft).allowsHitTesting(false) }
    }
}

struct GrapSettingsAction: View {
    let glyph: GrapGlyph
    let title: LocalizedStringKey
    var destructive = false
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: 12) {
                GrapSymbol(glyph).accessibilityHidden(true)
                Text(title).font(.subheadline.weight(.medium))
                    .lineLimit(1).minimumScaleFactor(0.85)
            }
            .foregroundStyle(destructive ? GM.error : GM.textPrimary)
            .padding(.horizontal, 16).padding(.vertical, 8)
            .frame(maxWidth: .infinity, minHeight: 52, alignment: .leading)
            .background(GM.card, in: RoundedRectangle(cornerRadius: 16))
            .overlay { RoundedRectangle(cornerRadius: 16).strokeBorder(GM.borderSoft).allowsHitTesting(false) }
            .contentShape(Rectangle())
            .multilineTextAlignment(.leading)
        }
        .buttonStyle(.plain)
    }
}
