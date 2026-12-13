import SwiftUI
import UIKit

/// The authenticator-app (TOTP) factor: the switch the web account page has
/// managed and the iOS app had no way to reach. An account that turned it on
/// elsewhere is challenged with it at sign-in, so without an entry here it
/// could not be managed on the phone at all.
///
/// Two states, one screen, because they are the same fact read two ways:
///  - off: prove the password, scan (or type) the one-time secret, confirm a code
///  - on: prove the password AND a current code to turn it off
///
/// The secret and the QR are shown once, held only in this screen's state, and
/// discarded on confirm/cancel/leave. The server keeps ciphertext and can never
/// show them again, so the copy says so rather than pretending a reload will.
/// Nothing here is written to the Keychain or to disk: the enrollment secret
/// lives exactly as long as the screen does.
///
/// Layout is direction-agnostic (leading/trailing, centred QR), so the Arabic,
/// Urdu, Persian and Hebrew builds mirror it without a second arrangement.
@MainActor
struct AuthenticatorAppView: View {
    let onBack: () -> Void

    @State private var enabled = false
    @State private var enabledAt: String?
    @State private var loading = true
    @State private var loadFailed = false
    /// Bumped by Try again; drives the `.task(id:)` read below.
    @State private var reload = 0
    /// The one-time enrollment answer (secret, otpauth URI, QR). Never stored.
    @State private var enrollment: TotpStartResponse?
    @State private var password = ""
    @State private var code = ""
    @State private var busy = false
    @State private var error: String?
    @State private var notice: String?

