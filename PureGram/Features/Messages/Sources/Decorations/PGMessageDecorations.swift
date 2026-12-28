import Foundation
import UIKit
import Postbox
import TelegramCore
import AccountContext
import PGCore
import PGHooks
import PGFeaturesShared

/// Per-message decisions of this zone, computed once per message version by the shared decoration
/// cache (PGMessageDecorationHooks) and read by every cell type: revealed spoilers, keyword-filter
/// dimming, the mark on kept view-once media, hidden «via @bot» on own messages, the mark on
/// messages written in the local creator mode.
enum PGMessageDecorations {
    static let keptMediaMark = "🔥 "
    static let localOnlyMark = "📍 "
    static let filteredAlpha: CGFloat = 0.3

    static func register() {
        PGMessageDecorationHooks.decorations.register({ decoration, context in
            PGMessageDecorations.decorate(&decoration, context: context)
        }, order: 300)
    }

    static func decorate(_ decoration: inout PGMessageDecoration, context: PGMessageDecorationContext) {
        let message = context.message
        let accountPeerId = context.context.account.peerId
        let isIncoming = message.effectivelyIncoming(accountPeerId)

        if PGMessagesSettings.revealSpoilers.value {
            decoration.revealsSpoilers = true
        }
        if isIncoming && PGMessagesSettings.keywordFilter.value && PGKeywordMatcher.shared.matches(message.text) {
            decoration.alpha = min(decoration.alpha, PGMessageDecorations.filteredAlpha)
        }
        if isIncoming && message.pgRawContainsSecretMedia { // raw: the media itself is drawn as ordinary
            decoration.statusPrefix = (decoration.statusPrefix ?? "") + PGMessageDecorations.keptMediaMark
        }
        if !isIncoming && PGMessagesSettings.sendWithoutViaBot.value {
            decoration.hidesViaBot = true
        }
        if message.id.namespace == Namespaces.Message.Local && PGMessagesPolicy.isLocalCreatorMode(accountId: context.context.account.id, peerId: message.id.peerId) {
            decoration.statusPrefix = (decoration.statusPrefix ?? "") + PGMessageDecorations.localOnlyMark
        }
    }
}
