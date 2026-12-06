import SwiftUI
import UIKit

/// Screenshot and screen-recording protection for sensitive security/credential
/// screens only (2FA, recovery/backup codes, passwords, passkeys, security
/// center, account deletion). Normal mail screens remain screenshot-friendly.
private struct SecureFieldContainer<Content: View>: UIViewRepresentable {
    let content: Content

    func makeUIView(context: Context) -> UIView {
        let field = UITextField()
        field.isSecureTextEntry = true
        field.isUserInteractionEnabled = false

        let host = UIHostingController(rootView: content)
        host.view.backgroundColor = .clear
        host.view.translatesAutoresizingMaskIntoConstraints = false

        let container = field.subviews.first ?? field
        container.isUserInteractionEnabled = true
        container.addSubview(host.view)

        NSLayoutConstraint.activate([
            host.view.leadingAnchor.constraint(equalTo: container.leadingAnchor),
            host.view.trailingAnchor.constraint(equalTo: container.trailingAnchor),
            host.view.topAnchor.constraint(equalTo: container.topAnchor),
            host.view.bottomAnchor.constraint(equalTo: container.bottomAnchor),
        ])
        return field
    }

    func updateUIView(_ uiView: UIView, context: Context) {}
}

extension View {
    /// Protects this view from screenshots and screen recordings.
    func sensitiveScreenPrivacy() -> some View {
        SecureFieldContainer(content: self)
    }
}