    var body: some View {
        AccountScreen(
            onBack: onBack,
            illustration: enabled ? "ill_sec_authenticator_enabled" : "ill_sec_authenticator",
            illustrationWidth: 150,
            title: String(localized: "Authenticator app", comment: "Screen title (authenticator app screen)"),
            subtitle: enabled
                ? String(localized: "The authenticator app is a second factor for this account. A 6-digit code from it is required after your password, and it works without a network.", comment: "Screen description under the title (authenticator app screen)")
                : String(localized: "Add an authenticator app and a 6-digit code from it will be required after your password.", comment: "Screen description under the title (authenticator app screen)")
        ) {
            content
            if let notice {
                Text(notice)
                    .gmFont(13)
                    .foregroundColor(GM.success)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.top, 10)
            }
            if let error {
                Text(error)
                    .gmFont(13)
                    .foregroundColor(GM.error)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.top, 10)
            }
        } footer: {
            footer
        }
        .task(id: reload) { await load() }
    }

    // ── the three states ─────────────────────────────────────────────────────

    @ViewBuilder private var content: some View {
        if loading {
            GMSkeletonList(rows: 2, avatar: false)
        } else if loadFailed {
            Text("We could not read this account's authenticator status. Check your connection and try again.")
                .gmFont(13)
                .foregroundColor(GM.textSecondary)
                .fixedSize(horizontal: false, vertical: true)
        } else if enabled {
            enabledContent
        } else if let enrollment {
            enrollmentContent(enrollment)
        } else {
            setupContent
        }
    }

    /// On: what it means, since when, and the two proofs turning it off needs.
    @ViewBuilder private var enabledContent: some View {
        InfoCard {
            HStack(spacing: 8) {
                StatusChip(text: String(localized: "Enabled", comment: "Status chip (authenticator app screen)"), tone: .success)
                if let enabledAt, !enabledAt.isEmpty {
                    Text(securityAbsolute(enabledAt))
                        .gmFont(12)
                        .foregroundColor(GM.textSecondary)
                        .fixedSize(horizontal: false, vertical: true)
                }
                Spacer(minLength: 0)
            }
            Text("To turn it off, prove your password and a current code. Turning it off removes the factor from this account.")
                .gmFont(13)
                .foregroundColor(GM.textSecondary)
                .fixedSize(horizontal: false, vertical: true)
                .padding(.top, 10)
        }
        AppTextField(
            title: String(localized: "Password", comment: "Text field label (authenticator app screen)"),
            value: $password,
            hint: String(localized: "Enter your password", comment: "Text field placeholder (authenticator app screen)"),
            isPassword: true,
            contentType: .password
        )
        .padding(.top, 14)
        CodeCells(length: 6, value: $code)
            .textContentType(.oneTimeCode)
            .padding(.top, 14)
    }

    /// Enrollment: the QR (when the server's payload decodes), the manual key,
    /// and the code that proves the app holds the secret.
    @ViewBuilder private func enrollmentContent(_ enrollment: TotpStartResponse) -> some View {
        Text("Scan this code with your authenticator app, then enter the 6-digit code it shows.")
            .gmFont(13)
            .foregroundColor(GM.textSecondary)
            .fixedSize(horizontal: false, vertical: true)
        if let qr = Self.qrImage(from: enrollment.qrDataUrl) {
            HStack {
                Spacer()
                Image(uiImage: qr)
                    .resizable()
                    .interpolation(.none)
                    .scaledToFit()
                    .frame(width: 200, height: 200)
                    .padding(10)
                    .background(Color.white)
                    .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                Spacer()
            }
            .padding(.top, 12)
        }
        if let secret = enrollment.secret?.nilIfBlank() {
            Text("Can't scan? Enter this key in the app:")
                .gmFont(12)
                .foregroundColor(GM.textSecondary)
                .padding(.top, 12)
            Text(secret)
                .gmFont(15, .semibold, design: .monospaced)
                .foregroundColor(GM.textPrimary)
                .textSelection(.enabled)
                .padding(12)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(RoundedRectangle(cornerRadius: 12, style: .continuous).fill(GM.softFill))
                .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).strokeBorder(GM.border))
                .padding(.top, 6)
        }
        CodeCells(length: 6, value: $code)
            .textContentType(.oneTimeCode)
            .padding(.top, 16)
    }

    /// Off, before setup starts: the password gate, and why it exists.
    @ViewBuilder private var setupContent: some View {
        Text("Your password is checked before the setup code is created, so a session left open on an unlocked phone cannot add a new way into the account.")
            .gmFont(13)
            .foregroundColor(GM.textSecondary)
            .fixedSize(horizontal: false, vertical: true)
        AppTextField(
            title: String(localized: "Password", comment: "Text field label (authenticator app screen)"),
            value: $password,
            hint: String(localized: "Enter your password", comment: "Text field placeholder (authenticator app screen)"),
            isPassword: true,
            contentType: .password
        )
        .padding(.top, 14)
    }

    // ── actions ─────────────────────────────────────────────────────────────

    @ViewBuilder private var footer: some View {
        VStack(spacing: 6) {
            if loading {
                EmptyView()
            } else if loadFailed {
                AccountLink(title: String(localized: "Try again", comment: "Link-style button (authenticator app screen)"), action: { reload += 1 })
            } else if enabled {
                DestructiveActionButton(
                    title: String(localized: "Turn off authenticator app", comment: "Button title (authenticator app screen)"),
                    enabled: !password.isEmpty && code.count == 6,
                    busy: busy,
                    action: { disable() }
                )
            } else if enrollment != nil {
                GradientButton(
                    title: String(localized: "Confirm and turn on", comment: "Button title (authenticator app screen)"),
                    enabled: code.count == 6,
                    busy: busy,
                    action: { confirm() }
                )
                AccountLink(title: String(localized: "Cancel", comment: "Link-style button (authenticator app screen)"), action: {
                    enrollment = nil
                    code = ""
                    error = nil
                })
            } else {
                GradientButton(
                    title: String(localized: "Set up authenticator app", comment: "Button title (authenticator app screen)"),
                    enabled: !password.isEmpty,
                    busy: busy,
                    action: { start() }
                )
            }
        }
    }

    private func load() async {
        loading = true
        loadFailed = false
        guard let token = SessionStore.token else {
            loadFailed = true
            loading = false
            return
        }
        do {
            let profile = try await ApiClient.profile(token: token).profile
            enabled = profile?.totpEnabled == true
            enabledAt = profile?.totpEnabledAt
        } catch {
            loadFailed = true
        }
        loading = false
    }

    private func start() {
        guard !busy, !password.isEmpty else { return }
        busy = true; error = nil; notice = nil
        Task {
            defer { busy = false }
            do {
                guard let token = SessionStore.token else {
                    error = String(localized: "Sign in again.", comment: "Error when the session has expired")
                    return
                }
                let resp = try await ApiClient.totpStart(token: token, password: password)
                guard resp.success else {
                    error = resp.error ?? String(localized: "The setup could not start. Try again.", comment: "Authenticator setup error")
                    return
                }
                enrollment = resp
                password = ""
            } catch {
                self.error = apiMessage(error, fallback: String(localized: "Could not complete the security request. Try again.", comment: "Error message shown when the server gives no reason (authenticator app screen)"))
            }
        }
    }

    private func confirm() {
        guard !busy, code.count == 6 else { return }
        busy = true; error = nil; notice = nil
        Task {
            defer { busy = false }
            do {
                guard let token = SessionStore.token else {
                    error = String(localized: "Sign in again.", comment: "Error when the session has expired")
                    return
                }
                let resp = try await ApiClient.totpConfirm(token: token, code: code)
                guard resp.success else {
                    error = resp.error ?? String(localized: "That code is not correct. Check the app and try again.", comment: "Authenticator code error")
                    return
                }
                enabled = true
                enabledAt = nil
                enrollment = nil
                code = ""
                notice = resp.message ?? String(localized: "Authenticator app is on. It now counts as a second factor at sign-in.", comment: "Confirmation after enabling the authenticator app")
            } catch {
                self.error = apiMessage(error, fallback: String(localized: "Could not complete the security request. Try again.", comment: "Error message shown when the server gives no reason (authenticator app screen)"))
            }
        }
    }

    private func disable() {
        guard !busy, !password.isEmpty, code.count == 6 else { return }
        busy = true; error = nil; notice = nil
        Task {
            defer { busy = false }
            do {
                guard let token = SessionStore.token else {
                    error = String(localized: "Sign in again.", comment: "Error when the session has expired")
                    return
                }
                let resp = try await ApiClient.totpDisable(token: token, password: password, code: code)
                guard resp.success else {
                    error = resp.error ?? String(localized: "That code is not correct. Check the app and try again.", comment: "Authenticator code error")
                    return
                }
                enabled = false
                enabledAt = nil
                password = ""
                code = ""
                notice = resp.message ?? String(localized: "Authenticator app turned off.", comment: "Confirmation after disabling the authenticator app")
            } catch {
                self.error = apiMessage(error, fallback: String(localized: "Could not complete the security request. Try again.", comment: "Error message shown when the server gives no reason (authenticator app screen)"))
            }
        }
    }

    /// The server draws the QR itself as a data: URL. Decoding it here keeps
    /// the app free of a QR library and of any image fetcher that would treat
    /// a data: URL as a network source. Nil (no QR, or an unreadable payload)
    /// simply hides the image: the secret below it is the complete enrollment.
    private static func qrImage(from dataURL: String?) -> UIImage? {
        guard let dataURL, dataURL.hasPrefix("data:image/"),
              let marker = dataURL.range(of: "base64,") else { return nil }
        guard let data = Data(base64Encoded: String(dataURL[marker.upperBound...])) else { return nil }
        return UIImage(data: data)
    }
}
