import CryptoKit
import XCTest
@testable import GrapMail

/// The iOS renderer's contract with the backend, mirroring the Android JVM
/// tests (NotificationSpecTest / NotificationAuthorityTest): what it accepts,
/// what it degrades, and what it refuses outright.
final class CampaignNotificationTests: XCTestCase {

    // ── fixtures ───────────────────────────────────────────────────────────

    private let appUpdateConfig = """
        "version": 1,
        "type": "app_update",
        "authority": "grapmail_official",
        "priority": "high",
        "category": "update",
        "presentation": {
          "title": "Immediate update required",
          "body": "Important fixes are available. Please update GrapMail before continuing.",
          "accentColor": "brand",
          "layout": { "style": "auto", "headsUp": true }
        },
        "actions": [
          {
            "id": "update",
            "label": "Update now",
            "icon": "play_store",
            "primary": true,
            "action": { "kind": "open_play_store", "package": "com.grapsee.grapmail" }
          }
        ],
        "grouping": { "key": "app_update", "tag": "app_update" }
        """

    private func envelope(
        config: String? = nil,
        id: String = "11111111-2222-4333-8444-555555555555",
        exp: Int64? = nil,
        v: Int = 1
    ) -> String {
        let body = config ?? appUpdateConfig
        let expiry = exp.map { "\"exp\": \($0)," } ?? ""
        return """
        { "v": \(v), "id": "\(id)", \(expiry) "config": { \(body) } }
        """
    }

    private func parse(_ json: String, locale: String = "en-US", now: Int64 = 1_800_000_000) -> CampaignPayload? {
        CampaignSpecParser.parse(envelopeJSON: json, locale: locale,
                                 now: Date(timeIntervalSince1970: TimeInterval(now))).payload
    }

    private func rejected(_ json: String, locale: String = "en-US", now: Int64 = 1_800_000_000) -> String? {
        CampaignSpecParser.parse(envelopeJSON: json, locale: locale,
                                 now: Date(timeIntervalSince1970: TimeInterval(now))).rejection
    }

    // ── schema parsing ────────────────────────────────────────────────────

    func testProductionAppUpdateCampaignParsesWithItsPrimaryAction() {
        let payload = parse(envelope())!
        XCTAssertEqual(payload.title, "Immediate update required")
        XCTAssertEqual(payload.type, "app_update")
        XCTAssertEqual(payload.actions.count, 1)
        XCTAssertEqual(payload.actions[0].label, "Update now")
        XCTAssertTrue(payload.actions[0].primary)
        XCTAssertEqual(payload.actions[0].action, .openPlayStore("com.grapsee.grapmail"))
        XCTAssertEqual(payload.notificationTag, "app_update")
        XCTAssertTrue(payload.isUrgent)
        XCTAssertTrue(payload.fallbacks.isEmpty)
    }

    func testNewerSchemaVersionIsRefusedNotRenderedAsV1() {
        XCTAssertEqual(rejected(envelope(v: 2)), "unsupported_version")
        XCTAssertEqual(rejected(envelope(config: """
            "version": 2, "type": "app_update", "authority": "grapmail_official",
            "presentation": { "title": "x" }
            """)), "unsupported_version")
    }

    func testPayloadThatIsNotGrapMailOfficialIsRefused() {
        XCTAssertEqual(rejected(envelope().replacingOccurrences(of: "grapmail_official", with: "some_mail_sender")),
                       "not_official")
    }

    func testUnknownFieldIsANewerContractRefusedStrictly() {
        let json = envelope().replacingOccurrences(of: "\"priority\": \"high\",", with: "\"priority\": \"high\", \"surprise\": 1,")
        XCTAssertEqual(rejected(json), "invalid_json")
    }

    func testUnknownFieldInAnActionIsAlsoRefused() {
        let json = envelope().replacingOccurrences(of: "\"kind\": \"open_play_store\"",
                                                  with: "\"kind\": \"open_play_store\", \"intent\": \"x\"")
        XCTAssertEqual(rejected(json), "invalid_json")
    }

    func testExpiredEnvelopeIsNeverShown() {
        XCTAssertEqual(rejected(envelope(exp: 1_799_999_999), now: 1_800_000_000), "expired")
    }

