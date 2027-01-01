import SwiftUI

// MARK: - SignInWithGrapseeOverlay
//
// Bottom sheet rendered as a system-level overlay over the requesting app's
// content. The overlay never navigates to a separate page — it stays anchored
// within the host app. The sequence is:
//   1. Load the native session (shows requesting app's name, logo, scopes).
//   2. User picks an account from the signed-in GrapMail accounts.
//   3. If consent is needed, show the scope list and "Allow" button.
//   4. Approve → deeplink carries a one-time code back to the requester.
//   5. Cancel → deny the session and redirect with error.
//
// Tokens never travel on the deep link URL. The requesting app swaps the
// one-time code for tokens over a backend channel.

struct SignInWithGrapseeOverlay: View {
    let sessionId: String
    let onClose: () -> Void
    let onNeedSignIn: () -> Void

    @State private var request: NativeSignInRequest?
    @State private var accounts: [SessionStore.Account] = []
    @State private var consent = false
    @State private var selected: SessionStore.Account?
    @State private var error: String?
    @State private var busy = false
    @State private var loaded = false

    var body: some View {
        ZStack(alignment: .bottom) {
            // Scrim — tap to cancel
            GM.scrim
                .ignoresSafeArea()
                .onTapGesture { Task { await deny() } }

            // Sheet
            VStack(alignment: .leading, spacing: 0) {
                // Handle bar
                HStack {
                    Spacer()
                    RoundedRectangle(cornerRadius: 2)
                        .fill(GM.border)
                        .frame(width: 36, height: 4)
                    Spacer()
                }
                .padding(.top, 10)
                .padding(.bottom, 18)

                // Header: Grapsee branding
                HStack(spacing: 10) {
                    Image("GrapMailLogo")
                        .resizable()
                        .scaledToFit()
                        .frame(width: 20, height: 20)
                    Text("Sign in with Grapsee")
                        .gmFont(13, .semibold)
                        .foregroundColor(GM.textSecondary)
                    Spacer()
                    Button { Task { await deny() } } label: {
                        Image(systemName: "xmark")
                            .foregroundColor(GM.textSecondary)
                            .font(.system(size: 13, weight: .medium))
                            .frame(width: 28, height: 28)
                            .background(Circle().fill(GM.softFill))
                    }
                    .buttonStyle(.plain)
                    .disabled(busy)
                }
                .padding(.horizontal, 22)

                Divider()
                    .background(GM.border)
                    .padding(.vertical, 14)
                    .padding(.horizontal, 22)

                ScrollView(showsIndicators: false) {
                    VStack(alignment: .leading, spacing: 14) {

                        // Requesting app details
                        if let request {
                            AppIdentityHeader(request: request, consent: consent)
                        } else {
                            Text("Checking sign-in request…")
                                .gmFont(18, .semibold)
                                .foregroundColor(GM.textPrimary)
                        }

                        // Error banner
                        if let error {
                            ErrorBanner(message: error)
                        }

                        // No accounts — prompt to sign in to GrapMail
                        if loaded && accounts.isEmpty && error == nil {
                            VStack(alignment: .leading, spacing: 10) {
                                Text("Sign in to GrapMail first, then return to this request.")
                                    .gmFont(14)
                                    .foregroundColor(GM.textSecondary)
                                Button(action: onNeedSignIn) {
                                    Text("Sign in to GrapMail")
                                        .gmFont(15, .semibold)
                                        .frame(maxWidth: .infinity)
                                        .padding(.vertical, 13)
                                }
                                .buttonStyle(.borderedProminent)
                                .tint(GM.primarySolid)
                                .disabled(busy)
                            }
                        }

                        // Account picker
                        if !consent {
                            ForEach(accounts) { account in
                                AccountRow(account: account, busy: busy) {
                                    Task { await choose(account) }
                                }
                            }
                        }

                        // Consent step
                        if consent {
                            // Selected account confirmation
                            if let selected {
                                SelectedAccountChip(account: selected)
                            }

                            // Scope list
                            if let request {
                                ConsentScopeList(scopes: request.scopes)
                            }

                            // Allow button
                            Button {
                                Task {
                                    guard let account = selected else { return }
                                    await choose(account, forceConsent: true)
                                }
                            } label: {
                                Text("Allow")
                                    .gmFont(15, .semibold)
                                    .frame(maxWidth: .infinity)
                                    .padding(.vertical, 13)
                            }
                            .buttonStyle(.borderedProminent)
                            .tint(GM.primarySolid)
                            .disabled(busy || selected == nil)
                        }

                        // Cancel / deny
                        Button { Task { await deny() } } label: {
                            Text("Cancel")
                                .gmFont(14, .medium)
                                .foregroundColor(GM.textPrimary)
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 11)
                        }
                        .buttonStyle(.bordered)
                        .tint(GM.border)
                        .disabled(busy)
                    }
                    .padding(.horizontal, 22)
                    .padding(.bottom, 32)
                }
            }
            .background(GM.card)
            .clipShape(RoundedRectangle(cornerRadius: 24, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 24, style: .continuous)
                    .strokeBorder(GM.border, lineWidth: 1)
            )
            .shadow(color: .black.opacity(0.14), radius: 24, x: 0, y: -4)
            .padding(.horizontal, 0)
            .ignoresSafeArea(edges: .bottom)
        }
        .task {
            loaded = false
            do {
                request = try await SignInWithGrapsee.load(sessionId)
                accounts = SessionStore.accounts()
            } catch {
                self.error = error.localizedDescription
            }
            loaded = true
        }
    }

    // MARK: - Actions

    private func choose(_ account: SessionStore.Account, forceConsent: Bool = false) async {
        busy = true
        defer { busy = false }
        selected = account
        self.error = nil
        do {
            let token = await ApiClient.pushBearer(for: account.address) ?? account.token
            let result = try await SignInWithGrapsee.approve(
                sessionId: sessionId,
                token: token,
                consent: forceConsent || consent
            )
            if result == "consent_required" {
                self.consent = true
            } else {
                SignInWithGrapsee.openRedirect(result)
                onClose()
            }
        } catch {
            self.error = error.localizedDescription
        }
    }

    private func deny() async {
        guard !busy else { return }
        busy = true
        defer { busy = false }
        do {
            let redirect = try await SignInWithGrapsee.deny(sessionId: sessionId)
            SignInWithGrapsee.openRedirect(redirect)
            onClose()
        } catch {
            self.error = error.localizedDescription
        }
    }
}

