import SwiftUI
import UIKit

private let nativeSignInScopes: Set<String> = ["openid", "profile", "email"]

private func safeHttpsURL(_ raw: String?) -> URL? {
    guard let trimmed = raw?.trimmingCharacters(in: .whitespacesAndNewlines),
          trimmed.lowercased().hasPrefix("https://"),
          let url = URL(string: trimmed),
          url.scheme?.lowercased() == "https",
          let host = url.host, !host.isEmpty else { return nil }
    return url
}

/// Native "Sign in with Grapsee" overlay sheet (Google-style account picker + granular consent).
///
/// Triggered by `grapmail://signin?session=<gns_...>` or
/// `https://grapsee.com/oauth/native/signin?session=<gns_...>`.
struct NativeSignInSheet: View {
    let sessionId: String
    let onUseAnotherAccount: () -> Void
    let onCreateAccount: () -> Void
    let onDismiss: () -> Void

    @State private var loading = true
    @State private var busy = false
    @State private var errorMessage: String?
    @State private var session: NativeOAuthSessionDto?
    @State private var accounts: [SessionStore.Account] = []
    @State private var rememberedSignedOut: [RememberedAccount] = []
    @State private var consentAccount: SessionStore.Account?
    @State private var consentScopes: [NativeOAuthScopeDetail] = []
    @State private var selectedScopes: Set<String> = []

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 16) {
                    Image(systemName: "envelope.circle.fill")
                        .font(.system(size: 38))
                        .foregroundStyle(Color.accentColor)
                        .padding(.top, 8)

                    if let acct = consentAccount {
                        consentBody(for: acct)
                    } else {
                        pickerBody
                    }
                }
                .padding(.horizontal, 24)
                .padding(.bottom, 28)
            }
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") { cancelAndDeny() }
                        .disabled(busy)
                }
            }
        }
        .task(id: sessionId) {
            await load()
        }
        .onReceive(NotificationCenter.default.publisher(for: .gmSessionChanged)) { _ in
            refreshAccounts()
        }
    }

    private func refreshAccounts() {
        accounts = SessionStore.accounts()
        rememberedSignedOut = RememberedAccounts.signedOutAccounts()
    }

    @ViewBuilder
    private var pickerBody: some View {
        let clientName = (session?.client.name.isEmpty == false) ? session!.client.name : "Grapsee"
        VStack(spacing: 6) {
            Text("Sign in with Grapsee")
                .font(.title3.weight(.semibold))
            Text(session != nil ? "Choose an account to continue to \(clientName)" : "Loading sign-in request…")
                .font(.subheadline)
                .foregroundStyle(.secondary)
                .multilineTextAlignment(.center)
            if session?.client.verified == true {
                Text("✓ Verified app")
                    .font(.caption.weight(.medium))
                    .foregroundStyle(Color.accentColor)
            }
        }

        if loading {
            ProgressView()
                .padding(.vertical, 28)
        } else if session == nil {
            Text(errorMessage ?? "This sign-in link is invalid or expired.")
                .font(.subheadline)
                .foregroundStyle(.red)
                .multilineTextAlignment(.center)
            Button("Close", action: onDismiss)
                .buttonStyle(.bordered)
                .frame(maxWidth: .infinity)
        } else {
            if !accounts.isEmpty || !rememberedSignedOut.isEmpty {
                VStack(spacing: 0) {
                    ForEach(Array(accounts.enumerated()), id: \.element.id) { idx, acct in
                        if idx > 0 { Divider() }
                        Button {
                            submitApproval(account: acct, consent: false)
                        } label: {
                            HStack(spacing: 12) {
                                let initial = String((acct.name.isEmpty ? acct.address : acct.name).prefix(1)).uppercased()
                                ZStack {
                                    Circle().fill(Color.accentColor)
                                    Text(initial.isEmpty ? "G" : initial)
                                        .font(.headline)
                                        .foregroundStyle(.white)
                                }
                                .frame(width: 40, height: 40)

                                VStack(alignment: .leading, spacing: 2) {
                                    Text(acct.name.isEmpty ? acct.address.components(separatedBy: "@").first ?? acct.address : acct.name)
                                        .font(.subheadline.weight(.semibold))
                                        .foregroundStyle(.primary)
                                        .lineLimit(1)
                                    Text(acct.address)
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                        .lineLimit(1)
                                }
                                Spacer()
                                if busy {
                                    ProgressView().controlSize(.small)
                                }
                            }
                            .padding(.horizontal, 14)
                            .padding(.vertical, 12)
                            .contentShape(Rectangle())
                        }
                        .disabled(busy)
                    }
                    ForEach(Array(rememberedSignedOut.enumerated()), id: \.element.id) { idx, rec in
                        if !accounts.isEmpty || idx > 0 { Divider() }
                        Button {
                            onUseAnotherAccount()
                        } label: {
                            HStack(spacing: 12) {
                                let label = rec.displayName.isEmpty
                                    ? (rec.address.components(separatedBy: "@").first ?? rec.address)
                                    : rec.displayName
                                let initial = String(label.prefix(1)).uppercased()
                                ZStack {
                                    Circle().fill(Color(.tertiarySystemFill))
                                    Text(initial.isEmpty ? "G" : initial)
                                        .font(.headline)
                                        .foregroundStyle(.primary)
                                }
                                .frame(width: 40, height: 40)

                                VStack(alignment: .leading, spacing: 2) {
                                    Text(label)
                                        .font(.subheadline.weight(.semibold))
                                        .foregroundStyle(.primary)
                                        .lineLimit(1)
                                    Text("\(rec.address) · Signed out")
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                        .lineLimit(1)
                                }
                                Spacer()
                            }
                            .padding(.horizontal, 14)
                            .padding(.vertical, 12)
                            .contentShape(Rectangle())
                        }
                        .disabled(busy)
                    }
                }
                .background(Color(.secondarySystemBackground))
                .clipShape(RoundedRectangle(cornerRadius: 14))
            } else {
                Text("No GrapMail account is signed in on this device yet.")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                    .multilineTextAlignment(.center)
            }

            if let errorMessage {
                Text(errorMessage)
                    .font(.footnote)
                    .foregroundStyle(.red)
                    .multilineTextAlignment(.center)
            }

            VStack(spacing: 10) {
                Button(accounts.isEmpty && rememberedSignedOut.isEmpty ? "Sign in to GrapMail" : "Use another account") {
                    onUseAnotherAccount()
                }
                .buttonStyle(.bordered)
                .frame(maxWidth: .infinity)
                .disabled(busy)

                Button("Create a GrapMail account") {
                    onCreateAccount()
                }
                .buttonStyle(.bordered)
                .frame(maxWidth: .infinity)
                .disabled(busy)
            }
        }
    }

    @ViewBuilder
    private func consentBody(for acct: SessionStore.Account) -> some View {
        let clientName = (session?.client.name.isEmpty == false) ? session!.client.name : "this app"
        let items = consentScopes.isEmpty
            ? (session?.scopes ?? []).map { NativeOAuthScopeDetail(name: $0, description: $0) }
            : consentScopes
        let signInCount = items.filter { nativeSignInScopes.contains($0.name) }.count
        let nonSignInCount = items.count - signInCount
        let granular = (signInCount >= 1 && nonSignInCount >= 1) || nonSignInCount >= 2
        let effectiveGranted = items.map(\.name).filter { nativeSignInScopes.contains($0) || selectedScopes.contains($0) }

        VStack(spacing: 6) {
            Text("\(clientName) wants access to your Grapsee Account")
                .font(.title3.weight(.semibold))
                .multilineTextAlignment(.center)
            Text(acct.address)
                .font(.caption)
                .foregroundStyle(.secondary)
            if session?.client.verified == true {
                Text("✓ Verified Grapsee app")
                    .font(.caption.weight(.medium))
                    .foregroundStyle(Color.accentColor)
            }
        }

        VStack(alignment: .leading, spacing: 10) {
            Text(granular ? "Select what \(clientName) can access:" : "This will allow \(clientName) to:")
                .font(.footnote.weight(.semibold))
            ForEach(items) { item in
                let isSignIn = nativeSignInScopes.contains(item.name)
                let checked = isSignIn || selectedScopes.contains(item.name)
                Button {
                    guard granular, !isSignIn, !busy else { return }
                    if selectedScopes.contains(item.name) {
                        selectedScopes.remove(item.name)
                    } else {
                        selectedScopes.insert(item.name)
                    }
                } label: {
                    HStack(alignment: .top, spacing: 10) {
                        if granular {
                            Image(systemName: checked ? "checkmark.square.fill" : "square")
                                .foregroundStyle(isSignIn ? Color.secondary : Color.accentColor)
                                .padding(.top, 2)
                        } else {
                            Circle()
                                .fill(Color.accentColor)
                                .frame(width: 6, height: 6)
                                .padding(.top, 6)
                        }
                        VStack(alignment: .leading, spacing: 2) {
                            Text(item.description.isEmpty ? item.name : item.description)
                                .font(.subheadline)
                                .foregroundStyle(.primary)
                                .multilineTextAlignment(.leading)
                            if item.sensitivity == "sensitive" || item.sensitivity == "restricted" {
                                Text("Sensitive permission (\(item.name))")
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                            }
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                .buttonStyle(.plain)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(14)
        .background(Color(.secondarySystemBackground))
        .clipShape(RoundedRectangle(cornerRadius: 14))

        let policyURL = safeHttpsURL(session?.client.policyUri)
        let tosURL = safeHttpsURL(session?.client.tosUri)
        let websiteURL = safeHttpsURL(session?.client.clientUri)
        if policyURL != nil || tosURL != nil || websiteURL != nil {
            HStack(spacing: 16) {
                if let policyURL {
                    Link("Privacy Policy", destination: policyURL).font(.caption)
                }
                if let tosURL {
                    Link("Terms of Service", destination: tosURL).font(.caption)
                }
                if let websiteURL {
                    Link("Website", destination: websiteURL).font(.caption)
                }
            }
        }

        if let errorMessage {
            Text(errorMessage)
                .font(.footnote)
                .foregroundStyle(.red)
                .multilineTextAlignment(.center)
        }

        HStack(spacing: 12) {
            Button("Cancel") { cancelAndDeny() }
                .buttonStyle(.bordered)
                .frame(maxWidth: .infinity)
                .disabled(busy)

            Button {
                submitApproval(
                    account: acct,
                    consent: true,
                    grantedScopes: granular ? effectiveGranted : nil
                )
            } label: {
                if busy {
                    ProgressView().controlSize(.small)
                } else {
                    Text("Continue")
                }
            }
            .buttonStyle(.borderedProminent)
            .frame(maxWidth: .infinity)
            .disabled(busy || effectiveGranted.isEmpty)
        }

        Button("Choose a different account") {
            consentAccount = nil
            errorMessage = nil
        }
        .font(.footnote)
        .disabled(busy)
    }

    private func load() async {
        loading = true
        errorMessage = nil
        refreshAccounts()
        do {
            let dto = try await NativeOAuthApi.getSession(sessionId: sessionId)
            if dto.status != "pending" {
                errorMessage = "This sign-in request has already been completed or expired."
            } else {
                session = dto
            }
        } catch {
            errorMessage = error.localizedDescription
        }
        loading = false
    }

    private func submitApproval(account: SessionStore.Account, consent: Bool, grantedScopes: [String]? = nil) {
        guard !busy else { return }
        busy = true
        errorMessage = nil
        Task {
            let bearer = await ApiClient.pushBearer(for: account.address) ?? account.token
            do {
                let reply = try await NativeOAuthApi.approve(
                    sessionId: sessionId,
                    bearerToken: bearer,
                    consent: consent,
                    grantedScopes: grantedScopes
                )
                busy = false
                if reply.consentRequired {
                    let details = reply.scopeDetails.isEmpty
                        ? ((session?.scopeDetails.isEmpty == false)
                            ? session!.scopeDetails
                            : (session?.scopes ?? []).map { NativeOAuthScopeDetail(name: $0, description: $0) })
                        : reply.scopeDetails
                    consentAccount = account
                    consentScopes = details
                    selectedScopes = Set(details.map(\.name))
                } else {
                    openRedirectAndClose(reply.redirect)
                }
            } catch {
                busy = false
                errorMessage = error.localizedDescription
            }
        }
    }

    private func cancelAndDeny() {
        guard !busy else { return }
        busy = true
        Task {
            let redirect = (try? await NativeOAuthApi.deny(sessionId: sessionId))?.redirect
            busy = false
            openRedirectAndClose(redirect)
        }
    }

    private func openRedirectAndClose(_ redirect: String?) {
        if let redirect, let url = URL(string: redirect) {
            UIApplication.shared.open(url)
        }
        onDismiss()
    }
}