    func testUnknownActionKindIsDroppedWithoutLosingTheKnownOnes() {
        let payload = parse(envelope(config: """
            "version": 1, "type": "app_update", "authority": "grapmail_official",
            "presentation": { "title": "Update" },
            "actions": [
              { "id": "bad", "label": "Launch", "action": { "kind": "launch_intent" } },
              { "id": "good", "label": "Open", "action": { "kind": "open_screen", "screen": "settings" } }
            ]
            """))!
        XCTAssertEqual(payload.actions.map(\.id), ["good"])
        XCTAssertEqual(payload.actions[0].action, .openScreen(.settings))
    }

    func testOnlyHTTPSDestinationsOnApprovedHostsSurvive() {
        func action(_ kind: String, _ url: String) -> CampaignPayload {
            parse(envelope(config: """
                "version": 1, "type": "campaign", "authority": "grapmail_official",
                "presentation": { "title": "Hello" },
                "actions": [ { "id": "a", "label": "Open", "action": { "kind": "\(kind)", "url": "\(url)" } } ]
                """))!
        }
        XCTAssertTrue(action("open_url", "http://grapsee.com/help").actions.isEmpty)
        XCTAssertTrue(action("open_url", "https://evil.example/phish").actions.isEmpty)
        XCTAssertTrue(action("open_url", "https://grapsee.com.evil.example/phish").actions.isEmpty)
        XCTAssertTrue(action("open_url", "https://grapsee.com@evil.example/phish").actions.isEmpty)
        XCTAssertEqual(action("open_url", "https://grapsee.com/help").actions[0].action,
                       .openURL("https://grapsee.com/help"))
        XCTAssertEqual(action("open_url", "https://play.google.com/store/apps/details?id=x").actions[0].action,
                       .openURL("https://play.google.com/store/apps/details?id=x"))
    }

    func testMailboxOperationsAreOnlyAcceptedOnAMailNotice() {
        func withType(_ type: String) -> CampaignPayload {
            parse(envelope(config: """
                "version": 1, "type": "\(type)", "authority": "grapmail_official",
                "presentation": { "title": "Hello" },
                "actions": [
                  { "id": "archive", "label": "Archive", "action": { "kind": "mail_action", "operation": "archive", "messageId": "aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee" } }
                ]
                """))!
        }
        XCTAssertFalse(withType("mail").actions.isEmpty)
        XCTAssertTrue(withType("app_update").actions.isEmpty)
    }

    func testOversizedTextIsClampedNeverCutMidEmoji() {
        let long = String(repeating: "😀", count: 200)
        let payload = parse(envelope(config: """
            "version": 1, "type": "campaign", "authority": "grapmail_official",
            "presentation": { "title": "\(long)" }
            """))!
        XCTAssertLessThanOrEqual(payload.title.unicodeScalars.count, CampaignNotificationSpec.maxTitle)
        XCTAssertEqual(payload.title, String(repeating: "😀", count: CampaignNotificationSpec.maxTitle))
    }

    func testLocalisationResolvesExactLocaleBaseLanguageAndFallback() {
        let config = """
            "version": 1, "type": "campaign", "authority": "grapmail_official",
            "presentation": { "title": { "key": "title" }, "body": { "key": "missing", "fallback": "Fallback body" } },
            "localisation": {
              "default": "en",
              "strings": { "en": { "title": "English" }, "ar": { "title": "عربي" }, "ar-EG": { "title": "مصري" } }
            }
            """
        XCTAssertEqual(parse(envelope(config: config), locale: "ar-EG")!.title, "مصري")
        XCTAssertEqual(parse(envelope(config: config), locale: "ar-SA")!.title, "عربي")
        XCTAssertEqual(parse(envelope(config: config), locale: "fr")!.title, "English")
        XCTAssertEqual(parse(envelope(config: config), locale: "fr")!.body, "Fallback body")
    }

    func testUnknownLayoutStyleFallsBackToAutoAndSaysSo() {
        let payload = parse(envelope(config: """
            "version": 1, "type": "campaign", "authority": "grapmail_official",
            "presentation": { "title": "Hello", "layout": { "style": "carousel" } }
            """))!
        XCTAssertEqual(payload.layout.style, .auto)
        XCTAssertTrue(payload.fallbacks.contains { $0.hasPrefix("style:") })
    }

