import Foundation

/// Reads one APNs campaign payload: the transport checks, the signature, and
/// the schema parse, in that order. Shared by the app delegate and the
/// notification service extension so both verify the exact same bytes with the
/// exact same allowlist.
enum CampaignPayloadReader {
    static let payloadType = "grapmail.notification"
    static let maxPayloadCharacters = 6000

    /// The backend's own discriminator (`buildCampaignPush` in
    /// services/shared/src/lib/notification-campaigns.ts).
    static func isCampaign(_ userInfo: [AnyHashable: Any]) -> Bool {
        (userInfo["type"] as? String) == payloadType
    }

    /// `.ok` only when the payload was signed (or the build is unconfigured,
    /// the documented APNs channel-binding fallback), in date, and parsed.
    static func read(
        _ userInfo: [AnyHashable: Any],
        publicKey: String = NotificationAuthority.bundledPublicKey(),
        locale: String = Locale.current.identifier,
        now: Date = Date()
    ) -> CampaignParseResult {
        guard isCampaign(userInfo) else { return .rejected("not_campaign") }
        let version = userInfo["v"] as? String ?? "1"
        guard version == String(CampaignNotificationSpec.supportedVersion) else {
            return .rejected("unsupported_transport_version")
        }
        guard let payloadText = userInfo["payload"] as? String,
              !payloadText.isEmpty, payloadText.count <= maxPayloadCharacters else {
            return .rejected("missing_payload")
        }
        let signature = String((userInfo["sig"] as? String ?? "").prefix(200))
        if NotificationAuthority.isConfigured(publicKey) {
            // A configured build refuses anything it cannot prove GrapMail sent.
            guard NotificationAuthority.verify(payload: payloadText, signatureBase64URL: signature,
                                               publicKeyBase64: publicKey) else {
                return .rejected("bad_signature")
            }
            if let kid = userInfo["kid"] as? String, !kid.isEmpty,
               let expected = NotificationAuthority.keyId(publicKey), kid != expected {
                return .rejected("unknown_key")
            }
        }
        // No bundled key yet: the APNs channel binding (a token registered by
        // an authenticated call) is the authority the brief allows, exactly as
        // the FCM channel is on Android.

        guard let data = NotificationAuthority.base64URLDecode(payloadText),
              let envelope = String(data: data, encoding: .utf8) else {
            return .rejected("not_base64url")
        }
        let result = CampaignSpecParser.parse(envelopeJSON: envelope, locale: locale, now: now)
        if case let .ok(payload) = result, let expires = payload.expiresAtEpochSeconds,
           expires <= Int64(now.timeIntervalSince1970) {
            return .rejected("expired")
        }
        return result
    }
}
