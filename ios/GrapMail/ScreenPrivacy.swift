import SwiftUI
import UIKit

/// Screenshot and screen-recording protection for sensitive security/credential
/// screens only (2FA, recovery/backup codes, passwords, passkeys, security
/// center, account deletion). Normal mail screens remain screenshot-friendly.
private struct SecureFieldContainer<Content: View>: UIViewRepresentable {
    let content: Content

    final class Coordinator {
        let host: UIHostingController<Content>
        init(rootView: Content) {
            self.host = UIHostingController(rootView: rootView)
            self.host.view.backgroundColor = .clear
            self.host.view.translatesAutoresizingMaskIntoConstraints = false
        }
    }

    func makeCoordinator() -> Coordinator {
        Coordinator(rootView: content)
    }

    func makeUIView(context: Context) -> UIView {
        let field = UITextField()
        field.isSecureTextEntry = true
        field.isUserInteractionEnabled = false

        let hostView = context.coordinator.host.view!
        let container = field.subviews.first ?? field
        container.isUserInteractionEnabled = true
        container.addSubview(hostView)

        NSLayoutConstraint.activate([
            hostView.leadingAnchor.constraint(equalTo: container.leadingAnchor),
            hostView.trailingAnchor.constraint(equalTo: container.trailingAnchor),
            hostView.topAnchor.constraint(equalTo: container.topAnchor),
            hostView.bottomAnchor.constraint(equalTo: container.bottomAnchor),
        ])
        return field
    }

    func updateUIView(_ uiView: UIView, context: Context) {
        context.coordinator.host.rootView = content
    }
}

extension View {
    /// Protects this view from screenshots and screen recordings.
    func sensitiveScreenPrivacy() -> some View {
        SecureFieldContainer(content: self)
    }
}
