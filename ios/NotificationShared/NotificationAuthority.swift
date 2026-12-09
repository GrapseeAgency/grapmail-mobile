import CryptoKit
import Foundation

/// Verifies that an official campaign payload was signed by GrapMail's
/// backend.
///
/// The public half is an X.509 SubjectPublicKeyInfo (ECDSA P-256) bundled as a
/// string in each target's Info.plist (`GrapMailNotificationAuthorityPublicKey`,
/// fed by the `NOTIFICATION_AUTHORITY_PUBLIC_KEY` build setting); the private
/// half never leaves the server. The signature is DER-encoded
/// `SHA256withECDSA` over the exact base64url `payload` text that arrived -
/// verifying the decoded JSON instead would require a canonical serialisation
/// both sides must keep forever (the backend header says the same:
/// `services/shared/src/lib/notification-signing.ts`).
///
/// ── WHEN THE BUILD HAS NO KEY YET ───────────────────────────────────────────
/// `unconfigured` means this build predates the founder's key provisioning -
/// the same placeholder the Android resource carries. The renderer then relies
/// on the APNs channel binding the brief allows: only Apple's push
/// infrastructure can reach this app's token, and the token is registered by an
/// authenticated call. Once a real key is bundled, an unsigned or badly-signed
/// official payload is dropped, never rendered.
enum NotificationAuthority {
    static let unconfigured = "unconfigured"

    /// The Info.plist key that carries the SPKI public key (base64).
    static let infoPlistKey = "GrapMailNotificationAuthorityPublicKey"

    static func bundledPublicKey(bundle: Bundle = .main) -> String {
        (bundle.object(forInfoDictionaryKey: infoPlistKey) as? String) ?? unconfigured
    }

    static func isConfigured(_ publicKeyBase64: String) -> Bool {
        !publicKeyBase64.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            && publicKeyBase64 != unconfigured
    }

    /// First 16 hex of SHA-256 over the SPKI DER, matching the backend's kid.
    static func keyId(_ publicKeyBase64: String) -> String? {
        guard let der = Data(base64Encoded: publicKeyBase64) else { return nil }
        return SHA256.hash(data: der).map { String(format: "%02x", $0) }.joined().prefix(16).description
    }

    static func verify(payload: String, signatureBase64URL: String, publicKeyBase64: String) -> Bool {
        guard !payload.isEmpty, !signatureBase64URL.isEmpty, isConfigured(publicKeyBase64),
              let der = Data(base64Encoded: publicKeyBase64),
              let point = x963PublicKey(fromSPKI: der),
              let signatureData = base64URLDecode(signatureBase64URL),
              let key = try? P256.Signing.PublicKey(x963Representation: point),
              let signature = try? P256.Signing.ECDSASignature(derRepresentation: signatureData) else {
            return false
        }
        return key.isValidSignature(signature, for: Data(payload.utf8))
    }

    /// base64url without padding, as the backend's `Buffer.toString('base64url')`
    /// writes it. Standard base64 is accepted too, so a test or a future
    /// backend that pads does not fail silently.
    static func base64URLDecode(_ value: String) -> Data? {
        var text = value.replacingOccurrences(of: "-", with: "+")
            .replacingOccurrences(of: "_", with: "/")
        let remainder = text.count % 4
        if remainder > 0 { text += String(repeating: "=", count: 4 - remainder) }
        return Data(base64Encoded: text)
    }

    /// The 65-byte X9.63 point (04 || X || Y) inside an SPKI DER, which is what
    /// CryptoKit's P256 initialiser takes. SPKI is
    ///   SEQ { SEQ { OID ecPublicKey, OID prime256v1 }, BIT STRING { 00, point } }
    /// so this reads the DER lengths instead of trusting a fixed offset.
    static func x963PublicKey(fromSPKI der: Data) -> Data? {
        let bytes = [UInt8](der)
        var index = 0

        func readLength() -> Int? {
            guard index < bytes.count else { return nil }
            let first = Int(bytes[index]); index += 1
            if first < 0x80 { return first }
            let count = first & 0x7f
            guard count > 0, count <= 4, index + count <= bytes.count else { return nil }
            var length = 0
            for _ in 0..<count { length = (length << 8) | Int(bytes[index]); index += 1 }
            return length
        }

        guard bytes.count > 2, bytes[index] == 0x30 else { return nil }
        index += 1
        guard let sequenceLength = readLength(), index + sequenceLength == bytes.count else { return nil }
        // AlgorithmIdentifier
        guard index < bytes.count, bytes[index] == 0x30 else { return nil }
        index += 1
        guard let algorithmLength = readLength(), index + algorithmLength <= bytes.count else { return nil }
        index += algorithmLength
        // BIT STRING: one unused-bits byte, then the point
        guard index < bytes.count, bytes[index] == 0x03 else { return nil }
        index += 1
        guard let bitStringLength = readLength(), index + bitStringLength == bytes.count,
              bitStringLength >= 2, bytes[index] == 0x00 else { return nil }
        index += 1
        let point = Data(bytes[index...])
        guard point.count == 65, point.first == 0x04 else { return nil }
        return point
    }
}
