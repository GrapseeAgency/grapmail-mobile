import SwiftUI

/// Sign in — founder design verbatim: wordmark header, "Welcome back 👋", the
/// bordered card holding both fields, the reset link, the gradient CTA, OR, and
/// the create-account line. A challenged sign-in hands off to its own screen.
struct SignInView: View {
    @ObservedObject var model: RecoveryModel
    let onSignedIn: (String) -> Void
    var onBack: (() -> Void)? = nil
    let onSignUp: () -> Void
    let onForgotPassword: () -> Void
    let onNeedSecondFactor: () -> Void
    var onNeedEmailVerification: () -> Void = {}
    // MARK: Round 8 — B (welcome-back)
    /// A line to show above the form on arrival — the server's reason when a
    /// welcome-back account turned out to be blocked (spec §2.3).
    var notice: String? = nil

    @State private var identifier = ""
    @State private var password = ""
    @State private var error: String?
    @State private var busy = false
    // The passkey path keeps its own busy/error pair: a cancelled system sheet
    // or a refused credential must never leave the password form's state
    // dirty, and the Sign In button's enablement must not wait on the sheet.
    @State private var passkeyBusy = false
    @State private var passkeyError: String?

    var body: some View {
        ZStack(alignment: .topTrailing) {
            // The decorative field is an overlay of the BACKGROUND, not a
            // ZStack sibling. As a fixed 520-point sibling it decided the
            // ZStack's width, so on a 402-point screen the entire form was laid
            // out 59 points wider than the screen on each side: the title, the
            // fields and the Sign In button all ran off both edges (photographed
            // by the walk as "elcome back" and clipped fields). A view attached
            // to the background cannot change its parent's layout size.
            GM.bg
                .ignoresSafeArea()
                .overlay(alignment: .topTrailing) {
                    DecorativeBlobs()
                        .frame(width: 520, height: 320)
                }
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    AccountHeader(onBack: onBack)
                    Text("Welcome back 👋")
                        .gmFont(28, .bold, maxSize: 44)
                        .foregroundColor(GM.textPrimary)
                        .padding(.top, 6)
                    Text("Sign in to your GrapMail account and get back to what matters.")
                        .gmFont(15)
                        .lineSpacing(5)
                        .foregroundColor(GM.textSecondary)
                        .fixedSize(horizontal: false, vertical: true)
                        .padding(.top, 8)

                    VStack(spacing: 16) {
                        AppTextField(
                            title: String(localized: "Email address or phone number", comment: "Text field label (sign in screen)"),
                            value: $identifier,
                            hint: String(localized: "you@grapsee.com", comment: "Sign-in field placeholder; keep the example email address and phone number unchanged"),
                            keyboardType: .emailAddress,
                            leadingIcon: "envelope",
                            contentType: .username
                        )
                        AppTextField(
                            title: String(localized: "Password", comment: "Text field label (sign in screen)"),
                            value: $password,
                            hint: String(localized: "Enter your password", comment: "Text field placeholder (sign in screen)"),
                            isPassword: true,
                            leadingIcon: "lock",
                            contentType: .password
                        )
                        // Return on the password field signs in, the way every
                        // sign-in form on iOS behaves.
                        .submitLabel(.go)
                        .onSubmit {
                            if !identifier.isEmpty && !password.isEmpty && !busy && !passkeyBusy { submit() }
                        }
                    }
                    .padding(16)
                    .background(RoundedRectangle(cornerRadius: GMShape.card, style: .continuous).fill(GM.card))
                    .overlay(RoundedRectangle(cornerRadius: GMShape.card, style: .continuous).strokeBorder(GM.border))
                    .padding(.top, 26)

                    HStack {
                        Spacer()
                        Button(action: onForgotPassword) {
                            Text("Forgot password?")
                                .gmFont(.captionMedium)
                                .foregroundColor(GM.primaryText)
                                .frame(minHeight: 44)
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .padding(.top, 2)
                    }

                    if let error {
                        Text(error)
                            .gmFont(.caption)
                            .foregroundColor(GM.error)
                            .padding(.top, 10)
                    }
                    if let passkeyError {
                        Text(passkeyError)
                            .gmFont(.caption)
                            .foregroundColor(GM.error)
                            .padding(.top, 10)
                    }

                    GradientButton(
                        title: String(localized: "Sign In", comment: "Button title (sign in screen)"),
                        enabled: !identifier.isEmpty && !password.isEmpty,
                        busy: busy,
                        trailing: AnyView(
                            GrapInterfaceIcon("arrow.right")
                                .gmFont(15, .semibold, maxSize: 24)
                                .foregroundColor(.white)
                        )
                    ) {
                        submit()
                    }
                    .padding(.top, 18)

                    // The password-free door: a discoverable credential for
                    // this account signs in without either field being typed.
                    // Usernameless by contract — the identifier above does not
                    // take part, so the link is live with the form empty.
                    HStack {
                        Spacer()
                        AccountLink(title: passkeyBusy ? String(localized: "Waiting for the passkey…", comment: "Link-style button (sign in screen)") : String(localized: "Use a passkey", comment: "Link-style button (sign in screen)"),
                                    action: passkeySignIn)
                        Spacer()
                    }
                    .padding(.top, 10)

                    OrDivider().padding(.top, 22)

                    HStack(spacing: 4) {
                        Text("Don't have an account?  ")
                            .gmFont(.caption)
                            .foregroundColor(GM.textSecondary)
                            .lineLimit(1).minimumScaleFactor(0.85)
                        Button(action: onSignUp) {
                            Text("Create one")
                                .lineLimit(1).minimumScaleFactor(0.85)
                                .layoutPriority(1)
                                .gmFont(.captionMedium)
                                .foregroundColor(GM.primaryText)
                                .frame(minHeight: 44)
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.top, 14)
                    .padding(.bottom, 28)
                }
                .gmFormInsets()
            }
            .scrollDismissesKeyboard(.interactively)
        }
        .centeredForm()
        .onAppear {
            identifier = model.prefillIdentifier ?? identifier
            if error == nil, let notice = notice?.nilIfBlank() { error = notice }
            model.clearSignInChallenge()
        }
        .disabled(busy || passkeyBusy)
        .onChange(of: model.prefillIdentifier) { newValue in
            if let newValue { identifier = newValue }
        }
    }

