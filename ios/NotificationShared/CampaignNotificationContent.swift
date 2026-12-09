import Foundation
import UserNotifications

/// Turns a sanitised `CampaignPayload` into the content and the category the
/// system draws.
///
/// ── ONE CATEGORY PER ACTION SET ─────────────────────────────────────────────
/// `UNNotificationCategory` is the only way iOS shows buttons, and its actions
/// are fixed when it is registered. Each campaign's action set therefore gets a
/// stable identifier derived from the validated actions (not from the campaign
/// id), so two campaigns that offer the same buttons share one category and a
/// replacement does not orphan the registered actions. Registration merges
/// with whatever is already registered: `setNotificationCategories` replaces
/// the whole set, so calling it with only the new category would wipe the mail
/// and security actions.
///
/// ── WHAT A CONTENT PAYLOAD MAY CARRY ────────────────────────────────────────
/// Only the validated values in `userInfo`: the campaign id, its tag, and one
/// descriptor per action (a closed kind plus its already-allowlisted target).
/// The response handler re-validates all of it - a notification's userInfo
/// crossed a process boundary and is input, not trust. No URL, screen, message
/// id or package reaches `userInfo` without having passed the parser first.
enum CampaignNotificationContent {
    static let categoryPrefix = "grapmail.campaign."
    static let userInfoCampaign = "grapmail.campaign"
    static let userInfoTag = "grapmail.tag"
    static let userInfoActions = "grapmail.actions"
    static let userInfoDefaultAction = "grapmail.defaultAction"
    /// Stamped on the local copy the app posts after rendering, so the
    /// presentation delegate lets it through instead of rendering it again.
    static let userInfoRendered = "grapmail.rendered"

    static func isCampaignCategory(_ identifier: String) -> Bool {
        identifier.hasPrefix(categoryPrefix)
    }

    static func actionIdentifier(index: Int) -> String {
        "\(categoryPrefix)action.\(index)"
    }

    static func actionIndex(from identifier: String) -> Int? {
        guard identifier.hasPrefix("\(categoryPrefix)action.") else { return nil }
        return Int(identifier.dropFirst("\(categoryPrefix)action.".count))
    }

    static func categoryIdentifier(for payload: CampaignPayload) -> String {
        let identity = payload.actions.map { CampaignActionDescriptor(button: $0).stableKey }
            .joined(separator: "|")
        return categoryPrefix + fnv1a(identity)
    }

    /// One category with the campaign's buttons. `.customDismissAction` is what
    /// makes a swipe-away reach the delegate (Android's delete intent), so the
    /// dismissal receipt can be recorded.
    ///
    /// Every closed action kind is a plain `UNNotificationAction`: none of them
    /// carries free text. `UNTextInputNotificationAction` stays where it
    /// belongs - the mail reply category - rather than being invented here.
    static func category(for payload: CampaignPayload) -> UNNotificationCategory {
        let actions = payload.actions.enumerated().map { index, button in
            UNNotificationAction(
                identifier: actionIdentifier(index: index),
                title: button.label,
                options: button.authenticationRequired ? [.authenticationRequired] : []
            )
        }
        return UNNotificationCategory(
            identifier: categoryIdentifier(for: payload),
            actions: actions,
            intentIdentifiers: [],
            options: [.customDismissAction]
        )
    }

    /// Register this campaign's category beside the ones already registered.
    /// Called before scheduling, from the app and (best effort) the extension.
    static func registerCategories(for payload: CampaignPayload,
                                   center: UNUserNotificationCenter = .current()) async {
        let category = category(for: payload)
        let existing: Set<UNNotificationCategory> = await withCheckedContinuation { continuation in
            center.getNotificationCategories { continuation.resume(returning: $0) }
        }
        var merged = Set(existing.filter { $0.identifier != category.identifier })
        merged.insert(category)
        center.setNotificationCategories(merged)
    }

    /// The rendered content. Layout has no iOS equivalent style switch - the
    /// system draws the banner - so the payload's lines become the body in the
    /// same priority Android's fallbacks use: body, then inbox lines, then
    /// subtitle. An empty result is a title-only notice, never an empty one.
    static func content(for payload: CampaignPayload) -> UNMutableNotificationContent {
        let content = UNMutableNotificationContent()
        content.title = payload.title
        if let subtitle = payload.subtitle, !subtitle.isEmpty { content.subtitle = subtitle }
        if let body = visibleBody(for: payload) { content.body = body }
        content.threadIdentifier = payload.notificationTag
        content.categoryIdentifier = categoryIdentifier(for: payload)
        content.sound = (payload.priority == "low" || payload.priority == "min") ? nil : .default
        content.interruptionLevel = payload.isUrgent ? .active
            : ((payload.priority == "low" || payload.priority == "min") ? .passive : .active)
        var info: [String: Any] = [
            userInfoCampaign: payload.id,
            userInfoTag: payload.notificationTag,
            userInfoActions: payload.actions.map { CampaignActionDescriptor(button: $0).dictionary },
            userInfoRendered: "1",
        ]
        if let index = payload.defaultActionIndex { info[userInfoDefaultAction] = index }
        content.userInfo = info
        return content
    }

    static func visibleBody(for payload: CampaignPayload) -> String? {
        if let body = payload.body, !body.isEmpty { return body }
        if !payload.inboxLines.isEmpty { return payload.inboxLines.joined(separator: "\n") }
        if let subtitle = payload.subtitle, !subtitle.isEmpty { return subtitle }
        return nil
    }

    /// Stable 64-bit FNV-1a, hex. Not security-relevant: it names a category,
    /// and two different action sets colliding would merely share buttons.
    static func fnv1a(_ value: String) -> String {
        var hash: UInt64 = 0xcbf2_9ce4_8422_2325
        for byte in value.utf8 {
            hash ^= UInt64(byte)
            hash = hash &* 0x0000_0100_0000_01b3
        }
        return String(hash, radix: 16)
    }
}
