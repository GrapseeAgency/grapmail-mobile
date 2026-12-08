import CryptoKit
import Foundation
import Security

/// The hardware-backed credential that makes device recognition a PROOF.
///
/// ── WHAT IT IS ─────────────────────────────────────────────────────────────
/// One P-256 signing key whose private half is minted inside the Secure
/// Enclave (`kSecAttrTokenIDSecureEnclave`) behind an access control that
/// requires the enrolled biometrics for every signature (`.privateKeyUsage`
/// + `.biometryCurrentSet`). The server stores only the SPKI public half,
/// bound to the `x-device-id` installation, and accepts recognition when this
/// key signs the server's single-use nonce.
///
/// `.biometryCurrentSet` rather than `.biometryAny`: adding a fingerprint or
/// face must invalidate the credential instead of inheriting it. The key is
/// `ThisDeviceOnly`, so a backup restored onto another phone cannot become
/// this device.
///
/// ── THE MESSAGE ────────────────────────────────────────────────────────────
/// `SecKeyCreateSignature` with `.ecdsaSignatureMessageX962SHA256` hashes the
/// message with SHA-256 and emits a DER-encoded ECDSA signature: exactly
/// `SHA256withECDSA` over the UTF-8 bytes of the nonce TEXT the server sent.
/// Signing decoded random bytes instead would sign a different message.
///
/// ── THE HONEST SIMULATOR FALLBACK ──────────────────────────────────────────
/// The Secure Enclave does not exist in the Simulator, and a key with a
/// biometric access control could never sign there. When the enclave is
/// unavailable the key is a software P-256 Keychain key (still
/// `ThisDeviceOnly`), declared here rather than silently pretended to be
/// hardware. On a real device the hardware path is the only one taken.
enum DeviceCredentialKey {

    /// Application tag of the Keychain item holding the private key.
    private static let keyTag = Data("com.grapsee.grapmail.device-credential.v1".utf8)

    private static let lock = NSLock()
    private static var cached: SecKey?

    // ── attributes ──────────────────────────────────────────────────────────

    /// The private key's access control: biometrics for every use, bound to
    /// the current enrolled set, never leaving this device.
    static func accessControl() -> SecAccessControl? {
        SecAccessControlCreateWithFlags(
            nil,
            kSecAttrAccessibleWhenUnlockedThisDeviceOnly,
            [.privateKeyUsage, .biometryCurrentSet],
            nil
        )
    }

    /// Attributes for minting the key. `secureEnclave` is a parameter, not a
    /// read of the environment, so the XCTest can pin the hardware contract
    /// (`kSecAttrTokenIDSecureEnclave` + the access control) on a Simulator
    /// that has no enclave.
    static func generationAttributes(accessControl: SecAccessControl?, secureEnclave: Bool) -> [String: Any] {
        var privateKeyAttrs: [String: Any] = [
            kSecAttrIsPermanent as String: true,
            kSecAttrApplicationTag as String: keyTag,
        ]
        if secureEnclave, let accessControl {
            privateKeyAttrs[kSecAttrAccessControl as String] = accessControl
        } else {
            // Simulator fallback: no biometric AC can ever be satisfied there.
            privateKeyAttrs[kSecAttrAccessible as String] = kSecAttrAccessibleWhenUnlockedThisDeviceOnly
        }
        var attributes: [String: Any] = [
            kSecAttrKeyType as String: kSecAttrKeyTypeECSECPrimeRandom,
            kSecAttrKeySizeInBits as String: 256,
            kSecPrivateKeyAttrs as String: privateKeyAttrs,
        ]
        if secureEnclave {
            attributes[kSecAttrTokenID as String] = kSecAttrTokenIDSecureEnclave
        }
        return attributes
    }

    /// The lookup for the stored private key.
    static func baseQuery() -> [String: Any] {
        [
            kSecClass as String: kSecClassKey,
            kSecAttrApplicationTag as String: keyTag,
            kSecAttrKeyType as String: kSecAttrKeyTypeECSECPrimeRandom,
            kSecReturnRef as String: true,
            kSecMatchLimit as String: kSecMatchLimitOne,
        ]
    }

    // ── the key ─────────────────────────────────────────────────────────────

    /// The private key, created on first use. Cached for the process; the
    /// Keychain item is the durable copy.
    static func privateKey() -> SecKey? {
        lock.lock()
        defer { lock.unlock() }
        if let cached { return cached }

        var item: CFTypeRef?
        if SecItemCopyMatching(baseQuery() as CFDictionary, &item) == errSecSuccess, let item {
            // The query asks for a key ref, so the CFTypeRef is a SecKey.
            let existing = item as! SecKey
            cached = existing
            return existing
        }

        var error: Unmanaged<CFError>?
        let secureEnclave = SecureEnclave.isAvailable
        let attributes = generationAttributes(
            accessControl: accessControl(),
            secureEnclave: secureEnclave
        )
        guard let made = SecKeyCreateRandomKey(attributes as CFDictionary, &error) else { return nil }
        cached = made
        return made
    }

    // ── what crosses the wire ───────────────────────────────────────────────

    /// Wrap the 65-byte uncompressed P-256 point (`0x04 || X || Y`) in the
    /// fixed X.509 SubjectPublicKeyInfo header the server parses. Returns nil
    /// for anything that is not a P-256 point.
    static func spki(fromRawPoint point: Data) -> Data? {
        guard point.count == 65, point.first == 0x04 else { return nil }
        let header = Data([
            0x30, 0x59,                         // SEQUENCE, 89 bytes
            0x30, 0x13,                         // SEQUENCE, 19 bytes
            0x06, 0x07, 0x2a, 0x86, 0x48, 0xce, 0x3d, 0x02, 0x01,  // id-ecPublicKey
            0x06, 0x08, 0x2a, 0x86, 0x48, 0xce, 0x3d, 0x03, 0x01, 0x07,  // prime256v1
            0x03, 0x42, 0x00,                   // BIT STRING, 66 bytes, 0 unused
        ])
        return header + point
    }

    /// The public half as base64 SPKI DER, or nil when no key can exist.
    static func publicKeySPKIBase64() -> String? {
        guard let key = privateKey(), let publicKey = SecKeyCopyPublicKey(key),
              let raw = SecKeyCopyExternalRepresentation(publicKey, nil) as Data? else { return nil }
        return spki(fromRawPoint: raw)?.base64EncodedString()
    }

    /// Sign the nonce text (UTF-8) with SHA256withECDSA, prompting for
    /// biometrics when the enclave key requires it. The signing runs off the
    /// caller's actor: a Secure Enclave key with an access control blocks
    /// until the person answers, and blocking the main thread there would
    /// freeze the very UI that shows the prompt.
    static func sign(_ data: Data) async -> Data? {
        await withCheckedContinuation { (continuation: CheckedContinuation<Data?, Never>) in
            DispatchQueue.global(qos: .userInitiated).async {
                guard let key = privateKey() else {
                    continuation.resume(returning: nil)
                    return
                }
                var error: Unmanaged<CFError>?
                let signature = SecKeyCreateSignature(
                    key, .ecdsaSignatureMessageX962SHA256, data as CFData, &error
                )
                continuation.resume(returning: signature as Data?)
            }
        }
    }
}
