import SwiftUI

/// The conversation's primary actions, pinned outside the scroll view.
struct QuickReplyBar: View {
    let onReply: () -> Void
    let onReplyAll: () -> Void
    let onForward: () -> Void

    var body: some View {
        ViewThatFits(in: .horizontal) {
            actions(showLabels: true)
            actions(showLabels: false)
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 8)
        .gmMaxWidth(ReaderLayout.column + 24)
        .background(GM.bg)
        .overlay(alignment: .top) { Divider().overlay(GM.border) }
    }

    private func actions(showLabels: Bool) -> some View {
        HStack(spacing: 8) {
            action("Reply", icon: "arrowshape.turn.up.left", showLabel: showLabels, onTap: onReply)
                .accessibilityIdentifier("mail-quick-reply")
            action("Forward", icon: "arrowshape.turn.up.right", showLabel: showLabels, onTap: onForward)
                .accessibilityIdentifier("mail-forward")
            Menu {
                Button(action: onReplyAll) {
                    Label { Text("Reply all") } icon: { GrapInterfaceIcon("arrowshape.turn.up.left.2") }
                }
                .accessibilityIdentifier("mail-reply-all")
            } label: {
                GrapInterfaceIcon("ellipsis")
                    .gmFont(17, .semibold)
                    .foregroundStyle(GM.textPrimary)
                    .frame(width: 44, height: 44)
                    .contentShape(Rectangle())
            }
            .accessibilityLabel(Text("Reply options", tableName: "Reader"))
            .accessibilityIdentifier("mail-reply-more")
        }
    }

    private func action(_ title: LocalizedStringKey, icon: String, showLabel: Bool, onTap: @escaping () -> Void) -> some View {
        Button(action: onTap) {
            HStack(spacing: 6) {
                GrapInterfaceIcon(icon, size: 16, maximumSize: 24)
                if showLabel { Text(title).lineLimit(1) }
            }
                .gmFont(14, .medium)
                .foregroundStyle(GM.textPrimary)
                .fixedSize(horizontal: true, vertical: false)
                .padding(.horizontal, 6)
                .frame(maxWidth: .infinity, minHeight: 44)
                .background(Capsule().fill(GM.softFill))
        }
        .buttonStyle(.plain)
        .accessibilityLabel(Text(title))
    }
}
