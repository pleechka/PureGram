// Compiled into NotificationServiceExtensionLib (filegroup
// //PureGram/PGHooks:NotificationServiceHookSources). Launch of PureGram in the notification
// service extension and the content point applied to what is handed to the system.

import Foundation
import UserNotifications
import Postbox
import TelegramCore
import PGCore
import PGFeaturesShared

private var pgNotificationServiceStarted = false
private let pgNotificationServiceLock = NSLock()

/// PURE hook target: at the start of every push, before `initializeAccountManagement()` (feature
/// attribute declarations) and before any account is opened. The first call starts PureGram in the
/// process; iOS keeps the process alive and reuses it for the next pushes, so every later call reads
/// the settings files again (chat protection, notification modes, «Удалённые» changed in the app).
func pgNotificationServiceDidStart(appGroupPath: String) {
    pgNotificationServiceLock.lock()
    defer {
        pgNotificationServiceLock.unlock()
    }
    if pgNotificationServiceStarted {
        PGCore.reloadSettings()
        return
    }
    pgNotificationServiceStarted = true
    PGCore.bootstrap(PGCoreEnvironment(appGroupPath: appGroupPath, process: .notificationService))
    // Handlers register on the main thread (PGHookPoint contract); the extension calls this
    // from its handler queue, before anything reads the points.
    if Thread.isMainThread {
        PGFeaturesShared.registerForExtension()
    } else {
        DispatchQueue.main.sync {
            PGFeaturesShared.registerForExtension()
        }
    }
    PGHookRegistry.freeze()
}

// Marks the extension puts into the content's userInfo while it builds it, read back (and
// removed) when the final content is handed to the system. Only set while the point has handlers.
private let pgPinnedMessageKey = "pg.pinnedMessage"
private let pgMentionOrReplyKey = "pg.mentionOrReply"

/// PURE hook target: the payload of a message push (`mention`, `loc-key`), right after the
/// content is created.
func pgMarkNotificationContent(_ userInfo: inout [AnyHashable: Any], payload: [String: Any]) {
    if PGNotificationServiceHooks.content.isEmpty {
        return
    }
    if let mention = payload["mention"] as? String, mention == "1" {
        userInfo[pgMentionOrReplyKey] = true
    }
    if let locKey = payload["loc-key"] as? String, locKey.hasPrefix("PINNED_") {
        userInfo[pgPinnedMessageKey] = true
    }
}

/// PURE hook target: the message fetched for the push is a «pinned» service message.
func pgMarkNotificationContent(_ userInfo: inout [AnyHashable: Any], media: Media?) {
    if PGNotificationServiceHooks.content.isEmpty {
        return
    }
    if let action = media as? TelegramMediaAction, case .pinnedMessageUpdated = action.action {
        userInfo[pgPinnedMessageKey] = true
    }
}

/// What the content point decides about a push before upstream builds the final content.
enum PGNotificationPreparation {
    case unchanged
    /// Deliver nothing (no content is generated, no Siri intent is donated).
    case hidden
    /// Show this text instead of the message: no custom emoji (`attributedBody`), no attachments and
    /// no donated Siri intent, which would all carry the real text.
    case hiddenBody(String)
}

/// PURE hook target: called with upstream's content fields BEFORE `generate()`, which writes the
/// text into `attributedBody` (custom emoji, iOS 18+) and donates an `INSendMessageIntent` with it.
/// `pgNotificationContent` still runs on the generated content (titles, sound, marks).
func pgNotificationPreparation(title: String?, subtitle: String?, body: String?, userInfo: [AnyHashable: Any]) -> PGNotificationPreparation {
    if PGNotificationServiceHooks.content.isEmpty {
        return .unchanged
    }
    let original = PGNotificationContent(title: title ?? "", subtitle: subtitle ?? "", body: body ?? "", threadIdentifier: "", categoryIdentifier: "", isHidden: false, isSilent: false)
    let updated = PGNotificationServiceHooks.transform(original, context: pgNotificationContext(userInfo))
    if updated.isHidden {
        return .hidden
    }
    if updated.hidesAttachments || updated.body != original.body {
        return .hiddenBody(updated.body)
    }
    return .unchanged
}

private func pgNotificationContext(_ userInfo: [AnyHashable: Any]) -> PGNotificationContext {
    var accountId: AccountRecordId?
    if let value = userInfo["accountId"] as? String, let rawValue = Int64(value) {
        accountId = AccountRecordId(rawValue: rawValue)
    }
    var peerId: PeerId?
    if let value = userInfo["peerId"] as? String, let rawValue = Int64(value) {
        peerId = PeerId(rawValue)
    }
    var messageId: MessageId?
    if let peerId, let value = userInfo["msg_id"] as? String, let rawValue = Int32(value) {
        messageId = MessageId(peerId: peerId, namespace: Namespaces.Message.Cloud, id: rawValue)
    }
    let isPinnedMessage = (userInfo[pgPinnedMessageKey] as? Bool) ?? false
    let isMentionOrReply = (userInfo[pgMentionOrReplyKey] as? Bool) ?? false
    return PGNotificationContext(accountId: accountId, peerId: peerId, messageId: messageId, isPinnedMessage: isPinnedMessage, isMentionOrReply: isMentionOrReply)
}

/// PURE hook target: the content handed to `contentHandler` (PGNotificationServiceHooks.content).
func pgNotificationContent(_ content: UNNotificationContent) -> UNNotificationContent {
    if PGNotificationServiceHooks.content.isEmpty {
        return content
    }
    let userInfo = content.userInfo
    let hasMarks = userInfo[pgPinnedMessageKey] != nil || userInfo[pgMentionOrReplyKey] != nil
    let original = PGNotificationContent(title: content.title, subtitle: content.subtitle, body: content.body, threadIdentifier: content.threadIdentifier, categoryIdentifier: content.categoryIdentifier, isHidden: false, isSilent: false)
    let updated = PGNotificationServiceHooks.transform(original, context: pgNotificationContext(userInfo))
    if updated == original && !hasMarks {
        return content
    }
    if updated.isHidden {
        return UNNotificationContent()
    }
    guard let mutable = content.mutableCopy() as? UNMutableNotificationContent else {
        return content
    }
    if hasMarks {
        var cleanUserInfo = userInfo
        cleanUserInfo.removeValue(forKey: pgPinnedMessageKey)
        cleanUserInfo.removeValue(forKey: pgMentionOrReplyKey)
        mutable.userInfo = cleanUserInfo
    }
    mutable.title = updated.title
    mutable.subtitle = updated.subtitle
    mutable.body = updated.body
    mutable.threadIdentifier = updated.threadIdentifier
    mutable.categoryIdentifier = updated.categoryIdentifier
    if updated.isSilent {
        mutable.sound = nil
    }
    if updated.hidesAttachments {
        mutable.attachments = []
    }
    return mutable
}

/// PURE hook target: every content the extension hands to the system, after the content point.
/// An empty one (upstream's way to drop a push, or hidden by the content point) goes as a passive
/// placeholder that is removed once delivered: without the filtering entitlement iOS would show the
/// server's own push instead (PGEmptyNotifications). Placeholders left by earlier pushes go first.
func pgDeliverNotificationContent(_ content: UNNotificationContent, requestIdentifier: String, to contentHandler: (UNNotificationContent) -> Void) {
    PGEmptyNotifications.removeDelivered()
    if PGEmptyNotifications.isEmpty(content) {
        contentHandler(PGEmptyNotifications.placeholder(badge: content.badge))
        PGEmptyNotifications.removeDelivered(waitingFor: requestIdentifier)
    } else {
        contentHandler(content)
    }
}