    private func submit() {
        busy = true
        error = nil
        Task {
            defer { busy = false }
            do {
                let resp = try await ApiClient.signIn(
                    identifier: identifier.trimmingCharacters(in: .whitespaces),
                    password: password
                )
                // A challenge in the response means a code is required — the
                // presence is the gate, not the `requireOtp` flag, which this
                // backend omits on ordinary sign-ins. Reading an absent flag as
                // "no code needed" would sign a 2FA account in on the password.
                if resp.secondFactorRequired, let cid = resp.challengeId {
                    model.factorDestination = resp.maskedEmail
                    model.identifier = identifier.trimmingCharacters(in: .whitespaces)
                    model.password = password
                    password = ""
                    model.challengeId = resp.challengeId
                    // Which door redeems the code (the authenticator app has its
                    // own verify route), and whether a backup code can finish it.
                    // Kept with the challenge: the account's settings may change
                    // before the code is entered.
                    model.secondFactorChannel = resp.channel
                    model.backupCodeAvailable = resp.backupCodeAvailable
                    // The CHALLENGE's expiry, for the code countdown — deliberately
                    // `expiresAt` and not `expiresAtDate`: the latter falls back to
                    // the session's `expiresIn`, and a countdown that claims the
                    // code lives as long as the session would be a lie.
                    model.expiresAt = resp.expiresAt.map { Date(timeIntervalSince1970: TimeInterval($0) / 1000) }
                    model.prefillIdentifier = nil
                    onNeedSecondFactor()
                    return
                }
                guard !resp.secondFactorRequired, resp.success,
                      let token = resp.sessionToken ?? resp.accessToken ?? resp.token, !token.isEmpty else {
                    error = String(localized: "Sign-in did not return a complete session. Please try again.", comment: "Sign-in error")
                    return
                }
                let address = resp.account?.address ?? identifier
                SessionStore.save(
                    token: token,
                    refreshToken: resp.refreshToken,
                    address: address,
                    name: resp.account?.name ?? "",
                    expiresAtRaw: resp.expiresAtMillis
                )
                password = ""
                model.clearSignInChallenge()
                onSignedIn(address)
            } catch ApiError.emailVerificationRequired(let email) {
                password = ""
                model.clearSignInChallenge()
                model.verificationEmail = email
                onNeedEmailVerification()
            } catch let apiError as ApiError {
                // A suspended/blocked account (the login route's 403 without a
                // code) must not stay remembered on this device (spec §2.4).
                if case let .http(status, code, _) = apiError, status == 403, code == nil {
                    RememberedAccounts.forget(identifier)
                }
                self.error = apiMessage(apiError, fallback: String(localized: "Could not complete the account request. Try again.", comment: "Error message shown when the server gives no reason (sign in screen)"))
            } catch {
                self.error = apiMessage(error, fallback: String(localized: "Could not complete the account request. Try again.", comment: "Error message shown when the server gives no reason (sign in screen)"))
            }
        }
    }

