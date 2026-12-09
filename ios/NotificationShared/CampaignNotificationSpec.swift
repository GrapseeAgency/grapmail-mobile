import Foundation

/// The declarative notification configuration, as the phone reads it.
///
/// ── THIS FILE IS THE SECURITY BOUNDARY ──────────────────────────────────────
/// The payload arrived over APNs, but APNs proves who sent it, not that the
/// design is sane. Everything here is validated before a single
/// `UNNotificationAction` is built: the schema version must be one this build
/// knows, the authority must be GrapMail's own, every action kind must be in
/// `CampaignAction`'s closed enum, URLs must be https and on an approved host,
/// text is clamped, and a config that exceeds a platform limit degrades to what
/// the native layout can draw (recorded in `CampaignPayload.fallbacks`) instead
/// of rendering half-way.
///
/// No UIKit or UserNotifications type appears here, on purpose: the parser and
/// the allowlist are unit-tested without a simulator notification centre.
///
/// The Android twin is `logic/notifications/NotificationSpec.kt`; the backend
/// contract is `services/shared/src/lib/notification-spec.ts`.
enum CampaignNotificationSpec {
    static let supportedVersion = 1
    static let maxEnvelopeCharacters = 8192
    static let maxEnvelopeBytes = 6144
    static let maxTitle = 120
    static let maxSubtitle = 120
    static let maxBody = 500
    static let maxActionLabel = 40
    static let maxActions = 3
    static let maxInboxLines = 6
    static let maxURLLength = 500
}

// ── the sanitised result the renderer draws ─────────────────────────────────

struct CampaignPayload: Equatable {
    let id: String
    let replaceKey: String?
    let expiresAtEpochSeconds: Int64?
    let type: String
    let priority: String
    let category: String?
    let title: String
    let subtitle: String?
    let body: String?
    let titleEmphasis: CampaignEmphasis
    let bodyEmphasis: CampaignEmphasis
    let titleSize: CampaignTextSize
    let bodySize: CampaignTextSize
    let textColor: String?
    let accentColor: String?
    let backgroundColor: String?
    let icon: CampaignAsset?
    let largeIcon: CampaignAsset?
    let thumbnail: CampaignAsset?
    let image: CampaignAsset?
    let layout: CampaignLayout
    let inboxLines: [String]
    let actions: [CampaignButton]
    let groupKey: String?
    let groupTag: String?
    let groupSummary: String?
    let groupAlertMode: String?
    let accessibilityLabel: String?
    let contentDescription: String?
    let actionDescriptions: [String: String]

    /// What had to be degraded to fit the platform, for the diagnostics log.
    let fallbacks: [String]

    /// The tag the notification replaces on: a replacement campaign shares it,
    /// so the old notice disappears instead of stacking.
    var notificationTag: String { groupTag ?? replaceKey ?? id }

    var isUrgent: Bool { priority == "high" || layout.headsUp }

    /// The action a plain tap should run: the first button that is not a
    /// dismissal, else none (the tap then opens the inbox).
    var defaultActionIndex: Int? {
        actions.firstIndex { action in
            if case .dismiss = action.action { return false }
            return true
        }
    }
}

struct CampaignButton: Equatable {
    let id: String
    let label: String
    let icon: String?
    let primary: Bool
    let authenticationRequired: Bool
    let action: CampaignAction
}

/// The closed action vocabulary. The device builds every destination from
/// these values; nothing in the payload names a class, an action string or a
/// scheme.
enum CampaignAction: Equatable {
    case openPlayStore(String?)
    case openScreen(NotificationScreen)
    case openURL(String)
    case openMail(String)
    case mailbox(MailboxOperation, String)
    case acknowledge(String?)
    case dismiss
}

enum MailboxOperation: String, Equatable {
    case archive, read
}

/// Screens an official notification may open. Each maps to an existing route
/// in RootView; an unknown name is not a screen.
enum NotificationScreen: String, CaseIterable, Equatable {
    case inbox, scheduled, subscriptions, compose, security, settings, account

