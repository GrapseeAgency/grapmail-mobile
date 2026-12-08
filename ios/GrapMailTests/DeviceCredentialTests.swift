import XCTest
import CryptoKit
import Security
@testable import GrapMail

/// The hardware-backed device credential's contract, pinned without needing
/// the hardware: the Secure Enclave attributes it is minted with, the SPKI it
/// publishes, and the request bodies the server destructures.
final class DeviceCredentialTests: XCTestCase {

    func testGenerationAttributesPinSecureEnclaveAndBiometricAccessControl() throws {
        let access = try XCTUnwrap(SecAccessControlCreateWithFlags(
            nil,
            kSecAttrAccessibleWhenUnlockedThisDeviceOnly,
            [.privateKeyUsage, .biometryCurrentSet],
            nil
        ))
        let attributes = DeviceCredentialKey.generationAttributes(
            accessControl: access, secureEnclave: true)

        XCTAssertEqual(attributes[kSecAttrTokenID as String] as? String,
                       kSecAttrTokenIDSecureEnclave as String,
                       "the private half must live in the Secure Enclave")
        XCTAssertEqual(attributes[kSecAttrKeyType as String] as? String,
                       kSecAttrKeyTypeECSECPrimeRandom as String)
        XCTAssertEqual(attributes[kSecAttrKeySizeInBits as String] as? Int, 256)

        let privateAttributes = try XCTUnwrap(attributes[kSecAttrPrivateKeyAttrs as String] as? [String: Any])
        XCTAssertNotNil(privateAttributes[kSecAttrAccessControl as String],
                        "the biometric access control is attached to the private key")
        XCTAssertEqual(privateAttributes[kSecAttrIsPermanent as String] as? Bool, true)
        XCTAssertEqual(privateAttributes[kSecAttrApplicationTag as String] as? Data,
                       Data("com.grapsee.grapmail.device-credential.v1".utf8))
    }

    func testSimulatorFallbackStaysOnThisDeviceWithoutClaimingAnEnclave() {
        let attributes = DeviceCredentialKey.generationAttributes(
            accessControl: nil, secureEnclave: false)
        XCTAssertNil(attributes[kSecAttrTokenID as String])
        let privateAttributes = attributes[kSecAttrPrivateKeyAttrs as String] as? [String: Any]
        XCTAssertEqual(privateAttributes?[kSecAttrAccessible as String] as? String,
                       kSecAttrAccessibleWhenUnlockedThisDeviceOnly as String)
        XCTAssertNil(privateAttributes?[kSecAttrAccessControl as String])
    }

    func testSpkiWrapperIsTheStandardP256SubjectPublicKeyInfo() throws {
        let key = P256.Signing.PrivateKey()
        let wrapped = try XCTUnwrap(
            DeviceCredentialKey.spki(fromRawPoint: key.publicKey.x963Representation))
        XCTAssertEqual(wrapped.count, 91)
        XCTAssertEqual(wrapped, key.publicKey.derRepresentation,
                       "the server parses exactly this SPKI")
        // And it is a usable P-256 public key, not just the right length.
        XCTAssertNoThrow(try P256.Signing.PublicKey(derRepresentation: wrapped))
    }

    func testSpkiRejectsAnythingThatIsNotAnUncompressedP256Point() {
        XCTAssertNil(DeviceCredentialKey.spki(fromRawPoint: Data()))
        XCTAssertNil(DeviceCredentialKey.spki(fromRawPoint: Data(repeating: 0x04, count: 64)))
        var bad = Data(repeating: 1, count: 65)
        bad[0] = 0x02  // a compressed point is not what SecKeyCopyExternalRepresentation emits
        XCTAssertNil(DeviceCredentialKey.spki(fromRawPoint: bad))
    }

    func testRequestBodiesUseTheServerContractKeys() throws {
        let challenge = try JSONEncoder().encode(
            DeviceCredentialChallengeRequest(installationId: "install-1", publicKey: "pk-1"))
        XCTAssertEqual(
            try XCTUnwrap(JSONSerialization.jsonObject(with: challenge) as? [String: String]),
            ["installationId": "install-1", "publicKey": "pk-1"])

        let verify = try JSONEncoder().encode(
            DeviceCredentialVerifyRequest(challengeId: "c1", signature: "s1"))
        XCTAssertEqual(
            try XCTUnwrap(JSONSerialization.jsonObject(with: verify) as? [String: String]),
            ["challengeId": "c1", "signature": "s1"])
    }

    func testResponsesDecodeTheIssuedChallengeAndTheVerifiedVerdict() throws {
        let challengeJSON = #"{"success":true,"challengeId":"c1","nonce":"bm9uY2U=","expiresAt":"2026-12-09T10:10:00.000Z"}"#
        let challenge = try JSONDecoder().decode(
            DeviceCredentialChallengeResponse.self, from: Data(challengeJSON.utf8))
        XCTAssertTrue(challenge.success)
        XCTAssertEqual(challenge.challengeId, "c1")
        XCTAssertEqual(challenge.nonce, "bm9uY2U=")

        let verifyJSON = #"{"success":true,"verified":true,"credentialId":"cred-1"}"#
        let verify = try JSONDecoder().decode(
            DeviceCredentialVerifyResponse.self, from: Data(verifyJSON.utf8))
        XCTAssertTrue(verify.success)
        XCTAssertTrue(verify.verified)
        XCTAssertEqual(verify.credentialId, "cred-1")
    }
}