    /// Passkey sign-in: options → platform assertion → verify → the same
    /// session store the password path fills, so everything downstream (the
    /// mailbox, trusted-device enrollment, push re-registration) runs the
    /// identical post-sign-in sequence. The challenge is single-use and
    /// single-shot: one platform sheet per options response, and a refusal
    /// means starting from a fresh options call.
    private func passkeySignIn() {
        passkeyBusy = true
        passkeyError = nil
        Task {
            defer { passkeyBusy = false }
            do {
                let optionsResponse = try await ApiClient.passkeyAuthOptions()
                guard optionsResponse.success, let challengeId = optionsResponse.challengeId.nilIfBlank(),
                      let challenge = optionsResponse.challengeBase64Url,
                      let options = optionsResponse.options else {
                    passkeyError = String(localized: "Passkey sign-in is not available right now. Use your password instead.", comment: "Passkey sign-in error")
                    return
                }
                let assertion = try await PasskeyManager.assertion(options: options)
                let verified = try await ApiClient.passkeyAuthVerify(
                    challengeId: challengeId,
                    response: PasskeyAuthenticationResponseJson(
                        id: assertion.credentialId,
                        clientDataJSON: assertion.clientDataJSON,
                        authenticatorData: assertion.authenticatorData,
                        signature: assertion.signature,
                        userHandle: assertion.userHandle))
                guard verified.success, let token = verified.accessToken?.nilIfBlank() else {
                    passkeyError = verified.error?.nilIfBlank() ?? String(localized: "The passkey was not accepted. Use your password instead.", comment: "Passkey sign-in error")
                    return
                }
                // The passkey envelope names the account under `user` with
                // `email`; the typed field is the fallback, and a sign-in that
                // names neither has not returned a session worth storing.
                let address = verified.user?.email.nilIfBlank() ?? identifier.trimmingCharacters(in: .whitespaces)
                guard !address.isEmpty else {
                    passkeyError = String(localized: "Sign-in did not return a complete session. Please try again.", comment: "Sign-in error")
                    return
                }
                // The route answers no expiry stamp (unlike the password
                // login's `expiresIn`), so the session is stored without one —
                // SessionStore keeps it until a 401 renewal says otherwise.
                SessionStore.save(
                    token: token,
                    refreshToken: verified.refreshToken,
                    address: address,
                    name: verified.user?.name ?? "",
                    expiresAtRaw: nil)
                password = ""
                model.clearSignInChallenge()
                onSignedIn(address)
            } catch PasskeyManager.PasskeyError.cancelled {
                // The person closed the sheet — not a failure to report.
            } catch {
                passkeyError = apiMessage(error, fallback: String(localized: "Could not sign in with the passkey. Try again.", comment: "Passkey sign-in error when the server gives no reason"))
            }
        }
    }
}

/// Email verification is not phone two-factor: no challengeId or backup codes.
struct EmailVerificationView: View {
    @ObservedObject var model: RecoveryModel
    let onSignedIn: (String) -> Void
    let onBack: () -> Void
    @State private var otp = ""
    @State private var busy = false
    @State private var error: String?
    @State private var notice: String?