    func testUnknownBundledIconIsDroppedAndInvalidColourDegrades() {
        let payload = parse(envelope(config: """
            "version": 1, "type": "campaign", "authority": "grapmail_official",
            "presentation": { "title": "Hello", "icon": { "kind": "bundled", "name": "skull" }, "accentColor": "not-a-colour" }
            """))!
        XCTAssertNil(payload.icon)
        XCTAssertNil(payload.accentColor)
        XCTAssertTrue(payload.fallbacks.contains { $0.hasPrefix("asset:") })
        XCTAssertTrue(payload.fallbacks.contains { $0.hasPrefix("colour:") })
    }

    func testMoreThanThreeActionsKeepTheFirstThreeAndRecordTheTruncation() {
        let payload = parse(envelope(config: """
            "version": 1, "type": "campaign", "authority": "grapmail_official",
            "presentation": { "title": "Hello" },
            "actions": [
              { "id": "a", "label": "A", "action": { "kind": "dismiss" } },
              { "id": "b", "label": "B", "action": { "kind": "dismiss" } },
              { "id": "c", "label": "C", "action": { "kind": "dismiss" } },
              { "id": "d", "label": "D", "action": { "kind": "dismiss" } }
            ]
            """))!
        XCTAssertEqual(payload.actions.count, 3)
        XCTAssertTrue(payload.fallbacks.contains("actions:truncated"))
    }

    func testPayloadAboveTheSizeCeilingIsRefusedBeforeParsing() {
        let huge = envelope().replacingOccurrences(of: "Immediate update required",
                                                   with: String(repeating: "x", count: 9000))
        XCTAssertEqual(rejected(huge), "payload_too_large")
    }

    func testMalformedIdCannotBecomeANotificationTag() {
        XCTAssertEqual(rejected(envelope(id: "../../etc/passwd")), "invalid_id")
        // ICU's `$` matches before a trailing newline; the whole-string check
        // must still refuse it, as Kotlin's Regex.matches does.
        XCTAssertEqual(rejected(envelope(id: "abc\\n")), "invalid_id")
    }

    func testBundledPlayStoreIconIsAcceptedForTheLargeIcon() {
        let payload = parse(envelope(config: """
            "version": 1, "type": "app_update", "authority": "grapmail_official",
            "presentation": { "title": "Update", "largeIcon": { "kind": "bundled", "name": "play_store" } }
            """))!
        XCTAssertEqual(payload.largeIcon, .bundled("play_store"))
    }

    func testHTTPSImageIsKeptPlainHTTPIsNot() {
        func icon(_ url: String) -> CampaignAsset? {
            parse(envelope(config: """
                "version": 1, "type": "campaign", "authority": "grapmail_official",
                "presentation": { "title": "Hello", "image": { "kind": "https", "url": "\(url)" } }
                """))!.image
        }
        XCTAssertEqual(icon("https://cdn.grapsee.com/a.png"), .remote("https://cdn.grapsee.com/a.png"))
        XCTAssertNil(icon("http://cdn.grapsee.com/a.png"))
    }

    func testEmphasisAccessibilityAndActionDescriptionsAreKept() {
        let payload = parse(envelope(config: """
            "version": 1, "type": "campaign", "authority": "grapmail_official",
            "presentation": {
              "title": "Hello", "titleStyle": { "emphasis": "bold", "size": "large" },
              "body": "Body", "bodyStyle": { "emphasis": "italic", "size": "small" }
            },
            "actions": [ { "id": "a", "label": "Open", "action": { "kind": "dismiss" } } ],
            "accessibility": {
              "contentDescription": "Reads the announcement",
              "actionDescriptions": { "a": "Opens nothing" }
            }
            """))!
        XCTAssertEqual(payload.titleEmphasis, .bold)
        XCTAssertEqual(payload.bodyEmphasis, .italic)
        XCTAssertEqual(payload.titleSize, .large)
        XCTAssertEqual(payload.bodySize, .small)
        XCTAssertEqual(payload.contentDescription, "Reads the announcement")
        XCTAssertEqual(payload.actionDescriptions["a"], "Opens nothing")
    }

    // ── signature verification ───────────────────────────────────────────

    private func keypair() -> P256.Signing.PrivateKey { P256.Signing.PrivateKey() }