// MARK: - Sub-views

private struct AppIdentityHeader: View {
    let request: NativeSignInRequest
    let consent: Bool

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            if request.clientVerified {
                HStack(spacing: 5) {
                    Image(systemName: "checkmark.seal.fill")
                        .font(.system(size: 11, weight: .semibold))
                        .foregroundColor(GM.successInk)
                    Text("Verified app")
                        .gmFont(11, .semibold)
                        .foregroundColor(GM.successInk)
                }
                .padding(.horizontal, 9)
                .padding(.vertical, 4)
                .background(Capsule().fill(GM.successChipBg))
            }
            Text(
                consent
                    ? "Allow \(request.clientName) to access your Grapsee account"
                    : "Choose an account"
            )
            .gmFont(22, .semibold)
            .foregroundColor(GM.textPrimary)
            Text(
                request.redirectHost.isEmpty
                    ? "to continue to \(request.clientName)"
                    : "to continue to \(request.clientName) (\(request.redirectHost))"
            )
            .gmFont(13)
            .foregroundColor(GM.textSecondary)

            // Legal links
            if request.policyUri != nil || request.tosUri != nil {
                HStack(spacing: 12) {
                    if let policyUri = request.policyUri, let url = URL(string: policyUri) {
                        Link("Privacy policy", destination: url)
                            .gmFont(11)
                            .foregroundColor(GM.primaryText)
                    }
                    if let tosUri = request.tosUri, let url = URL(string: tosUri) {
                        Link("Terms of service", destination: url)
                            .gmFont(11)
                            .foregroundColor(GM.primaryText)
                    }
                }
            }
        }
    }
}