    var body: some View {
        AccountScreen(onBack: { model.clearSignInChallenge(); onBack() },
                      eyebrow: String(localized: "Email verification", comment: "Small label above the screen title (email verification screen)"), title: String(localized: "Enter the email code", comment: "Screen title (email verification screen)"),
                      subtitle: model.verificationEmail,
                      content: {
            CodeCells(length: 6, value: $otp)
                // Round 8 — B: the code from Mail/Messages is offered above the keyboard.
                .textContentType(.oneTimeCode)
            if let error { Text(error).gmFont(.caption).foregroundColor(GM.error) }
            if let notice { Text(notice).gmFont(.caption).foregroundColor(GM.textSecondary) }
        }, footer: {
            GradientButton(title: String(localized: "Verify & Continue", comment: "Button title (email verification screen)"), enabled: otp.count == 6, busy: busy) {
                verify()
            }
            AccountLink(title: String(localized: "Resend code", comment: "Link-style button (email verification screen)")) { resend() }
            Text("A pending code stays valid. A resend request does not confirm a new delivery.")
                .gmFont(.caption).foregroundColor(GM.textSecondary)
        })
        .disabled(busy)
        .onDisappear { otp = "" }
    }

    private func verify() {
        guard !busy, let email = model.verificationEmail else { return }
        busy = true; error = nil; notice = nil
        Task { @MainActor in
            defer { busy = false }
            do {
                let resp = try await ApiClient.verifyEmailOTP(email: email, otp: otp)
                guard resp.success, !resp.secondFactorRequired,
                      let token = resp.accessToken ?? resp.sessionToken ?? resp.token, !token.isEmpty else {
                    error = String(localized: "Verification did not return a complete session. Sign in again.", comment: "Email verification error")
                    return
                }
                let address = resp.account?.address.isEmpty == false ? resp.account!.address : email
                SessionStore.save(token: token, refreshToken: resp.refreshToken, address: address,
                                  name: resp.account?.name ?? "", expiresAtRaw: resp.expiresAtMillis)
                otp = ""
                model.clearSignInChallenge()
                onSignedIn(address)
            } catch { self.error = apiMessage(error, fallback: String(localized: "Could not complete the account request. Try again.", comment: "Error message shown when the server gives no reason (email verification screen)")) }
        }
    }

    private func resend() {
        guard !busy, let email = model.verificationEmail else { return }
        busy = true; error = nil; notice = nil
        Task { @MainActor in
            defer { busy = false }
            do {
                let resp = try await ApiClient.resendEmailOTP(email: email)
                guard resp.success else { error = String(localized: "The request was not accepted.", comment: "Error when the server refused to resend a code"); return }
                // The endpoint deliberately returns the same answer on cooldown,
                // existing codes, unknown accounts and provider failure. No countdown.
                notice = String(localized: "Request accepted. Check for an existing code; a new delivery is not confirmed.", comment: "Notice after asking for a code to be resent")
            } catch { self.error = apiMessage(error, fallback: String(localized: "Could not complete the account request. Try again.", comment: "Error message shown when the server gives no reason (email verification screen)")) }
        }
    }
}

/// Two-step verification — the six code cells, the countdown, the CTA.
///
/// "Use a backup code" is the one addition: the artwork ships a backup-code
/// screen but draws no way in, and a factor screen with no alternative is a
/// locked door when the phone is gone.
struct TwoFactorView: View {
    @ObservedObject var model: RecoveryModel
    let onSignedIn: (String) -> Void
    let onBack: () -> Void
    let onBackToSignIn: () -> Void
    let onUseBackupCode: () -> Void

    @State private var code = ""
    @State private var error: String?
    @State private var notice: String?
    @State private var busy = false
    @State private var resending = false

    /// The challenge the server opened names its factor. Reading that answer,
    /// rather than inferring from the account's settings, is the only honest
    /// source: an app code is checked against the account's secret, not the
    /// mailed challenge's stored code, so it must go to its own verify route.
    private var isTotp: Bool { model.secondFactorIsTotp }
    private var backupOnly: Bool { model.challengeId == nil }

