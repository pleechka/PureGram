import Foundation
import UIKit
import Display
import AppBundle
import SwiftSignalKit
import Postbox
import TelegramCore
import TelegramPresentationData
import AccountContext
import ContextUI
import PromptUI
import Pasteboard
import PGCore
import PGHooks
import PGFeaturesShared

/// Items of the message context menu (`PGMessageMenuHooks`): «История правок», «Изменить локально»
/// / «Сбросить», «Закладка» / «Убрать закладку», «Удалить у себя» for kept deleted messages, and
/// «Копировать» that copies the local edit when there is one. All strings are localized, prompts
/// are Telegram's own alert with a text field.
enum PGAntiDeleteMessageMenu {
    private static func icon(_ name: String) -> (PresentationTheme) -> UIImage? {
        return { theme in
            return generateTintedImage(image: UIImage(bundleImageName: name), color: theme.contextMenu.primaryColor)
        }
    }

    static func rootNavigationController(_ context: AccountContext) -> NavigationController? {
        return context.sharedContext.mainWindow?.viewController as? NavigationController
    }

    static func present(_ controller: ViewController, context: AccountContext) {
        context.sharedContext.mainWindow?.present(controller, on: .root)
    }

    /// The message a single-message action applies to: the long-pressed one, or the album item with text.
    private static func primaryMessage(_ messages: [Message]) -> Message? {
        if messages.count == 1 {
            return messages[0]
        }
        return messages.first(where: { !$0.text.isEmpty }) ?? messages.first
    }

    static func items(_ menu: PGMessageMenuContext) -> [PGMessageMenuEntry] {
        guard let message = PGAntiDeleteMessageMenu.primaryMessage(menu.messages) else {
            return []
        }
        let context = menu.context
        let state = PGAntiDeleteMessageState(attributes: message.attributes)
        var result: [PGMessageMenuEntry] = []

        if state.deleted != nil {
            PGAntiDeleteReplyQuote.remember(message, context: context)
        }

        // In «Удалённые сообщения» (and any other merged list) the way back to the message's own chat.
        if state.deleted != nil, case .customChatContents = menu.chatLocation {
            result.append(PGMessageMenuEntry(position: .top, item: .action(ContextMenuActionItem(text: PGStrings.AntiDelete.History.openInChat, icon: PGAntiDeleteMessageMenu.icon("Chat/Context Menu/GoToMessage"), action: { _, f in
                f(.dismissWithoutContent)
                if let navigationController = PGAntiDeleteMessageMenu.rootNavigationController(context) {
                    pgOpenMessage(context: context, navigationController: navigationController, messageId: message.id, threadId: message.threadId)
                }
            }))))
            // A secret chat is hidden by its person, as the settings list people.
            let hiddenPeer = ((message.peers[message.id.peerId] as? TelegramSecretChat)?.regularPeerId ?? message.id.peerId).pgKey
            result.append(PGMessageMenuEntry(position: .top, item: .action(ContextMenuActionItem(text: PGStrings.AntiDelete.Feed.hideChat, icon: PGAntiDeleteMessageMenu.icon("Chat/Context Menu/EyeLocked"), action: { _, f in
                f(.dismissWithoutContent)
                let account = context.account.id.pg
                PGAntiDeleteSettings.feedHiddenPeers.set(PGAntiDeleteSettings.feedHiddenPeers.value(for: account).union([hiddenPeer]), for: account)
            }))))
        }

        if let history = state.history {
            result.append(PGMessageMenuEntry(position: .bottom, item: .action(ContextMenuActionItem(text: PGStrings.AntiDelete.MessageMenu.history(count: history.versions.count), icon: PGAntiDeleteMessageMenu.icon("Chat/Context Menu/Time"), action: { _, f in
                f(.dismissWithoutContent)
                PGAntiDeleteMessageMenu.rootNavigationController(context)?.pushViewController(pgMakeEditVersionsController(context: context, messageId: message.id))
            }))))
        }

        if PGAntiDeleteSettings.localEdit.value && (!message.text.isEmpty || state.localEdit != nil) {
            result.append(PGMessageMenuEntry(position: .bottom, item: .action(ContextMenuActionItem(text: PGStrings.AntiDelete.MessageMenu.localEdit, icon: PGAntiDeleteMessageMenu.icon("Chat/Context Menu/Pencil"), action: { _, f in
                f(.dismissWithoutContent)
                PGAntiDeleteMessageMenu.promptLocalEdit(context: context, message: message)
            }))))
        }
        if state.localEdit != nil {
            result.append(PGMessageMenuEntry(position: .bottom, item: .action(ContextMenuActionItem(text: PGStrings.AntiDelete.MessageMenu.resetLocalEdit, icon: PGAntiDeleteMessageMenu.icon("Chat/Context Menu/Reload"), action: { _, f in
                f(.dismissWithoutContent)
                let _ = PGAntiDeleteOperations.setLocalEdit(postbox: context.account.postbox, messageId: message.id, text: nil, entities: []).start()
            }))))
        }

        if PGBookmarkSettings.enabled.value {
            if state.bookmark != nil {
                result.append(PGMessageMenuEntry(position: .bottom, item: .action(ContextMenuActionItem(text: PGStrings.Bookmarks.MessageMenu.remove, icon: PGAntiDeleteMessageMenu.icon("Chat/Context Menu/TagRemove"), action: { _, f in
                    f(.dismissWithoutContent)
                    PGAntiDeleteMessageMenu.setBookmark(context: context, messageId: message.id, title: nil)
                }))))
            } else {
                result.append(PGMessageMenuEntry(position: .bottom, item: .action(ContextMenuActionItem(text: PGStrings.Bookmarks.MessageMenu.add, icon: PGAntiDeleteMessageMenu.icon("Chat/Context Menu/Tag"), action: { _, f in
                    f(.dismissWithoutContent)
                    PGAntiDeleteMessageMenu.promptBookmark(context: context, message: message)
                }))))
            }
        }

        let keptIds = menu.messages.filter { $0.pgIsDeleted }.map(\.id)
        if !keptIds.isEmpty {
            result.append(PGMessageMenuEntry(position: .bottom, item: .action(ContextMenuActionItem(text: PGStrings.AntiDelete.MessageMenu.deleteForMe, textColor: .destructive, icon: { theme in
                return generateTintedImage(image: UIImage(bundleImageName: "Chat/Context Menu/Delete"), color: theme.contextMenu.destructiveColor)
            }, action: { _, f in
                f(.dismissWithoutContent)
                let _ = PGAntiDeleteOperations.deleteKept(postbox: context.account.postbox, accountId: context.account.id, messageIds: keptIds).start()
            }))))
        }
        return result
    }

