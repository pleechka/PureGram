import Foundation
import Postbox
import TelegramCore
import PGCore

/// «Отправлять без звука» (AyuGram's «send without sound»): never, while the ghost mode is on, always.
public enum PGSilentSendingMode: String {
    case never
    case ghostMode
    case always
}

public enum PGSilentSending {
    public static func applies(account: PGAccountID) -> Bool {
        switch PGSilentSendingMode(rawValue: PGMessagesSettings.silentSending.value) ?? .never {
        case .never:
            return false
        case .ghostMode:
            return PGGhostPolicy.isEnabled(account)
        case .always:
            return true
        }
    }

    /// The message with Telegram's own «send without sound» mark; one the user already marked stays.
    public static func muted(_ message: EnqueueMessage) -> EnqueueMessage {
        return message.withUpdatedAttributes { attributes in
            if attributes.contains(where: { $0 is NotificationInfoMessageAttribute }) {
                return attributes
            }
            return attributes + [NotificationInfoMessageAttribute(flags: .muted)]
        }
    }
}
