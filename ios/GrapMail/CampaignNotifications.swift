import Foundation
import UIKit
import UserNotifications

/// The iOS half of the server-driven notification campaigns: verify, parse,
/// render, deduplicate, and execute the one action a response names.
///
/// ── THE PATH ───────────────────────────────────────────────────────────────
/// An APNs campaign carries `type=grapmail.notification`, `v`, `payload`
/// (base64url of the signed envelope), `sig` and `kid` beside the server's
/// preview alert. `AppDelegate` hands it here from `willPresent`,
/// `didReceiveRemoteNotification` and `didReceive response`; the notification
/// service extension renders it when APNs marks the push mutable. The
/// signature is checked first, the envelope parsed second, and only then is a
/// category or a destination built - the config never names a class, a URL
/// scheme or an action string.
///
/// ── WHAT THIS FILE OWNS ────────────────────────────────────────────────────
/// Everything that needs the app process: the seen list (dedup by campaign id),
/// posting the rendered local notification (replace by tag), and turning a
/// response into an allowed destination through the existing API client.
///
/// ── PRIVACY ───────────────────────────────────────────────────────────────
/// A campaign is GrapMail's own announcement, not mail, and this file never
/// copies a message's contents into one. Lock-screen visibility is the
/// platform's: iOS applies the person's Show Previews setting to every alert
/// this app posts, and the notification's title/body are what the signed config
/// asked for. `security_alert` notices deliberately carry no event data in
/// their visible text - the event id stays in userInfo and is re-validated
/// before the acknowledgement call.
@MainActor
enum CampaignNotifications {
    static let payloadType = CampaignPayloadReader.payloadType

    /// Whether this APNs payload is an official campaign at all. The value is
    /// the backend's own discriminator (`buildCampaignPush`), not a guess.
    static func isCampaign(_ userInfo: [AnyHashable: Any]) -> Bool {
        (userInfo["type"] as? String) == payloadType
    }

    /// Verify, parse and handle one APNs campaign payload.
    ///
    /// `alertAlreadyPresented` is true when APNs has already drawn the server's
    /// preview alert (the normal background case): the campaign is recorded and
    /// its actions registered, but no second banner is posted. In the
    /// foreground the server alert is suppressed by `willPresent`, so this
    /// posts the rendered copy instead.
    ///
    /// Returns true when the payload was a campaign this build accepted.
    @discardableResult
    static func receive(_ userInfo: [AnyHashable: Any], alertAlreadyPresented: Bool) async -> Bool {
        guard let payload = CampaignPayloadReader.read(userInfo).payload else { return false }
        guard !CampaignSeenStore.contains(payload.id) else { return false }

        await CampaignNotificationContent.registerCategories(for: payload)
        if alertAlreadyPresented {
            // The system drew the alert; record it so a redelivery is quiet.
            CampaignSeenStore.mark(payload.id)
            return true
        }
        guard await post(payload) else { return false }
        CampaignSeenStore.mark(payload.id)
        return true
    }

    /// Post the rendered copy. The identifier is the campaign's tag, so a
    /// replacement campaign replaces the earlier banner instead of stacking;
    /// the permission and the per-account mute are the same checks the mail
    /// poll makes before it announces anything.
    private static func post(_ payload: CampaignPayload) async -> Bool {
        let center = UNUserNotificationCenter.current()
        let settings = await center.notificationSettings()
        guard settings.authorizationStatus == .authorized || settings.authorizationStatus == .provisional else {
            return false
        }
        if let address = SessionStore.address, AccountPushPrefs.read(mailbox: address)?.muted == true {
            return false
        }
        let content = CampaignNotificationContent.content(for: payload)
        do {
            try await center.add(UNNotificationRequest(
                identifier: payload.notificationTag, content: content, trigger: nil))
            return true
        } catch {
            return false
        }
    }

