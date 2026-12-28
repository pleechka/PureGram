// The menu of a long press on a reaction under a message (who reacted, the emoji pack): features add
// their actions (OWN1108-B item 11: «Добавить в мой набор» of «Набор реакций»). One call site: the end of
// `ChatControllerImpl.openMessageReactionContextMenu` (ChatControllerOpenMessageReactionContextMenu.swift),
// through `pgAppendReactionMenuActions` (PGHooks/TelegramUI).

import Foundation
import TelegramCore
import AccountContext
import PGCore

public struct PGReactionMenuAction {
    public let title: String
    /// Bundle image of the icon ("Chat/Context Menu/…").
    public let iconName: String
    /// Runs after the menu is dismissed.
    public let perform: () -> Void

    public init(title: String, iconName: String, perform: @escaping () -> Void) {
        self.title = title
        self.iconName = iconName
        self.perform = perform
    }
}

public enum PGReactionMenuHooks {
    /// Providers (all, in order): actions for the long-pressed reaction of a message. Main thread.
    public static let actions = PGHookPoint<(AccountContext, MessageReaction.Reaction) -> [PGReactionMenuAction]>("reactionMenu.actions")

    public static func collect(context: AccountContext, reaction: MessageReaction.Reaction) -> [PGReactionMenuAction] {
        var result: [PGReactionMenuAction] = []
        for handler in PGReactionMenuHooks.actions.handlers {
            result.append(contentsOf: handler(context, reaction))
        }
        return result
    }
}