    private var factorEyebrow: String {
        isTotp
            ? String(localized: "Authenticator app", comment: "Small label above the screen title (two factor screen)")
            : String(localized: "Two-step verification", comment: "Small label above the screen title (two factor screen)")
    }

    private var factorTitle: String {
        if backupOnly { return String(localized: "Use a backup code", comment: "Screen title (two factor screen)") }
        if isTotp { return String(localized: "Enter your authenticator code", comment: "Screen title (two factor screen)") }
        return String(localized: "Enter your 6-digit code", comment: "Screen title (two factor screen)")
    }

    private var factorSubtitle: String {
        if backupOnly {
            return String(localized: "A verification text is unavailable. Use one of your saved backup codes to continue.", comment: "Screen description under the title (two factor screen)")
        }
        if isTotp {
            return String(localized: "Open your authenticator app and enter the 6-digit code it shows for GrapMail.", comment: "Screen description under the title (two factor screen)")
        }
        if let destination = model.factorDestination {
            return String(localized: "We've emailed a 6-digit code to \(destination). Enter it to finish signing in.", comment: "Screen description under the title (two factor screen)")
        }
        return String(localized: "We've sent you a verification code. Please enter the 6-digit code to continue.", comment: "Screen description under the title (two factor screen)")
    }

    var body: some View {
        AccountScreen(
            onBack: onBack,
            illustration: backupOnly ? "account-backup" : (isTotp ? "ill_sec_authenticator" : (model.factorDestination != nil ? "ill_sec_email_code" : "account-recovery-sms")),
            eyebrow: factorEyebrow,
            title: factorTitle,
            subtitle: factorSubtitle,
            content: {
                CodeCells(length: 6, value: $code)
                    // Round 8 — B: the emailed sign-in code is offered above the keyboard.
                    .textContentType(.oneTimeCode)
                HStack {
                    Spacer()
                    CodeExpiry(expiresAt: model.expiresAt)
                    Spacer()
                }
                .padding(.top, 14)
                if let notice {
                    Text(notice).gmFont(.caption).foregroundColor(GM.success)
                        .padding(.top, 10)
                }
                if let error {
                    Text(error).gmFont(.caption).foregroundColor(GM.error)
                        .padding(.top, 10)
                }
            },
            footer: {
                GradientButton(
                    title: String(localized: "Verify & Continue", comment: "Button title (two factor screen)"),
                    enabled: code.count == 6,
                    busy: busy,
                    trailing: AnyView(
                        GrapInterfaceIcon("arrow.right")
                            .gmFont(15, .semibold, maxSize: 24)
                            .foregroundColor(.white)
                    )
                ) { verify() }
                // An app code is not sent, so there is nothing to resend: the
                // link only exists for a mailed code.
                if !isTotp {
                    HStack {
                        Spacer()
                        AccountLink(title: resending ? String(localized: "Sending…", comment: "Link-style button (two factor screen)") : String(localized: "Resend code", comment: "Link-style button (two factor screen)")) { resend() }
                        Spacer()
                    }
                    .padding(.top, 10)
                }
                if model.offersBackupCode {
                    HStack {
                        Spacer()
                        AccountLink(title: String(localized: "Use a backup code", comment: "Link-style button (two factor screen)"), action: onUseBackupCode)
                        Spacer()
                    }
                }
                OrDivider().padding(.top, 12)
                HStack {
                    Spacer()
                    AccountLink(title: String(localized: "Back to sign in", comment: "Link-style button (two factor screen)"), action: onBackToSignIn)
                    Spacer()
                }
                .padding(.top, 12)
                .padding(.bottom, 6)
            }
        )
    }

