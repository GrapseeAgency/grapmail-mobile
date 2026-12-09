import XCTest
@testable import GrapMail

/// The Secure My Account footer's decision table (SecurityViews.swift).
///
/// The defect this holds shut: both reads used `try?`, so a failed request was
/// indistinguishable from an empty answer and the screen told the person their
/// device was already signed out. A read that did not answer is its own state.
final class SecureAccountStateTests: XCTestCase {

    func testAFailedReadIsNeverReportedAsAlreadySignedOut() {
        XCTAssertEqual(
            secureAccountFooter(checking: false, checkFailed: true, hasFlaggedSession: false),
            .couldNotCheck)
    }

    func testACompletedReadWithNoLiveSessionSaysAlreadySignedOut() {
        XCTAssertEqual(
            secureAccountFooter(checking: false, checkFailed: false, hasFlaggedSession: false),
            .alreadySignedOut)
    }

    func testWhileTheReadsAreOutNothingIsClaimed() {
        XCTAssertEqual(
            secureAccountFooter(checking: true, checkFailed: false, hasFlaggedSession: false),
            .checking)
        // Even a failure already seen does not short-circuit the other read:
        // the flagged session could still arrive and be revocable.
        XCTAssertEqual(
            secureAccountFooter(checking: true, checkFailed: true, hasFlaggedSession: false),
            .checking)
    }

    func testALiveFlaggedSessionWinsOverEveryReadState() {
        XCTAssertEqual(
            secureAccountFooter(checking: true, checkFailed: false, hasFlaggedSession: true),
            .revoke)
        XCTAssertEqual(
            secureAccountFooter(checking: false, checkFailed: true, hasFlaggedSession: true),
            .revoke)
    }
}
