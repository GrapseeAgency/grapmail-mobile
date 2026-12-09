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
}
