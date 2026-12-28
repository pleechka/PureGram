import Foundation
import TelegramCore
import PGCore

/// The part of PGMessages that the extensions (notification service, share) also link: settings with
/// `.extensions`, NSE handlers, attribute declarations. Owner: W2-3.
public enum PGMessagesShared {
    /// Called from `PGFeaturesShared.registerForApp()` and `.registerForExtension()`; check
    /// `PGCore.environment?.process` for what only one of them needs.
    public static func register() {
        PGMessagesSettings.declare()
        // The verbatim marker can reach Postbox on paths that skip the outgoing transformer: every
        // process that opens an account must be able to decode it.
        PGMessageAttributeHooks.declareEncodables.register({
            pgDeclareMessagesEncodables()
        })
        // SG-H1 (pinned / mention pushes): the decision is `PGNotificationFilter.decision`.
        PGNotificationServiceHooks.content.register({ content, context in
            guard let mode = PGNotificationFilter.decision(isPinnedMessage: context.isPinnedMessage, isMentionOrReply: context.isMentionOrReply, accountId: context.accountId, peerId: context.peerId) else {
                return
            }
            switch mode {
            case .disabled:
                content.isHidden = true
            case .silent:
                content.isSilent = true
            case .standard:
                break
            }
        })
    }
}