    init?(wire: String) {
        self.init(rawValue: wire)
    }
}

enum CampaignAsset: Equatable {
    case bundled(String)
    case remote(String)
}

struct CampaignLayout: Equatable {
    let style: CampaignLayoutStyle
    let collapsedLines: Int
    let expandedLines: Int
    let alignment: CampaignLayoutAlignment
    let spacing: CampaignLayoutSpacing
    let headsUp: Bool
    let showTimestamp: Bool
}

enum CampaignLayoutStyle: Equatable { case auto, bigText, bigPicture, decorated, inbox }
enum CampaignLayoutAlignment: Equatable { case start, center }
enum CampaignLayoutSpacing: Equatable { case compact, normal, comfortable }
enum CampaignEmphasis: Equatable { case normal, bold, italic }
enum CampaignTextSize: Equatable { case small, medium, large }

enum CampaignParseResult: Equatable {
    case ok(CampaignPayload)
    case rejected(String)

    var payload: CampaignPayload? {
        if case let .ok(payload) = self { return payload }
        return nil
    }

    var rejection: String? {
        if case let .rejected(reason) = self { return reason }
        return nil
    }
}

/// Drawables the app actually bundles; a config can name one of these and
/// nothing else. The iOS renderer maps the name to an SF Symbol in the content
/// builder, never to a file path.
enum CampaignBundledAssets {
    static let allowed: Set<String> = [
        "notification", "app", "play_store", "mail", "security", "update",
        "maintenance", "announcement", "feature", "rich_media", "warning", "check",
    ]
}

/// The destinations an action may open. Exact GrapMail hosts plus Google Play.
/// Nothing else: a signed payload is trusted to be GrapMail's, not to send the
/// person anywhere.
enum NotificationDestinations {
    // Exact hosts. A subdomain is deliberately not enough: a dangling
    // subdomain is a classic takeover, and "grapsee.com.evil.example" is not
    // Grapsee's even though it ends with the name.
    static let approvedHosts: Set<String> = ["grapsee.com", "www.grapsee.com", "play.google.com"]

    static func isApprovedAction(_ raw: String) -> Bool { isApproved(raw, image: false) }
    static func isHTTPSImage(_ raw: String) -> Bool { isApproved(raw, image: true) }

    private static func isApproved(_ raw: String, image: Bool) -> Bool {
        guard raw.unicodeScalars.count <= CampaignNotificationSpec.maxURLLength,
              !raw.hasPrefix("//"),
              let components = URLComponents(string: raw),
              components.scheme?.lowercased() == "https",
              components.user == nil, components.password == nil,
              let host = components.host, !host.isEmpty else { return false }
        if let port = components.port, port != 443 { return false }
        if image { return true } // images: any https host, https is the policy
        return approvedHosts.contains(host.lowercased())
    }
}

