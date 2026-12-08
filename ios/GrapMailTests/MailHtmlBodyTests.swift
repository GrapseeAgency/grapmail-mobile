import XCTest
import UIKit
@testable import GrapMail

/// The document the mail WKWebView loads: viewport, bounded media, breakable
/// words, the sideways scroller for fixed-width tables and dark-mode
/// adaptation. Mirrors android/.../ui/screens/mail/MailHtmlBodyTest.kt.
final class MailHtmlBodyTests: XCTestCase {
    private func document(_ html: String = "<p>hi</p>", allowImages: Bool = false,
                          textScale: Int = 100) -> String {
        mailDocument(
            html: html, allowImages: allowImages,
            traits: UITraitCollection(userInterfaceStyle: .light),
            textScale: textScale,
            fold: ReaderFold(enabled: false, forwarded: false, open: false)
        )
    }

    func testViewportFitsTheDevice() {
        XCTAssertTrue(document().contains(
            "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\"/>"
        ))
    }

    func testRemoteImagesFollowTheOptIn() {
        XCTAssertTrue(document(allowImages: false).contains("img-src data:;"))
        XCTAssertTrue(document(allowImages: true).contains("img-src data: https:;"))
        XCTAssertFalse(document(allowImages: true).contains("img-src data: http:"))
    }

    func testMediaIsBoundedByTheViewport() {
        XCTAssertTrue(document().contains(
            "img,video,svg{max-width:100%!important;height:auto!important;}"
        ))
    }

    func testWideTablesScrollSidewaysInsteadOfClipping() {
        let doc = document()
        XCTAssertTrue(doc.contains("html{overflow:hidden;}"))
        XCTAssertTrue(doc.contains("body{overflow-x:auto;"))
    }

    func testTextCanBreakInsideWords() {
        let doc = document()
        XCTAssertTrue(doc.contains("td,th,p,li,span,div{overflow-wrap:break-word;word-wrap:break-word;}"))
        XCTAssertTrue(doc.contains("pre{white-space:pre;line-height:20px;overflow-x:auto;max-width:100%;"))
    }

    func testDynamicTypeScalesTheText() {
        XCTAssertTrue(document(textScale: 160).contains("-webkit-text-size-adjust:160%!important;"))
    }

    func testGeneratedMediaRulesMoveIntoTheHead() {
        let doc = document("<style data-gm-media>@media (max-width:600px){.x{color:#123}}</style><p>x</p>")
        let head = doc.components(separatedBy: "</head>").first ?? ""
        let body = doc.components(separatedBy: "<body").last ?? ""
        XCTAssertTrue(head.contains("@media (max-width:600px){.x{color:#123}}"))
        XCTAssertFalse(body.contains("<style data-gm-media>"))
        XCTAssertTrue(body.contains("<p>x</p>"))
    }

    func testDarkModeAdaptationIsPresent() {
        XCTAssertTrue(document().contains("@media (prefers-color-scheme: dark)"))
    }

    func testRichLayoutsAreScaledButPlainTextIsNot() {
        XCTAssertTrue(document("<table><tr><td>x</td></tr></table>").contains("body{zoom:0.82;}"))
        XCTAssertFalse(document("<p>plain</p>").contains("zoom:0.82"))
    }
}