    /// A response from a campaign notification - a button, the banner itself,
    /// or the swipe-away dismiss. The destinations are rebuilt here from the
    /// re-validated descriptor; nothing in userInfo is trusted as a target.
    static func handle(response: UNNotificationResponse, completion: @escaping () -> Void) {
        let request = response.notification.request
        let info = request.content.userInfo
        guard CampaignNotificationContent.isCampaignCategory(request.content.categoryIdentifier)
                || info[CampaignNotificationContent.userInfoCampaign] != nil else {
            completion()
            return
        }
        guard let campaignId = info[CampaignNotificationContent.userInfoCampaign] as? String,
              CampaignIdentifiers.isSafeID(campaignId) else {
            completion()
            return
        }
        let tag = (info[CampaignNotificationContent.userInfoTag] as? String).flatMap {
            CampaignIdentifiers.isSafeID($0) ? $0 : nil
        } ?? campaignId
        let center = UNUserNotificationCenter.current()

        if response.actionIdentifier == UNNotificationDismissActionIdentifier {
            removeDelivered(tag: tag, also: request.identifier, center: center)
            receipt(campaignId, "dismissed")
            completion()
            return
        }

        let rawDescriptors = descriptorDictionaries(info[CampaignNotificationContent.userInfoActions])
        let index: Int? = response.actionIdentifier == UNNotificationDefaultActionIdentifier
            ? info[CampaignNotificationContent.userInfoDefaultAction] as? Int
            : CampaignNotificationContent.actionIndex(from: response.actionIdentifier)
        guard let index, index >= 0, index < rawDescriptors.count,
              let descriptor = CampaignActionDescriptor(userInfo: rawDescriptors[index]),
              let action = descriptor.validatedAction() else {
            // A campaign tap with no executable button opens the inbox, as the
            // Android content intent falls back to.
            ShortcutRouter.shared.pendingScreen = .inbox
            completion()
            return
        }

        switch action {
        case let .openURL(raw):
            guard let url = URL(string: raw), UIApplication.shared.canOpenURL(url) else {
                completion()
                return
            }
            UIApplication.shared.open(url)
            receipt(campaignId, "opened")
            completion()
        case let .openPlayStore(package):
            // The https listing, exactly the destination the campaign
            // documents. On a phone without Play it is the browser page.
            let name = package ?? Bundle.main.bundleIdentifier ?? "com.grapsee.grapmail"
            if let url = URL(string: "https://play.google.com/store/apps/details?id=\(name)") {
                UIApplication.shared.open(url)
            }
            receipt(campaignId, "opened")
            completion()
        case let .openScreen(screen):
            ShortcutRouter.shared.pendingScreen = screen
            receipt(campaignId, "opened")
            completion()
        case let .openMail(messageId):
            if let account = SessionStore.address {
                ShortcutRouter.shared.pendingMail = .init(
                    messageId: messageId, threadId: nil, account: account, reply: false, more: false)
            } else {
                ShortcutRouter.shared.pendingScreen = .inbox
            }
            receipt(campaignId, "opened")
            completion()
        case let .mailbox(operation, messageId):
            Task {
                defer { completion() }
                guard let address = SessionStore.address,
                      let token = await ApiClient.pushBearer(for: address) else { return }
                let generation = SessionStore.generation
                let kind: MailAction = operation == .archive ? .archive : .read
                guard (try? await ApiClient.mailAction(token: token, id: messageId, action: kind)) != nil else {
                    return
                }
                removeDelivered(tag: tag, also: request.identifier, center: center)
                guard address.caseInsensitiveCompare(SessionStore.address ?? "") == .orderedSame,
                      generation == SessionStore.generation else { return }
                await MailStore.shared.invalidate(.inbox, generation: generation)
                if kind == .read {
                    await MailStore.shared.patchFlags(id: messageId, read: true, generation: generation)
                } else {
                    await MailStore.shared.invalidate(.archive, generation: generation)
                }
                await postReceipt(campaignId, "opened")
            }
        case let .acknowledge(eventId):
            removeDelivered(tag: tag, also: request.identifier, center: center)
            guard let eventId else {
                receipt(campaignId, "acknowledged")
                completion()
                return
            }
            Task {
                defer { completion() }
                guard let address = SessionStore.address,
                      let token = await ApiClient.pushBearer(for: address) else { return }
                _ = try? await ApiClient.acknowledgeSecurityEvent(token: token, id: eventId)
                await postReceipt(campaignId, "acknowledged")
            }
        case .dismiss:
            removeDelivered(tag: tag, also: request.identifier, center: center)
            receipt(campaignId, "dismissed")
            completion()
        }
    }

    /// Remove every delivered copy of this campaign tag (the APNs banner and
    /// any rendered replacement share it), plus the request being answered.
    private static func removeDelivered(tag: String, also identifier: String, center: UNUserNotificationCenter) {
        center.getDeliveredNotifications { delivered in
            var ids = delivered.filter {
                ($0.request.content.userInfo[CampaignNotificationContent.userInfoTag] as? String) == tag
            }.map { $0.request.identifier }
            if !ids.contains(identifier) { ids.append(identifier) }
            center.removeDeliveredNotifications(withIdentifiers: ids)
        }
    }

    private static func descriptorDictionaries(_ raw: Any?) -> [[AnyHashable: Any]] {
        guard let list = raw as? [Any] else { return [] }
        return list.compactMap { item in
            if let dictionary = item as? [AnyHashable: Any] { return dictionary }
            if let dictionary = item as? [String: Any] {
                return Dictionary(uniqueKeysWithValues: dictionary.map { (AnyHashable($0.key), $0.value) })
            }
            return nil
        }
    }

    private static func receipt(_ campaignId: String, _ event: String) {
        Task { await postReceipt(campaignId, event) }
    }

    /// The delivery row's opened/dismissed/acknowledged timestamp. Best effort:
    /// a signed-out action has no receipt, which is honest, and no screen
    /// reports a write that did not happen.
    private static func postReceipt(_ campaignId: String, _ event: String) async {
        guard ["opened", "dismissed", "acknowledged"].contains(event),
              let address = SessionStore.address,
              let token = await ApiClient.pushBearer(for: address) else { return }
        await ApiClient.notificationReceipt(token: token, campaignId: campaignId, event: event)
    }
}

/// The bounded seen list that makes a redelivered campaign quiet. One string in
/// UserDefaults, newest last, the last 100 ids - the same shape and cap as
/// Android's `grapmail-campaign-notifications` preference.
enum CampaignSeenStore {
    private static let key = "grapmail.campaign.seen"
    private static let max = 100

    static func contains(_ id: String) -> Bool {
        ids().contains(id)
    }

    static func mark(_ id: String) {
        let kept = ids().filter { $0 != id }
        UserDefaults.standard.set((kept + [id]).suffix(max).joined(separator: " "), forKey: key)
    }

    private static func ids() -> [String] {
        (UserDefaults.standard.string(forKey: key) ?? "")
            .split(separator: " ").map(String.init).filter { !$0.isEmpty }
    }
}
