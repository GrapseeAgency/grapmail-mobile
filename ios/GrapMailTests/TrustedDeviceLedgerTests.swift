import XCTest
@testable import GrapMail

/// The enrollment ledger is a local memory of what the server was told. It may
/// suppress enrollment only while the server still trusts the row it names.
@MainActor
final class TrustedDeviceLedgerTests: XCTestCase {

    private func decode(_ json: String) throws -> TrustedDeviceDto {
        try JSONDecoder().decode(TrustedDeviceDto.self, from: Data(json.utf8))
    }

    func testALedgerEntryIsLiveOnlyWhileItsServerRowIsTrusted() throws {
        let trusted = try decode(#"{"id":"d1","trustState":"trusted","revokedAt":null}"#)
        XCTAssertTrue(TrustedDeviceManager.enrollmentIsLive(deviceId: "d1", devices: [trusted]))

        let revoked = try decode(#"{"id":"d1","trustState":"revoked","revokedAt":"2026-12-01T00:00:00.000Z"}"#)
        XCTAssertFalse(
            TrustedDeviceManager.enrollmentIsLive(deviceId: "d1", devices: [revoked]),
            "a revoke from another surface must reopen enrollment")

        XCTAssertFalse(
            TrustedDeviceManager.enrollmentIsLive(deviceId: "d1", devices: []),
            "a row that no longer exists must reopen enrollment")
        XCTAssertFalse(TrustedDeviceManager.enrollmentIsLive(deviceId: "other", devices: [trusted]))
    }

    /// Enrolling is only half the trust: the installation has to prove a
    /// hardware-backed credential against the row. A row enrolled from this
    /// install whose proof never landed (a dismissed biometric prompt, an
    /// offline challenge) must ask for the proof again on the next sign-in
    /// instead of being treated as finished.
    func testAnUnprovenCredentialKeepsTheProofOutstanding() {
        XCTAssertEqual(
            TrustedDeviceManager.nextStep(ledgerInstallationId: "i1", ledgerCredentialProven: nil,
                                          installationId: "i1"),
            .proveCredential,
            "a ledger from an older build has no proof recorded, so it is not proof")
        XCTAssertEqual(
            TrustedDeviceManager.nextStep(ledgerInstallationId: "i1", ledgerCredentialProven: false,
                                          installationId: "i1"),
            .proveCredential)
    }

    func testAProvenCredentialSettlesTheRow() {
        XCTAssertEqual(
            TrustedDeviceManager.nextStep(ledgerInstallationId: "i1", ledgerCredentialProven: true,
                                          installationId: "i1"),
            .done)
    }

    func testARowFromAnotherInstallationEnrollsAgain() {
        XCTAssertEqual(
            TrustedDeviceManager.nextStep(ledgerInstallationId: "old-install", ledgerCredentialProven: true,
                                          installationId: "i1"),
            .enroll)
        XCTAssertEqual(
            TrustedDeviceManager.nextStep(ledgerInstallationId: nil, ledgerCredentialProven: nil,
                                          installationId: "i1"),
            .enroll)
    }
}