    private func publicKeyBase64(_ key: P256.Signing.PrivateKey) -> String {
        key.publicKey.derRepresentation.base64EncodedString()
    }

    private func sign(_ payload: String, _ key: P256.Signing.PrivateKey) -> String {
        let signature = try! key.signature(for: Data(payload.utf8)).derRepresentation
        return signature.base64EncodedString()
            .replacingOccurrences(of: "+", with: "-")
            .replacingOccurrences(of: "/", with: "_")
            .replacingOccurrences(of: "=", with: "")
    }

    func testSignatureOverTheExactPayloadVerifies() {
        let key = keypair()
        let payload = NotificationAuthority.base64URLEncodeForTesting("{\"v\":1,\"id\":\"c1\"}")
        XCTAssertTrue(NotificationAuthority.verify(payload: payload, signatureBase64URL: sign(payload, key),
                                                   publicKeyBase64: publicKeyBase64(key)))
    }

    func testTamperedPayloadOrDifferentKeyIsRefused() {
        let key = keypair()
        let payload = "eyJ2IjoxLCJpZCI6ImMxIn0"
        let signature = sign(payload, key)
        XCTAssertFalse(NotificationAuthority.verify(payload: payload + "x", signatureBase64URL: signature,
                                                    publicKeyBase64: publicKeyBase64(key)))
        XCTAssertFalse(NotificationAuthority.verify(payload: payload, signatureBase64URL: signature,
                                                    publicKeyBase64: publicKeyBase64(keypair())))
        XCTAssertFalse(NotificationAuthority.verify(payload: payload, signatureBase64URL: "not-a-signature",
                                                    publicKeyBase64: publicKeyBase64(key)))
    }

    func testUnconfiguredBuildVerifiesNothing() {
        let key = keypair()
        let payload = "abc"
        XCTAssertFalse(NotificationAuthority.isConfigured(NotificationAuthority.unconfigured))
        XCTAssertFalse(NotificationAuthority.verify(payload: payload, signatureBase64URL: sign(payload, key),
                                                    publicKeyBase64: NotificationAuthority.unconfigured))
        XCTAssertFalse(NotificationAuthority.verify(payload: payload, signatureBase64URL: sign(payload, key),
                                                    publicKeyBase64: ""))
    }

