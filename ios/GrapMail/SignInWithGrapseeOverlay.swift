import SwiftUI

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
        ZStack {
            Color.black.opacity(0.4).ignoresSafeArea()
            VStack(alignment: .leading, spacing: 12) {
                Text("Sign in with Grapsee").font(.headline)
                Text(request.map { "\($0.clientName) wants to use a GrapMail account." } ?? "Loading the request…")
                    .font(.subheadline)
                if let request {
                    Text("Requested access: \(request.scopes.isEmpty ? "none listed" : request.scopes.joined(separator: ", "))")
                        .font(.footnote)
                    Text("Returns to: \(request.redirectUri.isEmpty ? "the requesting app" : request.redirectUri)")
                        .font(.footnote)
                        .foregroundColor(.secondary)
                }
                if let error { Text(error).foregroundColor(.red).font(.footnote) }
                if loaded && accounts.isEmpty && error == nil {
                    Text("Sign in to GrapMail first, then return to this request.")
                    Button("Sign in to GrapMail", action: onNeedSignIn)
                        .disabled(busy)
                }
                ForEach(accounts) { account in
                    Button {
                        Task { await choose(account) }
                    } label: {
                        HStack {
                            VStack(alignment: .leading) {
                                Text(account.name.isEmpty ? account.address : account.name)
                                Text(account.address).font(.caption).foregroundColor(.secondary)
                            }
                            Spacer()
                            Text("Continue")
                        }
                    }
                    .disabled(busy)
                }
                if consent {
                    Button("Allow") {
                        Task {
                            guard let account = selected else { return }
                            await choose(account, consent: true)
                        }
                    }
                    .disabled(busy || selected == nil)
                }
                Button("Cancel") { Task { await deny() } }
                    .disabled(busy)
            }
            .padding(20)
            .background(.background)
            .clipShape(RoundedRectangle(cornerRadius: 16))
            .padding(24)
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

    private func choose(_ account: SessionStore.Account, consent: Bool = false) async {
        busy = true
        defer { busy = false }
        selected = account
        do {
            let token = await ApiClient.pushBearer(for: account.address) ?? account.token
            let result = try await SignInWithGrapsee.approve(sessionId: sessionId, token: token, consent: consent || self.consent)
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
