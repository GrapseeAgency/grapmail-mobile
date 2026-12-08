import XCTest
import SwiftUI
import UIKit
@testable import GrapMail

/// WCAG contrast for the pairs the mail reader draws.
///
/// The dark-mode question is not only "does the override rule exist" (the
/// renderer tests pin that) but "is the result readable". These are the app's
/// own tokens, resolved per interface style, against the surfaces they are
/// drawn on: 4.5:1 is AA for body text, and it is the floor for both styles.
final class MailContrastTests: XCTestCase {
    private func rgb(_ color: Color, _ traits: UITraitCollection) -> (CGFloat, CGFloat, CGFloat) {
        var r: CGFloat = 0, g: CGFloat = 0, b: CGFloat = 0, a: CGFloat = 0
        UIColor(color).resolvedColor(with: traits).getRed(&r, green: &g, blue: &b, alpha: &a)
        return (r, g, b)
    }

    private func luminance(_ color: Color, _ traits: UITraitCollection) -> CGFloat {
        let (r, g, b) = rgb(color, traits)
        func channel(_ v: CGFloat) -> CGFloat { v <= 0.03928 ? v / 12.92 : pow((v + 0.055) / 1.055, 2.4) }
        return 0.2126 * channel(r) + 0.7152 * channel(g) + 0.0722 * channel(b)
    }

    private func contrast(_ a: Color, _ b: Color, _ traits: UITraitCollection) -> CGFloat {
        let la = luminance(a, traits), lb = luminance(b, traits)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    func testTextPairsMeetWcagAaInBothStyles() {
        for style in [UIUserInterfaceStyle.light, .dark] {
            let traits = UITraitCollection(userInterfaceStyle: style)
            let pairs: [(String, Color, Color)] = [
                ("primary on bg", GM.textPrimary, GM.bg),
                ("secondary on bg", GM.textSecondary, GM.bg),
                ("primary on card", GM.textPrimary, GM.card),
                ("secondary on card", GM.textSecondary, GM.card),
                ("error on card", GM.error, GM.card),
                ("primary on cardAlt", GM.textPrimary, GM.cardAlt),
            ]
            for (name, fg, bg) in pairs {
                let ratio = contrast(fg, bg, traits)
                XCTAssertGreaterThanOrEqual(ratio, 4.5, "\(name) (\(style == .dark ? "dark" : "light")) = \(ratio)")
            }
        }
    }
}
