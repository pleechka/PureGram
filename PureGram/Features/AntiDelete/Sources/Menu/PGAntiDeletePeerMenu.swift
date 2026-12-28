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
import ChatListUI
import PGCore
import PGHooks
import PGFeaturesShared

/// The profile's «…» menu (`PGPeerInfoHooks.menuItems`): «Удалённые сообщения», «Изменённые
/// сообщения», «Закладки», and excluding this chat from anti-delete. The counts come from the
/// account's summaries in memory, the namespace from the index (secret chats included).
enum PGAntiDeletePeerMenu {
    private static func icon(_ name: String) -> (PresentationTheme) -> UIImage? {
        return { theme in
            return generateTintedImage(image: UIImage(bundleImageName: name), color: theme.contextMenu.primaryColor)
        }
    }

    static func items(_ peerInfo: PGPeerInfoContext) -> [ContextMenuItem] {
        if peerInfo.isSettings {
            return []
        }
        let context = peerInfo.context
        let chatPeerId = (peerInfo.chatPeer ?? peerInfo.peer).id
        let accountId = context.account.id
        var result: [ContextMenuItem] = []

        let push: (ViewController) -> Void = { [weak controller = peerInfo.controller] screen in
            if let navigationController = controller?.navigationController as? NavigationController {
                navigationController.pushViewController(screen)
            } else {
                PGAntiDeleteMessageMenu.rootNavigationController(context)?.pushViewController(screen)
            }
        }

        let deletedCount = PGAntiDeleteAccounts.shared.count(account: accountId, kind: .deleted, peerId: chatPeerId)
        if deletedCount > 0 {
            result.append(.action(ContextMenuActionItem(text: PGStrings.AntiDelete.PeerMenu.deleted(count: deletedCount), icon: PGAntiDeletePeerMenu.icon("Chat/Context Menu/Delete"), action: { _, f in
                f(.dismissWithoutContent)
                push(pgMakeAntiDeleteChatHistoryController(context: context, kind: .deleted, peerId: chatPeerId))
            })))
        }
        let editedCount = PGAntiDeleteAccounts.shared.count(account: accountId, kind: .edited, peerId: chatPeerId)
        if editedCount > 0 {
            result.append(.action(ContextMenuActionItem(text: PGStrings.AntiDelete.PeerMenu.edited(count: editedCount), icon: PGAntiDeletePeerMenu.icon("Chat/Context Menu/Edit"), action: { _, f in
                f(.dismissWithoutContent)
                push(pgMakeAntiDeleteChatHistoryController(context: context, kind: .edited, peerId: chatPeerId))
            })))
        }
        if PGBookmarkSettings.enabled.value && PGAntiDeleteAccounts.shared.hasBookmarks(account: accountId, peerId: chatPeerId) {
            result.append(.action(ContextMenuActionItem(text: PGStrings.Bookmarks.PeerMenu.title, icon: PGAntiDeletePeerMenu.icon("Chat/Context Menu/ReadingList"), action: { _, f in
                f(.dismissWithoutContent)
                push(pgMakeBookmarksController(context: context, peerId: chatPeerId))
            })))
        }

        let capturing = PGAntiDeleteSettings.enabled.value || PGAntiDeleteSettings.keepOwn.value || PGAntiDeleteSettings.keepSelfDestructing.value || PGAntiDeleteSettings.editHistory.value
        if capturing && chatPeerId != context.account.peerId {
            let key = chatPeerId.pgKey
            let excluded = PGAntiDeleteSettings.excludedPeers.value(for: accountId.pg).contains(key)
            result.append(.action(ContextMenuActionItem(text: excluded ? PGStrings.AntiDelete.PeerMenu.include : PGStrings.AntiDelete.PeerMenu.exclude, icon: PGAntiDeletePeerMenu.icon("Chat/Context Menu/Ban"), action: { _, f in
                f(.dismissWithoutContent)
                var peers = PGAntiDeleteSettings.excludedPeers.value(for: accountId.pg)
                if peers.contains(key) {
                    peers.remove(key)
                } else {
                    peers.insert(key)
                }
                PGAntiDeleteSettings.excludedPeers.set(peers, for: accountId.pg)
            })))
        }
        return result
    }
}

/// `PGChatListHooks.previewText`: the row shows the local edit of the last message, like the bubble.
enum PGAntiDeleteChatList {
    static func previewText(_ row: PGChatListRowContext) -> NSAttributedString? {
        guard let message = row.messages.first?._asMessage() else {
            return nil
        }
        var localEdit: PGLocalEditMessageAttribute?
        for attribute in message.attributes {
            if let attribute = attribute as? PGLocalEditMessageAttribute, attribute.isActive {
                localEdit = attribute
            }
        }
        guard let localEdit else {
            return nil
        }
        let presentationData = row.context.sharedContext.currentPresentationData.with { $0 }
        let font = Font.regular(floor(presentationData.listsFontSize.itemListBaseFontSize * 15.0 / 17.0))
        return NSAttributedString(string: localEdit.text.replacingOccurrences(of: "\n", with: " "), font: font, textColor: row.theme.chatList.messageTextColor)
    }
}