private struct AccountRow: View {
    let account: SessionStore.Account
    let busy: Bool
    let action: () -> Void

    var body: some View {
        let display = account.name.isEmpty ? account.address : account.name
        Button(action: action) {
            HStack(spacing: 12) {
                GMAvatarView(address: account.address, displayName: account.name, size: 40)
                VStack(alignment: .leading, spacing: 2) {
                    Text(display)
                        .gmFont(14, .medium)
                        .foregroundColor(GM.textPrimary)
                        .lineLimit(1)
                    Text(account.address)
                        .gmFont(12)
                        .foregroundColor(GM.textSecondary)
                        .lineLimit(1)
                }
                Spacer()
                Text("Continue")
                    .gmFont(13, .medium)
                    .foregroundColor(GM.primaryText)
                Image(systemName: "chevron.right")
                    .font(.system(size: 11, weight: .medium))
                    .foregroundColor(GM.primaryText)
            }
            .padding(14)
            .background(
                RoundedRectangle(cornerRadius: 14, style: .continuous)
                    .strokeBorder(GM.border)
                    .background(
                        RoundedRectangle(cornerRadius: 14, style: .continuous)
                            .fill(GM.card)
                    )
            )
        }
        .buttonStyle(.plain)
        .disabled(busy)
    }
}

private struct SelectedAccountChip: View {
    let account: SessionStore.Account

    var body: some View {
        let display = account.name.isEmpty ? account.address : account.name
        HStack(spacing: 10) {
            GMAvatarView(address: account.address, displayName: account.name, size: 32)
            VStack(alignment: .leading, spacing: 1) {
                Text(display)
                    .gmFont(13, .medium)
                    .foregroundColor(GM.textPrimary)
                Text(account.address)
                    .gmFont(11)
                    .foregroundColor(GM.textSecondary)
            }
            Spacer()
        }
        .padding(12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(
            RoundedRectangle(cornerRadius: 12, style: .continuous)
                .fill(GM.softFill)
        )
    }
}

private struct ConsentScopeList: View {
    let scopes: [NativeSignInScope]

    // Sensitivity order: sensitive first, then standard, basic last.
    var sortedScopes: [NativeSignInScope] {
        let order = ["sensitive", "standard", "basic"]
        return scopes.sorted {
            (order.firstIndex(of: $0.sensitivity) ?? 99)
            < (order.firstIndex(of: $1.sensitivity) ?? 99)
        }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("Permissions requested")
                .gmFont(13, .semibold)
                .foregroundColor(GM.textPrimary)

            ForEach(sortedScopes, id: \.name) { scope in
                HStack(alignment: .top, spacing: 10) {
                    // Sensitivity indicator
                    Circle()
                        .fill(sensitivityColor(scope.sensitivity))
                        .frame(width: 7, height: 7)
                        .padding(.top, 5)

                    VStack(alignment: .leading, spacing: 2) {
                        Text(scope.description)
                            .gmFont(13)
                            .foregroundColor(GM.textPrimary)
                        Text(scope.name)
                            .gmFont(11)
                            .foregroundColor(GM.textTertiary)
                    }
                }
            }
        }
        .padding(14)
        .background(
            RoundedRectangle(cornerRadius: 12, style: .continuous)
                .fill(GM.softFill)
        )
    }

    private func sensitivityColor(_ s: String) -> Color {
        switch s {
        case "sensitive": return GM.warning
        default: return GM.textSecondary
        }
    }
}

private struct ErrorBanner: View {
    let message: String

    var body: some View {
        HStack(alignment: .top, spacing: 10) {
            Image(systemName: "exclamationmark.triangle")
                .font(.system(size: 13))
                .foregroundColor(GM.onErrorContainer)
            Text(message)
                .gmFont(13)
                .foregroundColor(GM.onErrorContainer)
                .fixedSize(horizontal: false, vertical: true)
        }
        .padding(13)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(
            RoundedRectangle(cornerRadius: 10, style: .continuous)
                .fill(GM.errorContainer)
        )
    }
}
