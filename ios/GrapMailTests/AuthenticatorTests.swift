import XCTest
@testable import GrapMail

/// The authenticator-app (TOTP) contract, as far as it can be proven without
/// a server: the response shapes the client reads, and the pure rules the
/// factor screen draws its doors from.
///
/// These are Foundation-only tests (no SwiftUI, no network), so they run on
/// the normal unit-test target. The screen itself is not exercised here.
final class AuthenticatorTests: XCTestCase {

    // ── sign-in envelope ────────────────────────────────────────────────────

    func testSignInResponseCarriesTheFactorChannelAndBackupAvailability() throws {
        let json = """
        {"success":true,"requireOtp":true,"challengeId":"otp_abc",
         "channel":"totp","backupCodeAvailable":false}
        """
        let response = try ApiClient.decoder.decode(SignInResponse.self, from: Data(json.utf8))
        XCTAssertEqual(response.channel, "totp")
        XCTAssertEqual(response.backupCodeAvailable, false)
        XCTAssertTrue(response.secondFactorRequired)
    }

    func testSignInResponseLeavesBackupAvailabilityUnknownWhenTheServerIsSilent() throws {
        // The mailed-code branch does not send the field. Nil must stay nil:
        // reading it as false would close the backup door for every account.
        let json = #"{"success":true,"challengeId":"otp_abc","channel":"email"}"#
        let response = try ApiClient.decoder.decode(SignInResponse.self, from: Data(json.utf8))
        XCTAssertEqual(response.channel, "email")
        XCTAssertNil(response.backupCodeAvailable)
    }

    // ── the factor screen's rules ───────────────────────────────────────────

    func testTotpChallengeIsReadAsTotpAndClosesTheBackupDoorOnlyWhenRefused() {
        let model = RecoveryModel()
        model.secondFactorChannel = "totp"
        XCTAssertTrue(model.secondFactorIsTotp)

        model.backupCodeAvailable = nil
        XCTAssertTrue(model.offersBackupCode, "unknown keeps the door: the account may hold codes")

        model.backupCodeAvailable = false
        XCTAssertFalse(model.offersBackupCode, "the server said a backup code cannot finish this")

        model.backupCodeAvailable = true
        XCTAssertTrue(model.offersBackupCode)
    }

    func testMailedChallengeKeepsBothDoorsRegardlessOfTheTotpField() {
        let model = RecoveryModel()
        model.secondFactorChannel = "email"
        model.backupCodeAvailable = false
        XCTAssertFalse(model.secondFactorIsTotp)
        XCTAssertTrue(model.offersBackupCode)
    }

    func testClearingTheChallengeAlsoClearsTheFactorAnswers() {
        let model = RecoveryModel()
        model.challengeId = "otp_abc"
        model.secondFactorChannel = "totp"
        model.backupCodeAvailable = false
        model.factorDestination = "a***@example.com"

        model.clearSignInChallenge()

        XCTAssertNil(model.challengeId)
        XCTAssertNil(model.secondFactorChannel)
        XCTAssertNil(model.backupCodeAvailable)
        XCTAssertNil(model.factorDestination)
    }

    // ── profile and enrollment shapes ──────────────────────────────────────

    func testProfileDecodesTheAuthenticatorFieldsAndLeavesThemUnknownWhenAbsent() throws {
        let on = #"{"totpEnabled":true,"totpEnabledAt":"2026-12-01T10:00:00.000Z"}"#
        let profile = try ApiClient.decoder.decode(ProfileDto.self, from: Data(on.utf8))
        XCTAssertEqual(profile.totpEnabled, true)
        XCTAssertEqual(profile.totpEnabledAt, "2026-12-01T10:00:00.000Z")

        let absent = try ApiClient.decoder.decode(ProfileDto.self, from: Data("{}".utf8))
        XCTAssertNil(absent.totpEnabled, "absent is not answered, never off")
        XCTAssertNil(absent.totpEnabledAt)
    }

    func testEnrollmentResponseCarriesTheOneTimeSecretAndQr() throws {
        let json = """
        {"success":true,"secret":"JBSWY3DPEHPK3PXP",
         "otpauthUri":"otpauth://totp/Grapsee:amira?secret=JBSWY3DPEHPK3PXP",
         "qrDataUrl":"data:image/png;base64,iVBORw0KGgo=","expiresAt":1765000000000,
         "message":"Scan the code."}
        """
        let response = try ApiClient.decoder.decode(TotpStartResponse.self, from: Data(json.utf8))
        XCTAssertTrue(response.success)
        XCTAssertEqual(response.secret, "JBSWY3DPEHPK3PXP")
        XCTAssertEqual(response.qrDataUrl, "data:image/png;base64,iVBORw0KGgo=")
        XCTAssertEqual(response.expiresAt, 1765000000000)
    }

    func testActionResponseReadsTheNewFactorState() throws {
        let on = try ApiClient.decoder.decode(TotpActionResponse.self, from: Data(#"{"success":true,"totpEnabled":true}"#.utf8))
        XCTAssertTrue(on.success)
        XCTAssertEqual(on.totpEnabled, true)

        let off = try ApiClient.decoder.decode(TotpActionResponse.self, from: Data(#"{"success":true,"totpEnabled":false}"#.utf8))
        XCTAssertEqual(off.totpEnabled, false)
    }
}