/// The id shapes shared by the parser and the action handler. The handler
/// repeats every check because a value that crossed a process boundary is
/// input, not trust.
enum CampaignIdentifiers {
    static func isSafeID(_ value: String) -> Bool { matches(value, #"^[A-Za-z0-9_.:-]{1,64}$"#) }
    static func isMailID(_ value: String) -> Bool { matches(value, #"^[0-9a-fA-F-]{8,64}$"#) }
    static func isPlayPackage(_ value: String) -> Bool {
        value.count <= 200 && matches(value, #"^[a-zA-Z][a-zA-Z0-9_]*(\.[a-zA-Z][a-zA-Z0-9_]*)+$"#)
    }
    static func isHexColour(_ value: String) -> Bool { matches(value, #"^#[0-9a-fA-F]{6}$"#) }

    static func matches(_ value: String, _ pattern: String) -> Bool {
        // Whole-string match, like Kotlin's Regex.matches: ICU's `$` also
        // matches before a trailing newline, so the range itself is checked.
        guard let range = value.range(of: pattern, options: .regularExpression) else { return false }
        return range == value.startIndex..<value.endIndex
    }
}

// ── wire models (strict: an unknown field is a newer contract, not noise) ──

struct CampaignLocalizedText: Decodable, Equatable {
    let literal: String?
    let key: String?
    let fallback: String?

    private enum CodingKeys: String, CodingKey { case key, fallback }

    init(literal: String) {
        self.literal = literal
        key = nil
        fallback = nil
    }

    init(from decoder: Decoder) throws {
        let single = try decoder.singleValueContainer()
        if let value = try? single.decode(String.self) {
            literal = value
            key = nil
            fallback = nil
            return
        }
        let container = try decoder.container(keyedBy: CodingKeys.self)
        literal = nil
        key = try container.decodeIfPresent(String.self, forKey: .key)
        fallback = try container.decodeIfPresent(String.self, forKey: .fallback)
    }
}

private struct CampaignEnvelope: Decodable {
    let v: Int
    let id: String
    let iat: Int64?
    let exp: Int64?
    let replaceKey: String?
    let config: CampaignConfig
}

private struct CampaignConfig: Decodable {
    let version: Int
    let type: String
    let authority: String
    let priority: String?
    let category: String?
    let presentation: CampaignPresentation
    let actions: [CampaignActionDto]?
    let grouping: CampaignGrouping?
    let schedule: CampaignSchedule?
    let localisation: CampaignLocalisation?
    let accessibility: CampaignAccessibility?
}

private struct CampaignPresentation: Decodable {
    let title: CampaignLocalizedText
    let subtitle: CampaignLocalizedText?
    let body: CampaignLocalizedText?
    let titleStyle: CampaignEmphasisDto?
    let bodyStyle: CampaignEmphasisDto?
    let textColor: String?
    let accentColor: String?
    let backgroundColor: String?
    let icon: CampaignAssetDto?
    let largeIcon: CampaignAssetDto?
    let thumbnail: CampaignAssetDto?
    let image: CampaignAssetDto?
    let layout: CampaignLayoutDto?
    let inboxLines: [CampaignLocalizedText]?
}

private struct CampaignEmphasisDto: Decodable {
    let emphasis: String?
    let size: String?
}

private struct CampaignAssetDto: Decodable {
    let kind: String
    let name: String?
    let url: String?
}

private struct CampaignLayoutDto: Decodable {
    let style: String?
    let collapsedLines: Int?
    let expandedLines: Int?
    let alignment: String?
    let spacing: String?
    let headsUp: Bool?
    let showTimestamp: Bool?
}

private struct CampaignActionDto: Decodable {
    let id: String
    let label: CampaignLocalizedText
    let icon: String?
    let primary: Bool?
    let authenticationRequired: Bool?
    let action: CampaignActionBodyDto
}

private struct CampaignActionBodyDto: Decodable {
    let kind: String
    let packageName: String?
    let screen: String?
    let url: String?
    let messageId: String?
    let operation: String?
    let eventId: String?

    private enum CodingKeys: String, CodingKey {
        case kind, screen, url, messageId, operation, eventId
        case packageName = "package"
    }
}

private struct CampaignGrouping: Decodable {
    let key: String?
    let tag: String?
    let summary: CampaignLocalizedText?
    let alertMode: String?
}

private struct CampaignSchedule: Decodable {
    let sendAt: String?
    let expiresAt: String?
    let replaceKey: String?
}

private struct CampaignLocalisation: Decodable {
    let defaultLocale: String
    let strings: [String: [String: String]]

    private enum CodingKeys: String, CodingKey {
        case strings
        case defaultLocale = "default"
    }
}

private struct CampaignAccessibility: Decodable {
    let label: CampaignLocalizedText?
    let contentDescription: CampaignLocalizedText?
    let actionDescriptions: [String: CampaignLocalizedText]?
}

// ── the parser ─────────────────────────────────────────────────────────────

enum CampaignSpecParser {
    /// Parse one signed envelope. `locale` is the device language tag
    /// ("ar-EG", "pt-BR"); `now` is injectable so expiry is testable.
    static func parse(envelopeJSON: String, locale: String = "en", now: Date = Date()) -> CampaignParseResult {
        let nowSeconds = Int64(now.timeIntervalSince1970)
        guard envelopeJSON.utf16.count <= CampaignNotificationSpec.maxEnvelopeCharacters,
              envelopeJSON.utf8.count <= CampaignNotificationSpec.maxEnvelopeBytes else {
            return .rejected("payload_too_large")
        }
        guard let data = envelopeJSON.data(using: .utf8),
              let raw = try? JSONSerialization.jsonObject(with: data),
              (try? validate(raw, as: envelopeShape, path: "envelope")) != nil else {
            return .rejected("invalid_json")
        }
        let envelope: CampaignEnvelope
        do {
            envelope = try JSONDecoder().decode(CampaignEnvelope.self, from: data)
        } catch {
            return .rejected("invalid_json")
        }
        if envelope.v != CampaignNotificationSpec.supportedVersion
            || envelope.config.version != CampaignNotificationSpec.supportedVersion {
            // A newer config rendered as v1 would silently lose fields.
            // Refusing is the only answer that keeps the contract.
            return .rejected("unsupported_version")
        }
        guard envelope.config.authority == "grapmail_official" else { return .rejected("not_official") }
        guard CampaignIdentifiers.isSafeID(envelope.id) else { return .rejected("invalid_id") }
        if let exp = envelope.exp, exp <= nowSeconds { return .rejected("expired") }
        return .ok(sanitize(envelope, locale: locale))
    }

    private static func sanitize(_ envelope: CampaignEnvelope, locale: String) -> CampaignPayload {
        let config = envelope.config
        let localiser = CampaignLocaliser(locale: locale, localisation: config.localisation)
        var fallbacks: [String] = []
        let presentation = config.presentation

        func colour(_ raw: String?, hexAllowed: Bool) -> String? {
            guard let raw else { return nil }
            if colourTokens.contains(raw) { return raw }
            if hexAllowed, CampaignIdentifiers.isHexColour(raw) { return raw.uppercased() }
            fallbacks.append("colour:\(raw)")
            return nil
        }

        func asset(_ raw: CampaignAssetDto?) -> CampaignAsset? {
            guard let raw else { return nil }
            if raw.kind == "bundled", let name = raw.name, CampaignBundledAssets.allowed.contains(name) {
                return .bundled(name)
            }
            if raw.kind == "https", let url = raw.url, NotificationDestinations.isHTTPSImage(url) {
                return .remote(url)
            }
            fallbacks.append("asset:\(raw.kind)")
            return nil
        }

        let type = notificationTypes.contains(config.type) ? config.type : "campaign"
        if type != config.type { fallbacks.append("type:\(config.type)") }

        var title = clamp(localiser.resolve(presentation.title)?.trimmingCharacters(in: .whitespacesAndNewlines) ?? "",
                          CampaignNotificationSpec.maxTitle)
        if title.isEmpty {
            title = "GrapMail"
            fallbacks.append("title:missing")
        }
        let subtitle = localiser.resolve(presentation.subtitle).map { clamp($0, CampaignNotificationSpec.maxSubtitle) }
        let body = localiser.resolve(presentation.body).map { clamp($0, CampaignNotificationSpec.maxBody) }
        let inboxLines = (presentation.inboxLines ?? [])
            .compactMap { localiser.resolve($0) }
            .prefix(CampaignNotificationSpec.maxInboxLines)
            .map { clamp($0, CampaignNotificationSpec.maxTitle) }

        let layoutDTO = presentation.layout
        let layout = CampaignLayout(
            style: {
                switch layoutDTO?.style ?? "auto" {
                case "big_text": return .bigText
                case "big_picture": return .bigPicture
                case "decorated": return .decorated
                case "inbox": return .inbox
                case "auto": return .auto
                case let other:
                    fallbacks.append("style:\(other)")
                    return .auto
                }
            }(),
            collapsedLines: min(max(layoutDTO?.collapsedLines ?? 1, 1), 3),
            expandedLines: min(max(layoutDTO?.expandedLines ?? 4, 1), 10),
            alignment: layoutDTO?.alignment == "center" ? .center : .start,
            spacing: {
                switch layoutDTO?.spacing ?? "normal" {
                case "compact": return .compact
                case "comfortable": return .comfortable
                default: return .normal
                }
            }(),
            headsUp: layoutDTO?.headsUp == true,
            showTimestamp: layoutDTO?.showTimestamp != false
        )

        // Mailbox operations are only meaningful on a mail notice; an update
        // or security alert carrying one is either a mistake or an attempt to
        // make a system notice act on a mailbox. Drop it, loudly.
        let mailboxAllowed = type == "mail"
        let actionDTOs = config.actions ?? []
        var actions: [CampaignButton] = []
        for dto in actionDTOs {
            if actions.count >= CampaignNotificationSpec.maxActions { break }
            if let button = button(dto, localiser: localiser, mailboxAllowed: mailboxAllowed) {
                actions.append(button)
            }
        }
        if actionDTOs.count > actions.count { fallbacks.append("actions:truncated") }

        let accessibility = config.accessibility
        return CampaignPayload(
            id: envelope.id,
            replaceKey: envelope.replaceKey.flatMap { CampaignIdentifiers.isSafeID($0) ? $0 : nil },
            expiresAtEpochSeconds: envelope.exp,
            type: type,
            priority: config.priority.flatMap { ["min", "low", "default", "high"].contains($0) ? $0 : nil } ?? "default",
            category: config.category.flatMap { $0.count <= 20 ? $0 : nil },
            title: title,
            subtitle: subtitle,
            body: body,
            titleEmphasis: emphasis(presentation.titleStyle),
            bodyEmphasis: emphasis(presentation.bodyStyle),
            titleSize: textSize(presentation.titleStyle),
            bodySize: textSize(presentation.bodyStyle),
            textColor: colour(presentation.textColor, hexAllowed: false),
            accentColor: colour(presentation.accentColor, hexAllowed: true),
            backgroundColor: colour(presentation.backgroundColor, hexAllowed: true),
            icon: asset(presentation.icon),
            largeIcon: asset(presentation.largeIcon),
            thumbnail: asset(presentation.thumbnail),
            image: asset(presentation.image),
            layout: layout,
            inboxLines: Array(inboxLines),
            actions: actions,
            groupKey: config.grouping?.key.flatMap { CampaignIdentifiers.isSafeID($0) ? $0 : nil },
            groupTag: config.grouping?.tag.flatMap { CampaignIdentifiers.isSafeID($0) ? $0 : nil },
            groupSummary: localiser.resolve(config.grouping?.summary).map { clamp($0, CampaignNotificationSpec.maxSubtitle) },
            groupAlertMode: config.grouping?.alertMode.flatMap { ["all", "children", "summary"].contains($0) ? $0 : nil },
            accessibilityLabel: localiser.resolve(accessibility?.label).map { clamp($0, 200) },
            contentDescription: localiser.resolve(accessibility?.contentDescription).map { clamp($0, 300) },
            actionDescriptions: (accessibility?.actionDescriptions ?? [:]).compactMapValues {
                localiser.resolve($0).map { clamp($0, CampaignNotificationSpec.maxActionLabel) }
            },
            fallbacks: fallbacks
        )
    }

    private static func emphasis(_ dto: CampaignEmphasisDto?) -> CampaignEmphasis {
        switch dto?.emphasis ?? "normal" {
        case "bold": return .bold
        case "italic": return .italic
        default: return .normal
        }
    }

    private static func textSize(_ dto: CampaignEmphasisDto?) -> CampaignTextSize {
        switch dto?.size ?? "medium" {
        case "small": return .small
        case "large": return .large
        default: return .medium
        }
    }

    private static func button(_ dto: CampaignActionDto, localiser: CampaignLocaliser,
                               mailboxAllowed: Bool) -> CampaignButton? {
        guard CampaignIdentifiers.isSafeID(dto.id) else { return nil }
        let label = clamp(localiser.resolve(dto.label)?.trimmingCharacters(in: .whitespacesAndNewlines) ?? "",
                          CampaignNotificationSpec.maxActionLabel)
        guard !label.isEmpty else { return nil }
        let action: CampaignAction?
        switch dto.action.kind {
        case "open_play_store":
            action = .openPlayStore(dto.action.packageName.flatMap {
                CampaignIdentifiers.isPlayPackage($0) ? $0 : nil
            })
        case "open_screen":
            action = dto.action.screen.flatMap { NotificationScreen(wire: $0) }.map { .openScreen($0) }
        case "open_url":
            action = dto.action.url.flatMap {
                NotificationDestinations.isApprovedAction($0) ? .openURL($0) : nil
            }
        case "open_mail":
            action = dto.action.messageId.flatMap {
                CampaignIdentifiers.isMailID($0) && mailboxAllowed ? .openMail($0) : nil
            }
        case "mail_action":
            action = dto.action.messageId.flatMap { id -> CampaignAction? in
                guard CampaignIdentifiers.isMailID(id), mailboxAllowed else { return nil }
                switch dto.action.operation ?? "" {
                case "archive": return .mailbox(.archive, id)
                case "read": return .mailbox(.read, id)
                default: return nil
                }
            }
        case "dismiss":
            action = .dismiss
        case "acknowledge":
            action = .acknowledge(dto.action.eventId.flatMap {
                CampaignIdentifiers.isSafeID($0) ? $0 : nil
            })
        default:
            action = nil
        }
        guard let action else { return nil }
        return CampaignButton(
            id: dto.id,
            label: label,
            icon: dto.icon.flatMap { CampaignBundledAssets.allowed.contains($0) ? $0 : nil },
            primary: dto.primary == true,
            authenticationRequired: dto.authenticationRequired == true,
            action: action
        )
    }

    /// Clamp by Unicode scalar so a long emoji is never cut into half a
    /// surrogate pair (the Android twin clamps by code point).
    static func clamp(_ value: String, _ max: Int) -> String {
        guard value.unicodeScalars.count > max else { return value }
        let end = value.unicodeScalars.index(value.unicodeScalars.startIndex, offsetBy: max)
        return String(value.unicodeScalars[..<end])
    }

    private static let colourTokens: Set<String> = [
        "auto", "brand", "accent", "primary", "secondary", "muted", "on_accent",
        "danger", "success", "warning", "surface",
    ]

    private static let notificationTypes: Set<String> = [
        "mail", "app_update", "product_announcement", "security_alert", "maintenance",
        "feature_intro", "service_announcement", "rich_media", "campaign",
    ]

    // ── strict shape: an unknown key is a newer contract, refused ──────────
    //
    // Swift's synthesised Decodable ignores unknown keys, which is exactly the
    // silent-drop this contract forbids. The raw JSON is walked first against
    // this shape, mirroring the backend's `.strict()` and Kotlin's
    // `ignoreUnknownKeys = false`; the typed decode follows only if it passes.

    private indirect enum Shape {
        case object([String: Shape])
        case array(Shape)
        /// A string, or the {key, fallback} localisation object.
        case text
        case any
    }

    private struct ShapeError: Error {
        let path: String
        let message: String
    }

    private static func validate(_ value: Any, as shape: Shape, path: String) throws {
        if value is NSNull { return }
        switch shape {
        case .any:
            return
        case .text:
            if value is String { return }
            guard let object = value as? [String: Any] else {
                throw ShapeError(path: path, message: "expected text")
            }
            if let unknown = object.keys.first(where: { !["key", "fallback"].contains($0) }) {
                throw ShapeError(path: "\(path).\(unknown)", message: "unknown field")
            }
        case let .array(element):
            guard let array = value as? [Any] else {
                throw ShapeError(path: path, message: "expected array")
            }
            for (index, item) in array.enumerated() {
                try validate(item, as: element, path: "\(path)[\(index)]")
            }
        case let .object(fields):
            guard let object = value as? [String: Any] else {
                throw ShapeError(path: path, message: "expected object")
            }
            if let unknown = object.keys.first(where: { fields[$0] == nil }) {
                throw ShapeError(path: "\(path).\(unknown)", message: "unknown field")
            }
            for (key, child) in fields {
                if let item = object[key] { try validate(item, as: child, path: "\(path).\(key)") }
            }
        }
    }

    private static let emphasisShape: Shape = .object(["emphasis": .any, "size": .any])
    private static let assetShape: Shape = .object(["kind": .any, "name": .any, "url": .any])
    private static let layoutShape: Shape = .object([
        "style": .any, "collapsedLines": .any, "expandedLines": .any, "alignment": .any,
        "spacing": .any, "headsUp": .any, "showTimestamp": .any,
    ])
    private static let presentationShape: Shape = .object([
        "title": .text, "subtitle": .text, "body": .text,
        "titleStyle": emphasisShape, "bodyStyle": emphasisShape,
        "textColor": .any, "accentColor": .any, "backgroundColor": .any,
        "icon": assetShape, "largeIcon": assetShape, "thumbnail": assetShape, "image": assetShape,
        "layout": layoutShape, "inboxLines": .array(.text),
    ])
    private static let actionShape: Shape = .object([
        "id": .any, "label": .text, "icon": .any, "primary": .any, "authenticationRequired": .any,
        "action": .object([
            "kind": .any, "package": .any, "screen": .any, "url": .any,
            "messageId": .any, "operation": .any, "eventId": .any,
        ]),
    ])
    private static let groupingShape: Shape = .object([
        "key": .any, "tag": .any, "summary": .text, "alertMode": .any,
    ])
    private static let scheduleShape: Shape = .object(["sendAt": .any, "expiresAt": .any, "replaceKey": .any])
    private static let localisationShape: Shape = .object(["default": .any, "strings": .any])
    private static let accessibilityShape: Shape = .object([
        "label": .text, "contentDescription": .text, "actionDescriptions": .any,
    ])
    private static let configShape: Shape = .object([
        "version": .any, "type": .any, "authority": .any, "priority": .any, "category": .any,
        "presentation": presentationShape, "actions": .array(actionShape),
        "grouping": groupingShape, "schedule": scheduleShape,
        "localisation": localisationShape, "accessibility": accessibilityShape,
    ])
    private static let envelopeShape: Shape = .object([
        "v": .any, "id": .any, "iat": .any, "exp": .any, "replaceKey": .any, "config": configShape,
    ])
}

/// One text field: a literal, or a key into the campaign's own localisation
/// map. Resolution is exact locale, then base language, then the config's
/// default, then the field's fallback - identical to the backend's
/// `resolveText` so the admin preview and the phone never disagree.
private struct CampaignLocaliser {
    let locale: String
    let localisation: CampaignLocalisation?

    func resolve(_ text: CampaignLocalizedText?) -> String? {
        guard let text else { return nil }
        if let literal = text.literal { return literal }
        guard let key = text.key, let strings = localisation?.strings else { return text.fallback }
        let normalised = locale.replacingOccurrences(of: "_", with: "-")
        let candidates = [normalised, base(normalised), localisation?.defaultLocale ?? "en"]
        for candidate in candidates {
            if let hit = strings[candidate]?[key] { return hit }
            if let hit = strings[base(candidate)]?[key] { return hit }
        }
        return text.fallback
    }

    private func base(_ tag: String) -> String {
        String(tag.split(separator: "-").first ?? Substring(tag))
    }
}

// ── the validated action a notification carries ────────────────────────────

/// The minimum one button needs to survive the trip through `userInfo` and be
/// executed when the person taps it. It is a closed enum's name plus the
/// already-allowlisted target - never a URL scheme, class or arbitrary key.
/// `validatedAction()` repeats every check the parser made, because a
/// notification's userInfo is input from a process boundary.
struct CampaignActionDescriptor: Equatable {
    var kind: String
    var url: String? = nil
    var screen: String? = nil
    var messageId: String? = nil
    var operation: String? = nil
    var eventId: String? = nil
    var packageName: String? = nil

    init(button: CampaignButton) {
        switch button.action {
        case let .openPlayStore(name):
            kind = "open_play_store"; packageName = name
        case let .openScreen(value):
            kind = "open_screen"; screen = value.rawValue
        case let .openURL(value):
            kind = "open_url"; url = value
        case let .openMail(value):
            kind = "open_mail"; messageId = value
        case let .mailbox(value, id):
            kind = "mail_action"; operation = value.rawValue; messageId = id
        case let .acknowledge(value):
            kind = "acknowledge"; eventId = value
        case .dismiss:
            kind = "dismiss"
        }
    }

    init?(userInfo: [AnyHashable: Any]) {
        var converted: [String: Any] = [:]
        for (key, value) in userInfo {
            guard let name = key as? String else { return nil }
            converted[name] = value
        }
        self.init(dictionary: converted)
    }

    init?(dictionary: [String: Any]) {
        guard let kind = dictionary["kind"] as? String else { return nil }
        func string(_ key: String) -> String? {
            guard let raw = dictionary[key] else { return nil }
            return raw as? String
        }
        self.kind = kind
        url = string("url")
        screen = string("screen")
        messageId = string("messageId")
        operation = string("operation")
        eventId = string("eventId")
        packageName = string("packageName")
        // A present-but-not-a-string field is malformed, not absent.
        let allowed: Set<String> = ["kind", "url", "screen", "messageId", "operation", "eventId", "packageName"]
        for (name, value) in dictionary {
            guard allowed.contains(name) else { return nil }
            if value is NSNull { continue }
            guard value is String else { return nil }
        }
    }

    var dictionary: [String: String] {
        var result = ["kind": kind]
        if let url { result["url"] = url }
        if let screen { result["screen"] = screen }
        if let messageId { result["messageId"] = messageId }
        if let operation { result["operation"] = operation }
        if let eventId { result["eventId"] = eventId }
        if let packageName { result["packageName"] = packageName }
        return result
    }

    /// Names the action set for the category identifier. Two campaigns with
    /// the same buttons share a category; labels are not in it because a
    /// category's action titles come from the first registration.
    var stableKey: String {
        [kind, url, screen, messageId, operation, eventId, packageName]
            .compactMap { $0 }.joined(separator: ",")
    }

    /// The action as the handler may execute it, or nil when anything failed
    /// to re-validate.
    func validatedAction() -> CampaignAction? {
        switch kind {
        case "open_url":
            guard let url, NotificationDestinations.isApprovedAction(url) else { return nil }
            return .openURL(url)
        case "open_play_store":
            return .openPlayStore(packageName.flatMap {
                CampaignIdentifiers.isPlayPackage($0) ? $0 : nil
            })
        case "open_screen":
            // Same default as Android's receiver: a named screen that no
            // longer parses is not a place, so the inbox is.
            return .openScreen(screen.flatMap { NotificationScreen(wire: $0) } ?? .inbox)
        case "open_mail":
            guard let messageId, CampaignIdentifiers.isMailID(messageId) else { return nil }
            return .openMail(messageId)
        case "mail_action":
            guard let messageId, CampaignIdentifiers.isMailID(messageId),
                  let operation, let value = MailboxOperation(rawValue: operation) else { return nil }
            return .mailbox(value, messageId)
        case "acknowledge":
            return .acknowledge(eventId.flatMap {
                CampaignIdentifiers.isSafeID($0) ? $0 : nil
            })
        case "dismiss":
            return .dismiss
        default:
            return nil
        }
    }
}

/// What this build can render, reported to the server at push registration so
/// a campaign can target devices that understand it (`push_devices.
/// notification_caps`, migration 0062). Names are the Android renderer's stable
/// vocabulary; iOS lists only what it actually renders, never a name for a
/// layout it does not draw.
enum CampaignNotificationCapabilities {
    static let schemaV1 = "schema.v1"
    static let actions = "actions"
    static let localisation = "localisation"
    static let signatureECDSA = "signature.ecdsa_p256"

    static let all = [schemaV1, actions, localisation, signatureECDSA]
}