    /// «Копировать» copies what the bubble shows: the local edit when there is one.
    static func filter(_ items: [ContextMenuItem], _ menu: PGMessageMenuContext) -> [ContextMenuItem] {
        guard menu.messages.count == 1, let localEdit = PGAntiDeleteMessageState(attributes: menu.messages[0].attributes).localEdit else {
            return items
        }
        let copyTitle = menu.presentationData.strings.Conversation_ContextMenuCopy
        return items.map { item -> ContextMenuItem in
            guard case let .action(action) = item, action.text == copyTitle else {
                return item
            }
            return .action(ContextMenuActionItem(text: action.text, icon: action.icon, action: { _, f in
                storeMessageTextInPasteboard(localEdit.text, entities: localEdit.entities)
                f(.default)
            }))
        }
    }

    private static func promptLocalEdit(context: AccountContext, message: Message) {
        let current = message.pgEffectiveText.text
        let controller = promptController(context: context, text: PGStrings.AntiDelete.MessageMenu.localEditTitle, subtitle: PGStrings.AntiDelete.MessageMenu.localEditText, value: current, placeholder: PGStrings.AntiDelete.MessageMenu.localEditPlaceholder, characterLimit: 4096, apply: { value in
            guard let value else {
                return
            }
            let trimmed = value.trimmingCharacters(in: .whitespacesAndNewlines)
            if trimmed.isEmpty || value == message.text {
                // Empty or back to the original: the local edit goes away.
                let _ = PGAntiDeleteOperations.setLocalEdit(postbox: context.account.postbox, messageId: message.id, text: nil, entities: []).start()
                return
            }
            if value == current {
                return
            }
            let _ = PGAntiDeleteOperations.setLocalEdit(postbox: context.account.postbox, messageId: message.id, text: value, entities: []).start()
        })
        PGAntiDeleteMessageMenu.present(controller, context: context)
    }

    private static func promptBookmark(context: AccountContext, message: Message) {
        var suggested = message.pgEffectiveText.text.trimmingCharacters(in: .whitespacesAndNewlines)
        if suggested.count > 32 {
            suggested = String(suggested.prefix(32))
        }
        if suggested.isEmpty {
            suggested = PGStrings.Bookmarks.MessageMenu.defaultTitle
        }
        let controller = promptController(context: context, text: PGStrings.Bookmarks.MessageMenu.titlePrompt, subtitle: PGStrings.Bookmarks.MessageMenu.titlePromptText, value: suggested, placeholder: PGStrings.Bookmarks.MessageMenu.titlePlaceholder, characterLimit: 64, apply: { value in
            guard let value else {
                return
            }
            var title = value.trimmingCharacters(in: .whitespacesAndNewlines)
            if title.isEmpty {
                title = PGStrings.Bookmarks.MessageMenu.defaultTitle
            }
            PGAntiDeleteMessageMenu.setBookmark(context: context, messageId: message.id, title: title)
        })
        PGAntiDeleteMessageMenu.present(controller, context: context)
    }

    static func setBookmark(context: AccountContext, messageId: MessageId, title: String?) {
        let _ = (PGAntiDeleteOperations.setBookmark(postbox: context.account.postbox, accountId: context.account.id, messageId: messageId, title: title)
        |> deliverOnMainQueue).start(completed: {
            // The bubble redraws with the message update; the search row and lists follow the index.
            PGMessageDecorationHooks.redraw(messageIds: [messageId])
        })
    }
}