    private func verify() {
        guard let challenge = model.challengeId else { return }
        busy = true; error = nil; notice = nil
        Task {
            defer { busy = false }
            do {
                let resp: TwoFactorResponse
                if isTotp {
                    resp = try await ApiClient.totpVerify(challengeId: challenge, code: code)
                } else {
                    resp = try await ApiClient.twoFactorCode(challengeId: challenge, code: code)
                }
                guard let token = resp.sessionToken ?? resp.accessToken ?? resp.token else {
                    error = String(localized: "That code is not correct.", comment: "Verification code error")
                    return
                }
                let address = resp.user?.address ?? model.identifier
                SessionStore.save(
                    token: token,
                    refreshToken: resp.refreshToken,
                    address: address,
                    name: resp.user?.name ?? "",
                    expiresAtRaw: resp.expiresAtMillis
                )
                code = ""
                onSignedIn(address)
                // The password this challenge was opened with is no longer
                // needed once the session exists: it must not outlive the
                // sign-in in memory.
                model.clearSignInChallenge()
            } catch let apiError as ApiError {
                error = message(for: apiError, code: code)
            } catch {
                self.error = apiMessage(error, fallback: String(localized: "Could not complete the account request. Try again.", comment: "Error message shown when the server gives no reason (two factor screen)"))
            }
        }
    }

    private func message(for error: ApiError, code: String) -> String {
        if case let .http(_, apiCode, message) = error {
            switch apiCode {
            case "CHALLENGE_EXPIRED": return String(localized: "That code has expired. Resend it to get a new one.", comment: "Verification code error")
            case "BAD_CODE": return String(localized: "That code is not correct.", comment: "Verification code error")
            default: return message.isEmpty ? String(localized: "That code is not correct.", comment: "Verification code error") : message
            }
        }
        return String(localized: "Network error. Please try again.", comment: "Verification code error when the server could not be reached")
    }

    /// Resending is signing in again: the server issues a fresh challenge and
    /// the old code stops working. Credentials are still in memory.
    private func resend() {
        guard !model.identifier.isEmpty, !model.password.isEmpty else { return }
        resending = true; error = nil; notice = nil
        Task {
            defer { resending = false }
            do {
                let resp = try await ApiClient.signIn(identifier: model.identifier, password: model.password)
                // A challenge in the response means a code is required — the
                // presence is the gate, not the `requireOtp` flag, which this
                // backend omits on ordinary sign-ins. Reading an absent flag as
                // "no code needed" would sign a 2FA account in on the password.
                if resp.secondFactorRequired, let cid = resp.challengeId {
                    code = ""
                    if let masked = resp.maskedEmail { model.factorDestination = masked }
                    model.challengeId = cid
                    // The resent challenge can name a different factor (the
                    // account may have changed since the first one), so both
                    // answers travel with it.
                    model.secondFactorChannel = resp.channel
                    model.backupCodeAvailable = resp.backupCodeAvailable
                    // The CHALLENGE's expiry, for the code countdown — deliberately
                    // `expiresAt` and not `expiresAtDate`: the latter falls back to
                    // the session's `expiresIn`, and a countdown that claims the
                    // code lives as long as the session would be a lie.
                    model.expiresAt = resp.expiresAt.map { Date(timeIntervalSince1970: TimeInterval($0) / 1000) }
                    notice = String(localized: "A new code is on its way.", comment: "Notice after a verification code was resent")
                } else {
                    error = String(localized: "That sign-in no longer needs a code. Start again.", comment: "Two-step sign-in error")
                }
            } catch let apiError as ApiError {
                error = message(for: apiError, code: "")
            } catch {
                self.error = apiMessage(error, fallback: String(localized: "Could not complete the account request. Try again.", comment: "Error message shown when the server gives no reason (two factor screen)"))
            }
        }
    }
}

/// Backup code — the artwork's screen, with the one honest correction: GrapMail
/// issues ten-character codes ("ABCDE-FGHIJ"), so the row is two groups of five
/// and the note says ten. Six cells could never accept a real code.
struct BackupCodeView: View {
    @ObservedObject var model: RecoveryModel
    let onSignedIn: (String) -> Void
    let onBack: () -> Void
    let onTryAnotherMethod: () -> Void
    let onBackToSignIn: () -> Void

    @State private var code = ""
    @State private var error: String?
    @State private var busy = false

