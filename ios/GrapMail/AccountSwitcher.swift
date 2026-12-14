import SwiftUI

struct AccountSwitcher: View {
    @ObservedObject var mail: MailboxModel
    @ObservedObject var profile: ProfileModel
    let onClose: () -> Void
    let onSwitch: (String) -> Bool
    let onAdd: () -> Void
    let onCreate: () -> Void
    let onProfile: () -> Void
    let onSettings: () -> Void
    let onSignOut: () -> Void

    @State private var accounts: [SessionStore.Account] = []
    @State private var unreads: [String: Int] = [:]
    @State private var savedPhotos: [String: Data] = [:]
    @State private var switchFailed = false

    private var address: String { accounts.first?.address ?? mail.state.accountAddress ?? "" }
    private var name: String {
        profile.state.profile?.name.nilIfBlank() ?? mail.state.accountName?.nilIfBlank() ?? accounts.first?.name ?? ""
    }

    var body: some View {
        VStack(spacing: 0) {
            Text("GrapMail").gmFont(17, .medium)
                .padding(.horizontal, 52).frame(maxWidth: .infinity, minHeight: 56)
                .overlay(alignment: .leading) {
                    Button(action: onClose) {
                        GrapSymbol(.back, size: 22).frame(width: 44, height: 44).contentShape(Rectangle())
                    }.accessibilityLabel("Back").padding(.leading, 8)
                }
            ScrollView {
                VStack(spacing: 0) {
                    identity
                    Text(accounts.count > 1 ? LocalizedStringKey("Switch account") : LocalizedStringKey("Account"))
                        .gmFont(15, .semibold).foregroundColor(GM.primaryText)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(.leading, 8).padding(.top, 28).padding(.bottom, 12)
                    if switchFailed {
                        Text("Could not switch accounts. Try again.").foregroundColor(GM.error).padding(.bottom, 8)
                    }
                    card {
                        ForEach(Array(accounts.dropFirst())) { account in
                            accountRow(account)
                            rule
                        }
                        action("Add another account", .add, onAdd)
                        rule
                        action("Create a new account", .addCircle, onCreate)
                    }
                    Spacer().frame(height: 16)
                    card {
                        action("Settings", .settings, onSettings)
                        rule
                        action("Sign out", .signOut, onSignOut, destructive: true)
                    }
                }
                .padding(.horizontal, 16).padding(.bottom, 28)
                .frame(maxWidth: 540).frame(maxWidth: .infinity)
            }
            .scrollBounceWhenNeeded()
        }
        .foregroundColor(GM.textPrimary).buttonStyle(.plain)
        .background(GM.bg.ignoresSafeArea())
        .task(id: profile.state.busy ? nil : profile.state.profile?.avatarUrl) {
            if !profile.state.busy { profile.loadAvatar() }
        }
        .task {
            profile.load()
            let current = SessionStore.accounts()
            accounts = current
            unreads = [:]
            await withTaskGroup(of: (String, Int?).self) { group in
                for account in current.dropFirst() {
                    let address = account.address
                    group.addTask { (address, await ApiClient.parkedAccountUnread(address)) }
                }
                for await (address, unread) in group {
                    if let unread, !Task.isCancelled { unreads[address] = unread }
                }
            }
        }
    }

    private var identity: some View {
        VStack(spacing: 4) {
            ZStack {
                RadialGradient(colors: [GM.primaryText.opacity(0.17), .clear], center: .center,
                               startRadius: 0, endRadius: 118)
                Path { path in
                    path.move(to: CGPoint(x: 0, y: 48))
                    path.addCurve(to: CGPoint(x: 128, y: 28), control1: CGPoint(x: 52, y: 0),
                                  control2: CGPoint(x: 84, y: 38))
                }
                .stroke(GM.primaryText, style: StrokeStyle(lineWidth: 1, dash: [4, 4]))
                .frame(width: 128, height: 56).offset(x: -64).accessibilityHidden(true)
                Image("gm_tile_plane").resizable().scaledToFit().frame(width: 100)
                    .padding(.trailing, 14).padding(.bottom, 42)
                    .frame(maxWidth: .infinity, alignment: .trailing).accessibilityHidden(true)
                AccountAvatar(photo: profile.state.avatar, name: name, address: address, size: 102)
            }.frame(height: 134)
            if !name.isEmpty && name != address { Text(name).gmFont(24, .bold) }
            Text(address).gmFont(15).foregroundColor(GM.textSecondary)
            Button(action: onProfile) {
                HStack(spacing: 10) {
                    GrapSymbol(.account, size: 21)
                    Text("Manage profile").gmFont(15, .medium)
                }
                .padding(.horizontal, 22).padding(.vertical, 8).frame(minHeight: 48)
                .foregroundColor(GM.primaryText).overlay(Capsule().stroke(GM.primaryText))
                .contentShape(Capsule())
            }.padding(.top, 12)
        }.multilineTextAlignment(.center)
    }

