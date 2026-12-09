import Foundation
import UserNotifications

/// The notification service extension's campaign path.
///
/// APNs always draws an alert for the iOS campaign push (the backend notes it
/// has no data-only switch), so when the push is mutable this extension is the
/// only place the server's preview can be replaced with the signed config's
/// real title, body and actions. It verifies first, registers the action
/// category, drops an expired or already-delivered campaign, and replaces the
/// previous banner with the same tag.
///
/// When the push is not mutable the extension never runs; the app delegate's
/// `CampaignNotifications.receive` handles the payload on presentation or tap.
enum CampaignPushRenderer {
    static func render(request: UNNotificationRequest,
                       contentHandler: @escaping (UNNotificationContent) -> Void) {
        let original = request.content
        Task {
            let rendered = await content(for: request)
            contentHandler(rendered ?? original)
        }
    }

    static func content(for request: UNNotificationRequest) async -> UNMutableNotificationContent? {
        guard let payload = CampaignPayloadReader.read(request.content.userInfo).payload else { return nil }
        let center = UNUserNotificationCenter.current()
        await CampaignNotificationContent.registerCategories(for: payload)
        let delivered: [UNNotification] = await withCheckedContinuation { continuation in
            center.getDeliveredNotifications { continuation.resume(returning: $0) }
        }
        // Dedup by campaign id: a redelivery is not a second announcement.
        if delivered.contains(where: {
            ($0.request.content.userInfo[CampaignNotificationContent.userInfoCampaign] as? String) == payload.id
        }) { return nil }
        // Replace by tag: the earlier banner with this tag goes before the new
        // one is handed back (a delivered notification cannot be edited).
        let replaced = delivered.filter {
            $0.request.content.threadIdentifier == payload.notificationTag
                || ($0.request.content.userInfo[CampaignNotificationContent.userInfoTag] as? String)
                    == payload.notificationTag
        }
        if !replaced.isEmpty {
            center.removeDeliveredNotifications(withIdentifiers: replaced.map { $0.request.identifier })
        }
        return CampaignNotificationContent.content(for: payload)
    }
}
