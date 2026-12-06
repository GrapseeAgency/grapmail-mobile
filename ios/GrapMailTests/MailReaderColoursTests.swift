import XCTest
@testable import GrapMail

final class MailReaderColoursTests: XCTestCase {
    func testTypographyAndTransparentStylesUseTheAppSurface() {
        XCTAssertFalse(mailHasAuthoredColours(#"<p style="font-size:18px;padding:12px">Hello</p>"#))
        XCTAssertFalse(mailHasAuthoredColours(#"<p style="color:inherit;background:transparent">Hello</p>"#))
    }

    func testRecognizesInlineAndLegacyPalettes() {
        XCTAssertTrue(mailHasAuthoredColours(#"<div style="margin:0;background-color:#123456;color:#fff">Hello</div>"#))
        XCTAssertTrue(mailHasAuthoredColours(##"<table bgcolor="#fff"><tr><td>Hello</td></tr></table>"##))
        XCTAssertTrue(mailHasAuthoredColours(#"<font color="red">Hello</font>"#))
    }
}