    private func card<Content: View>(@ViewBuilder content: () -> Content) -> some View {
        let shape = RoundedRectangle(cornerRadius: 20, style: .continuous)
        return VStack(spacing: 0, content: content)
            .background(GM.card, in: shape).overlay(shape.strokeBorder(GM.border).allowsHitTesting(false))
    }

    private var rule: some View {
        Rectangle().fill(GM.border).frame(height: 1).padding(.horizontal, 16).accessibilityHidden(true)
    }

    private func accountRow(_ account: SessionStore.Account) -> some View {
        Button {
            switchFailed = !onSwitch(account.address)
        } label: {
            HStack(spacing: 12) {
                AccountAvatar(photo: savedPhotos[account.id], name: account.name, address: account.address, size: 38)
                VStack(alignment: .leading, spacing: 3) {
                    if !account.name.isEmpty && account.name != account.address { Text(account.name).gmFont(16, .semibold) }
                    Text(account.address).gmFont(14).foregroundColor(GM.textSecondary)
                }.multilineTextAlignment(.leading)
                Spacer(minLength: 0)
                if let unread = unreads[account.address], unread > 0 {
                    Text(unread > 99 ? "99+" : String(unread)).gmFont(13, .semibold)
                        .foregroundColor(GM.primaryText).accessibilityLabel("\(unread) unread")
                }
                GrapSymbol(.swapVertical, size: 22).rotationEffect(.degrees(90)).foregroundColor(GM.primaryText)
            }.padding(.horizontal, 16).padding(.vertical, 14).contentShape(Rectangle())
        }
        .task(id: account.id) { await watchPhoto(account) }
    }

    private func action(_ title: LocalizedStringKey, _ icon: GrapGlyph, _ handler: @escaping () -> Void,
                        destructive: Bool = false) -> some View {
        Button(action: handler) {
            HStack(spacing: 16) {
                GrapSymbol(icon, size: 24).foregroundColor(destructive ? GM.error : GM.primaryText)
                Text(title).gmFont(16).foregroundColor(destructive ? GM.error : GM.textPrimary)
                    .multilineTextAlignment(.leading)
                Spacer(minLength: 0)
                if !destructive { GrapSymbol(.chevron, size: 18).foregroundColor(GM.textSecondary) }
            }.padding(.horizontal, 18).padding(.vertical, 12).frame(minHeight: 56).contentShape(Rectangle())
        }
    }

    private func watchPhoto(_ account: SessionStore.Account) async {
        if let cached = await AccountPhotoCache.read(token: account.token), !Task.isCancelled {
            savedPhotos[account.id] = cached
        }
        var revision = ""
        // A parked account with a dead bearer retried every three seconds for
        // as long as the account page existed — forever. Five consecutive
        // failures is terminal for this watch; one healthy pass resets it.
        var failures = 0
        while !Task.isCancelled, failures < 5,
              let token = await ApiClient.pushBearer(for: account.address) {
            do {
                let latest = try await ApiClient.watchAvatar(token: token, revision: revision)
                if latest != revision {
                    let photo = latest == "none" ? nil : try await ApiClient.avatarBytes(token: token, revision: latest)
                    guard !Task.isCancelled else { return }
                    savedPhotos[account.id] = photo
                    AccountPhotoCache.store(photo, token: token)
                    revision = latest
                }
                failures = 0
            } catch {
                if let apiError = error as? ApiError,
                   case let .http(_, code, _) = apiError, code == "AVATAR_CHANGED" { failures = 0; continue }
                if Task.isCancelled { return }
                failures += 1
                if failures >= 5 { return }
                try? await Task.sleep(nanoseconds: 3_000_000_000)
            }
        }
    }
}

extension View {
    @ViewBuilder
    func grapMailSheetSurface() -> some View {
        if #available(iOS 16.4, *) {
            presentationBackground(GM.card)
                .presentationCornerRadius(28)
        } else {
            self
        }
    }
}

private extension View {
    @ViewBuilder
    func scrollBounceWhenNeeded() -> some View {
        if #available(iOS 16.4, *) { scrollBounceBehavior(.basedOnSize) }
        else { self }
    }
}
