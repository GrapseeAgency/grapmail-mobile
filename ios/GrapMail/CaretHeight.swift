import UIKit

/// Increases the vertical height of the blinking insertion caret across all
/// UITextField / UITextView / SwiftUI TextField / TextEditor inputs while
/// preserving its width, tint color, and blinking behavior.
enum CaretHeight {
    private static let extraHeight: CGFloat = 5
    private static var installed = false

    static func install() {
        guard !installed else { return }
        installed = true
        swizzle(
            UITextField.self,
            original: #selector(UITextField.caretRect(for:)),
            replacement: #selector(UITextField.gm_caretRect(for:))
        )
        swizzle(
            UITextView.self,
            original: #selector(UITextView.caretRect(for:)),
            replacement: #selector(UITextView.gm_caretRect(for:))
        )
    }

    fileprivate static func adjust(_ rect: CGRect) -> CGRect {
        guard !rect.isNull, !rect.isEmpty else { return rect }
        var r = rect
        r.origin.y -= extraHeight / 2
        r.size.height += extraHeight
        return r
    }

    private static func swizzle(_ cls: AnyClass, original: Selector, replacement: Selector) {
        guard let m1 = class_getInstanceMethod(cls, original),
              let m2 = class_getInstanceMethod(cls, replacement) else { return }
        method_exchangeImplementations(m1, m2)
    }
}

private extension UITextField {
    @objc func gm_caretRect(for position: UITextPosition) -> CGRect {
        CaretHeight.adjust(gm_caretRect(for: position))
    }
}

private extension UITextView {
    @objc func gm_caretRect(for position: UITextPosition) -> CGRect {
        CaretHeight.adjust(gm_caretRect(for: position))
    }
}
