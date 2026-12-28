import Foundation
import Postbox
import TelegramCore
import PGCore

/// SG-H1: pushes about pinned messages and about mentions / replies — «как обычно / без звука /
/// не присылать», with per-chat exceptions (written by PGNotificationExceptionsScreen in
/// PGMessages).
///
/// Runs in the notification service extension: settings are App Group / account scoped with
/// `.extensions`. `PGMessagesShared.register()` applies it on `PGNotificationServiceHooks.content`
/// (`PGNotificationContext.isPinnedMessage` / `.isMentionOrReply`, `PGNotificationContent.isSilent`).
public enum PGNotificationFilter {
    public enum Kind {
        case pinnedMessage
        case mentionOrReply
    }

    /// The mode for this push: the chat's exception first, then the global choice.
    public static func mode(kind: Kind, accountId: AccountRecordId?, peerId: PeerId?) -> PGNotificationDeliveryMode {
        let globalValue: String
        let exceptions: [String: String]
        switch kind {
        case .pinnedMessage:
            globalValue = PGMessagesSettings.pinnedNotifications.value
            exceptions = accountId.flatMap { PGMessagesSettings.pinnedNotificationExceptions.value(for: $0.pg) } ?? [:]
        case .mentionOrReply:
            globalValue = PGMessagesSettings.mentionNotifications.value
            exceptions = accountId.flatMap { PGMessagesSettings.mentionNotificationExceptions.value(for: $0.pg) } ?? [:]
        }
        if let peerId, let value = exceptions[peerId.pgKey.stringValue], let mode = PGNotificationDeliveryMode(rawValue: value) {
            return mode
        }
        return PGNotificationDeliveryMode(rawValue: globalValue) ?? .standard
    }

    /// What to do with a push of the given kinds: `nil` = deliver unchanged.
    public static func decision(isPinnedMessage: Bool, isMentionOrReply: Bool, accountId: AccountRecordId?, peerId: PeerId?) -> PGNotificationDeliveryMode? {
        var result: PGNotificationDeliveryMode?
        if isPinnedMessage {
            result = PGNotificationFilter.mode(kind: .pinnedMessage, accountId: accountId, peerId: peerId)
        }
        if isMentionOrReply {
            let mode = PGNotificationFilter.mode(kind: .mentionOrReply, accountId: accountId, peerId: peerId)
            result = PGNotificationFilter.stricter(result, mode)
        }
        if result == .standard {
            return nil
        }
        return result
    }

    /// The same decision for the banner the app shows itself while it is open (no push involved):
    /// a «pinned» service message, a mention or a reply to the account (the message carries a
    /// personal-mention mark, the in-app counterpart of the push's `mention`).
    public static func inAppDecision(message: Message, accountId: AccountRecordId) -> PGNotificationDeliveryMode? {
        var isPinnedMessage = false
        for media in message.media {
            if let action = media as? TelegramMediaAction, case .pinnedMessageUpdated = action.action {
                isPinnedMessage = true
            }
        }
        let isMentionOrReply = message.attributes.contains(where: { $0 is ConsumablePersonalMentionMessageAttribute })
        if !isPinnedMessage && !isMentionOrReply {
            return nil
        }
        return PGNotificationFilter.decision(isPinnedMessage: isPinnedMessage, isMentionOrReply: isMentionOrReply, accountId: accountId, peerId: message.id.peerId)
    }

    private static func stricter(_ lhs: PGNotificationDeliveryMode?, _ rhs: PGNotificationDeliveryMode) -> PGNotificationDeliveryMode {
        guard let lhs else {
            return rhs
        }
        func rank(_ mode: PGNotificationDeliveryMode) -> Int {
            switch mode {
            case .standard:
                return 0
            case .silent:
                return 1
            case .disabled:
                return 2
            }
        }
        return rank(lhs) >= rank(rhs) ? lhs : rhs
    }
}
