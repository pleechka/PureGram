// Compiled into TelegramUI (filegroup //PureGram/PGHooks:TelegramUIHookSources): call-site helper of
// `PGReactionMenuHooks` in `ChatControllerImpl.openMessageReactionContextMenu`.

import Foundation
import UIKit
import Display
import TelegramCore
import AccountContext
import ContextUI
import AppBundle
import PGHooks

/// PURE hook target: the features' actions of a long-pressed reaction. Where the menu is a plain list
/// (no list of who reacted: private chats, channels) they go under it; where it is Telegram's list of who
/// reacted (groups) the first one becomes the menu's tip, in place of the emoji pack tip. `dismiss`
/// closes the menu. Without providers: nothing.
func pgAppendReactionMenuActions(_ items: inout ContextControllerItems, context: AccountContext, reaction: MessageReaction.Reaction, dismiss: @escaping () -> Void) {
    if PGReactionMenuHooks.actions.isEmpty {
        return
    }
    let actions = PGReactionMenuHooks.collect(context: context, reaction: reaction)
    if actions.isEmpty {
        return
    }
    switch items.content {
    case let .list(list):
        var updated = list
        if !updated.isEmpty {
            updated.append(.separator)
        }
        for action in actions {
            let iconName = action.iconName
            let perform = action.perform
            updated.append(.action(ContextMenuActionItem(text: action.title, icon: { theme in
                return generateTintedImage(image: UIImage(bundleImageName: iconName), color: theme.contextMenu.primaryColor)
            }, action: { _, f in
                f(.default)
                perform()
            })))
        }
        items.content = .list(updated)
    case .twoLists, .custom:
        guard let action = actions.first else {
            return
        }
        let perform = action.perform
        items.tipSignal = nil
        items.tip = .animatedEmoji(text: action.title, arguments: nil, file: nil, action: {
            dismiss()
            perform()
        })
    }
}