    var body: some View {
        AccountScreen(
            onBack: onBack,
            illustration: "ill_account_backup",
            eyebrow: String(localized: "Use a backup code", comment: "Small label above the screen title (backup code screen)"),
            title: String(localized: "Enter your backup code", comment: "Screen title (backup code screen)"),
            subtitle: String(localized: "If you don't have access to your 2-step verification method, you can use a backup code to get back into your account.", comment: "Screen description under the title (backup code screen)"),
            content: {
                CodeCells(length: 10, value: $code, alphanumeric: true, groupGap: true)
                HStack(alignment: .top, spacing: 8) {
                    GrapInterfaceIcon("info.circle")
                        .gmFont(13)
                        .foregroundColor(GM.textTertiary)
                    Text("Backup codes are 10 characters long and can only be used once.")
                        .gmFont(13)
                        .lineSpacing(3)
                        .foregroundColor(GM.textSecondary)
                        .fixedSize(horizontal: false, vertical: true)
                }
                .padding(.top, 16)
                if let error {
                    Text(error).gmFont(.caption).foregroundColor(GM.error).padding(.top, 12)
                }
            },
            footer: {
                GradientButton(
                    title: String(localized: "Continue", comment: "Button title (backup code screen)"),
                    enabled: code.count == 10,
                    busy: busy,
                    trailing: AnyView(
                        GrapInterfaceIcon("arrow.right")
                            .gmFont(15, .semibold, maxSize: 24)
                            .foregroundColor(.white)
                    )
                ) { submit() }
                HStack {
                    Spacer()
                    AccountLink(title: String(localized: "Try another method", comment: "Link-style button (backup code screen)"), action: onTryAnotherMethod)
                    Spacer()
                }
                .padding(.top, 10)
                OrDivider().padding(.top, 12)
                HStack {
                    Spacer()
                    AccountLink(title: String(localized: "Back to sign in", comment: "Link-style button (backup code screen)"), action: onBackToSignIn)
                    Spacer()
                }
                .padding(.top, 12)
                .padding(.bottom, 6)
            }
        )
    }

    private func submit() {
        guard !model.identifier.isEmpty, !model.password.isEmpty else {
            error = String(localized: "Sign in again to use a backup code.", comment: "Backup code error")
            return
        }
        busy = true; error = nil
        Task {
            defer { busy = false }
            do {
                let typed = String(code.prefix(10))
                // The dash is part of the stored code; the cells show ten
                // characters, so it is put back where GrapMail puts it.
                let normalized = typed.count == 10
                    ? "\(typed.prefix(5))-\(typed.suffix(5))"
                    : typed
                let resp = try await ApiClient.twoFactorBackup(
                    identifier: model.identifier,
                    password: model.password,
                    backupCode: normalized
                )
                guard let token = resp.sessionToken ?? resp.accessToken ?? resp.token else {
                    error = String(localized: "That backup code is not valid, or it has already been used.", comment: "Backup code error")
                    return
                }
                let address = resp.user?.address ?? model.identifier
                SessionStore.save(
                    token: token,
                    refreshToken: resp.refreshToken,
                    address: address,
                    name: resp.user?.name ?? "",
                    expiresAtRaw: resp.expiresAtMillis
                )
                code = ""
                onSignedIn(address)
                // As after a two-step code: the held password goes with the challenge.
                model.clearSignInChallenge()
            } catch let apiError as ApiError {
                if case let .http(_, apiCode, message) = apiError {
                    switch apiCode {
                    case "BAD_BACKUP_CODE": error = String(localized: "That backup code is not valid, or it has already been used.", comment: "Backup code error")
                    case "TWO_FACTOR_NOT_ENABLED": error = String(localized: "This account does not use two-step verification.", comment: "Backup code error")
                    default: error = message.isEmpty ? String(localized: "That backup code is not valid.", comment: "Backup code error") : message
                    }
                } else {
                    error = apiError.localizedDescription
                }
            } catch {
                self.error = apiMessage(error, fallback: String(localized: "Could not complete the account request. Try again.", comment: "Error message shown when the server gives no reason (backup code screen)"))
            }
        }
    }
}
