import XCTest
@testable import GrapMail

final class NativeSignInDeepLinkTests: XCTestCase {
    func testCustomSchemeNativeSignInParsesValidSession() {
        let sid = "gns_0123456789abcdefghijKLMNOP"
        let url = URL(string: "grapmail://signin?session=\(sid)")!
        XCTAssertEqual(DeepLink.parse(url), .nativeSignIn(sessionId: sid))
    }

    func testUniversalLinkNativeSignInParsesValidSession() {
        let sid = "gns_0123456789abcdefghijKLMNOP"
        let url = URL(string: "https://grapsee.com/oauth/native/signin?session=\(sid)")!
        XCTAssertEqual(DeepLink.parse(url), .nativeSignIn(sessionId: sid))
    }

    func testNativeSignInRejectsInvalidSessionsAndHosts() {
        XCTAssertNil(DeepLink.parse(URL(string: "grapmail://signin?session=short")!))
        XCTAssertNil(DeepLink.parse(URL(string: "grapmail://signin?session=bad_0123456789abcdefghijKLMNOP")!))
        XCTAssertNil(DeepLink.parse(URL(string: "grapmail://signin/extra?session=gns_0123456789abcdefghijKLMNOP")!))
        XCTAssertNil(DeepLink.parse(URL(string: "https://evil.example/oauth/native/signin?session=gns_0123456789abcdefghijKLMNOP")!))
    }
}