    func testKeyIdIsTheBackends16HexAndFollowsTheKey() {
        let a = publicKeyBase64(keypair())
        let b = publicKeyBase64(keypair())
        XCTAssertEqual(NotificationAuthority.keyId(a)?.count, 16)
        XCTAssertNotNil(NotificationAuthority.keyId(a)?.range(of: #"^[0-9a-f]{16}$"#, options: .regularExpression))
        XCTAssertNotEqual(NotificationAuthority.keyId(a), NotificationAuthority.keyId(b))
    }

    // ── action mapping ───────────────────────────────────────────────────

    func testActionDescriptorsRoundTripAndRevalidate() {
        let payload = parse(envelope(config: """
            "version": 1, "type": "campaign", "authority": "grapmail_official",
            "presentation": { "title": "Hello" },
            "actions": [ { "id": "a", "label": "Open", "action": { "kind": "open_url", "url": "https://grapsee.com/help" } } ]
            """))!
        let descriptor = CampaignActionDescriptor(button: payload.actions[0])
        XCTAssertEqual(descriptor.validatedAction(), .openURL("https://grapsee.com/help"))
        XCTAssertEqual(CampaignActionDescriptor(dictionary: descriptor.dictionary)?.validatedAction(),
                       .openURL("https://grapsee.com/help"))
    }

    func testDescriptorTargetsAreRevalidatedNotTrusted() {
        func action(_ fields: [String: String]) -> CampaignAction? {
            CampaignActionDescriptor(dictionary: fields)?.validatedAction()
        }
        XCTAssertNil(action(["kind": "open_url", "url": "https://grapsee.com.evil.example/x"]))
        XCTAssertNil(action(["kind": "open_url", "url": "https://grapsee.com@evil.example/x"]))
        XCTAssertNil(action(["kind": "open_url", "url": "http://grapsee.com/x"]))
        XCTAssertNil(action(["kind": "open_url", "url": "https://grapsee.com:8443/x"]))
        XCTAssertEqual(action(["kind": "open_url", "url": "https://grapsee.com:443/x"]),
                       .openURL("https://grapsee.com:443/x"))
        XCTAssertEqual(action(["kind": "open_screen", "screen": "settings"]), .openScreen(.settings))
        XCTAssertEqual(action(["kind": "open_screen", "screen": "not-a-screen"]), .openScreen(.inbox))
        XCTAssertNil(action(["kind": "open_mail", "messageId": "../../x"]))
        XCTAssertNil(action(["kind": "open_mail", "messageId": "aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee\n"]))
        XCTAssertNil(action(["kind": "mail_action", "messageId": "aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee",
                             "operation": "delete"]))
        XCTAssertEqual(action(["kind": "mail_action", "messageId": "aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee",
                               "operation": "archive"]),
                       .mailbox(.archive, "aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee"))
        XCTAssertEqual(action(["kind": "acknowledge", "eventId": "not an id"]), .acknowledge(nil))
        XCTAssertEqual(action(["kind": "dismiss"]), .dismiss)
        XCTAssertNil(action(["kind": "launch_intent"]))
    }

    func testDescriptorWithAnUnknownFieldIsRejected() {
        XCTAssertNil(CampaignActionDescriptor(dictionary: [
            "kind": "dismiss", "arbitrary": "value",
        ]))
        XCTAssertNil(CampaignActionDescriptor(dictionary: [
            "kind": "open_url", "url": 42,
        ]))
        XCTAssertNil(CampaignActionDescriptor(dictionary: ["url": "https://grapsee.com"]))
    }

    func testPlayStorePackageFallsBackToNilWhenInvalid() {
        XCTAssertEqual(CampaignActionDescriptor(dictionary: [
            "kind": "open_play_store", "packageName": "not a package",
        ])?.validatedAction(), .openPlayStore(nil))
        XCTAssertEqual(CampaignActionDescriptor(dictionary: [
            "kind": "open_play_store", "packageName": "com.grapsee.grapmail",
        ])?.validatedAction(), .openPlayStore("com.grapsee.grapmail"))
    }

    func testConfiguredAuthorityRefusesUnsignedWhileUnconfiguredKeepsTheFallback() {
        let key = keypair()
        let publicKey = publicKeyBase64(key)
        let payloadText = NotificationAuthority.base64URLEncodeForTesting(envelope())
        let unsigned: [AnyHashable: Any] = [
            "type": "grapmail.notification", "v": "1", "payload": payloadText,
        ]
        // No key bundled: the APNs channel binding is the authority.
        XCTAssertNotNil(CampaignPayloadReader.read(unsigned, publicKey: NotificationAuthority.unconfigured,
                                                  locale: "en-US").payload)
        // Key bundled: an unsigned payload is refused, never rendered.
        XCTAssertEqual(CampaignPayloadReader.read(unsigned, publicKey: publicKey,
                                                  locale: "en-US").rejection, "bad_signature")

        let signed: [AnyHashable: Any] = unsigned.merging([
            "sig": sign(payloadText, key), "kid": NotificationAuthority.keyId(publicKey)!,
        ]) { _, new in new }
        XCTAssertNotNil(CampaignPayloadReader.read(signed, publicKey: publicKey, locale: "en-US").payload)
        XCTAssertEqual(CampaignPayloadReader.read(signed, publicKey: publicKeyBase64(keypair()),
                                                  locale: "en-US").rejection, "bad_signature")
        let tampered = signed.merging(["payload": payloadText + "x"]) { _, new in new }
        XCTAssertEqual(CampaignPayloadReader.read(tampered, publicKey: publicKey,
                                                  locale: "en-US").rejection, "bad_signature")
    }

    // ── fallback layout ──────────────────────────────────────────────────

    func testVisibleBodyPrefersBodyThenInboxLinesThenSubtitle() {
        let withBody = parse(envelope(config: """
            "version": 1, "type": "campaign", "authority": "grapmail_official",
            "presentation": { "title": "T", "subtitle": "S", "body": "B", "inboxLines": ["L1", "L2"] }
            """))!
        XCTAssertEqual(CampaignNotificationContent.visibleBody(for: withBody), "B")

        let withLines = parse(envelope(config: """
            "version": 1, "type": "campaign", "authority": "grapmail_official",
            "presentation": { "title": "T", "subtitle": "S", "inboxLines": ["L1", "L2"] }
            """))!
        XCTAssertEqual(CampaignNotificationContent.visibleBody(for: withLines), "L1\nL2")

        let withSubtitle = parse(envelope(config: """
            "version": 1, "type": "campaign", "authority": "grapmail_official",
            "presentation": { "title": "T", "subtitle": "S" }
            """))!
        XCTAssertEqual(CampaignNotificationContent.visibleBody(for: withSubtitle), "S")

        let titleOnly = parse(envelope(config: """
            "version": 1, "type": "campaign", "authority": "grapmail_official",
            "presentation": { "title": "T" }
            """))!
        XCTAssertNil(CampaignNotificationContent.visibleBody(for: titleOnly))
    }

    func testMissingTitleFallsBackToGrapMailAndSaysSo() {
        let payload = parse(envelope(config: """
            "version": 1, "type": "campaign", "authority": "grapmail_official",
            "presentation": { "title": "   " }
            """))!
        XCTAssertEqual(payload.title, "GrapMail")
        XCTAssertTrue(payload.fallbacks.contains("title:missing"))
    }

    func testCategoryIsStablePerActionSetAndCarriesTheButtons() {
        let first = parse(envelope())!
        let second = parse(envelope())!
        XCTAssertEqual(CampaignNotificationContent.categoryIdentifier(for: first),
                       CampaignNotificationContent.categoryIdentifier(for: second))

        let other = parse(envelope(config: """
            "version": 1, "type": "campaign", "authority": "grapmail_official",
            "presentation": { "title": "Hello" },
            "actions": [ { "id": "a", "label": "Open", "action": { "kind": "open_screen", "screen": "inbox" } } ]
            """))!
        XCTAssertNotEqual(CampaignNotificationContent.categoryIdentifier(for: first),
                          CampaignNotificationContent.categoryIdentifier(for: other))

        let category = CampaignNotificationContent.category(for: first)
        XCTAssertEqual(category.identifier, CampaignNotificationContent.categoryIdentifier(for: first))
        XCTAssertEqual(category.actions.count, first.actions.count)
        XCTAssertTrue(category.options.contains(.customDismissAction))
        XCTAssertEqual(category.actions[0].identifier, CampaignNotificationContent.actionIdentifier(index: 0))
        XCTAssertEqual(CampaignNotificationContent.actionIndex(from: category.actions[0].identifier), 0)
    }

    func testRenderedContentCarriesOnlyValidatedUserInfo() {
        let payload = parse(envelope())!
        let content = CampaignNotificationContent.content(for: payload)
        XCTAssertEqual(content.title, payload.title)
        XCTAssertEqual(content.threadIdentifier, payload.notificationTag)
        XCTAssertEqual(content.categoryIdentifier, CampaignNotificationContent.categoryIdentifier(for: payload))
        XCTAssertEqual(content.userInfo[CampaignNotificationContent.userInfoCampaign] as? String, payload.id)
        XCTAssertEqual(content.userInfo[CampaignNotificationContent.userInfoDefaultAction] as? Int, 0)

        let raw = content.userInfo[CampaignNotificationContent.userInfoActions] as? [Any]
        let descriptor = CampaignActionDescriptor(
            dictionary: (raw?.first as? [String: Any]) ?? [:])
        XCTAssertEqual(descriptor?.validatedAction(), .openPlayStore("com.grapsee.grapmail"))
    }

    func testUnconfiguredBundledKeyIsTheDocumentedFallback() {
        XCTAssertEqual(NotificationAuthority.unconfigured, "unconfigured")
        XCTAssertFalse(NotificationAuthority.isConfigured(NotificationAuthority.unconfigured))
    }
}

private extension NotificationAuthority {
    /// The test's own base64url encoder, so a payload can be signed exactly as
    /// the backend writes it (`Buffer.toString('base64url')`).
    static func base64URLEncodeForTesting(_ value: String) -> String {
        Data(value.utf8).base64EncodedString()
            .replacingOccurrences(of: "+", with: "-")
            .replacingOccurrences(of: "/", with: "_")
            .replacingOccurrences(of: "=", with: "")
    }
}
