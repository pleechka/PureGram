import Foundation
import UIKit
import SwiftSignalKit
import Postbox
import Display
import TelegramCore
import TelegramPresentationData
import AccountContext
import ContextUI
import AppBundle
import ChatListUI
import PGCore
import PGHooks
import PGFeaturesShared

/// Where «Пароль на чаты» (and the chats of a locked secret folder) reach into Telegram — through the
/// points, not through eleven edits of the chat screen:
/// - opening a chat (`openChat`) asks first; a peek or a chat screen reached any other way is covered
///   (`lifecycle`) and asks when it appears; reading stops while the cover is up;
/// - the chat list row shows «Чат защищён» instead of the text, no thumbnails, no author line;
/// - the search leaves the chat's messages out (every tab);
/// - pushes, banners, the widget and Siri — `PGChatProtection` in PGFeaturesShared;
/// - the profile's «…» menu protects / unprotects one chat (unprotecting asks first).
enum PGChatLockHandlers {
    static func register() {
        let lock = PGChatLock.shared

        PGChatScreenHooks.openChat.register({ params, proceed in
            return lock.interceptOpen(params, proceed: proceed)
        }, order: -100)
        PGChatScreenHooks.lifecycle.register({ event, screen in
            lock.screenEvent(event, screen: screen)
        })

        // Lists: first, so that no other preview handler shows the text of a protected chat.
        PGChatListHooks.previewText.register({ row in
            guard PGChatLockHandlers.hidesRow(row) else {
                return nil
            }
            let fontSize = row.context.sharedContext.currentPresentationData.with { $0 }.listsFontSize.itemListBaseFontSize
            return NSAttributedString(string: PGStrings.Security.ChatLock.previewText, font: Font.regular(floor(fontSize * 15.0 / 17.0)), textColor: row.theme.chatList.messageTextColor)
        }, order: -1000)
        PGChatListHooks.hidesMediaPreview.register({ row in
            return PGChatLockHandlers.hidesRow(row)
        })
        PGChatListHooks.hidesLastMessageAuthor.register({ row in
            return PGChatLockHandlers.hidesRow(row)
        })
        PGChatListHooks.hidesSearchMessages.register({ context, message in
            return lock.hidesContentInLists(account: context.account.id.pg, peerId: message.id.peerId)
        })
        // Rows of chats whose protection or folder lock changed are laid out again (the set changes
        // rarely: a chat added to / removed from the list, the folder opened / locked).
        PGChatListHooks.accessoryPeers.register({ context in
            return PGChatLockHandlers.relayoutPeers(context: context)
        })

        PGPeerInfoHooks.menuItems.register({ info in
            return PGChatLockHandlers.profileMenuItems(info)
        })
        // A profile opened outside the chat: its shared media stay covered until the check.
        PGProfileMediaLock.register()
    }

    private static func hidesRow(_ row: PGChatListRowContext) -> Bool {
        guard let peer = row.peer else {
            return false
        }
        let lock = PGChatLock.shared
        lock.notePeer(peer)
        return lock.hidesContentInLists(account: row.context.account.id.pg, peerId: peer.id)
    }

    private static func relayoutPeers(context: AccountContext) -> Signal<Set<EnginePeer.Id>, NoError> {
        let account = context.account.id.pg
        return combineLatest(
            PGSecuritySharedSettings.chatLockEnabled.signal,
            PGSecuritySharedSettings.chatLockPeers.signal(for: account),
            PGSecuritySharedSettings.secretFolderPeers.signal(for: account),
            PGSecretFolder.shared.unlockedSignal(account: account)
        )
        |> map { enabled, peers, folderPeers, folderUnlocked -> Set<EnginePeer.Id> in
            var result = Set<EnginePeer.Id>()
            if enabled {
                for key in peers {
                    result.insert(PeerId(pgKey: key))
                }
            }
            if !folderUnlocked {
                for key in folderPeers {
                    result.insert(PeerId(pgKey: key))
                }
            }
            return result
        }
        |> distinctUntilChanged
    }

    // MARK: Profile menu

    private static func profileMenuItems(_ info: PGPeerInfoContext) -> [ContextMenuItem] {
        guard !info.isSettings, PGSecuritySharedSettings.chatLockEnabled.value, !PGSecuritySharedSettings.chatLockAllChats.value else {
            return []
        }
        let peerId = info.chatPeer?.id ?? info.peer.id
        if peerId == info.context.account.peerId || !PGChatProtection.isLockable(peerId) {
            return []
        }
        let context = info.context
        let account = context.account.id.pg
        let key = peerId.pgKey
        let isProtected = PGSecuritySharedSettings.chatLockPeers.value(for: account).contains(key)
        let title = isProtected ? PGStrings.Security.ChatLock.unprotectChat : PGStrings.Security.ChatLock.protectChat
        return [.action(ContextMenuActionItem(text: title, icon: { theme in
            return generateTintedImage(image: UIImage(bundleImageName: "Chat/Context Menu/Lock"), color: theme.contextMenu.primaryColor)
        }, action: { _, f in
            f(.default)
            let apply: () -> Void = {
                var peers = PGSecuritySharedSettings.chatLockPeers.value(for: account)
                if isProtected {
                    peers.remove(key)
                } else {
                    peers.insert(key)
                }
                PGSecuritySharedSettings.chatLockPeers.set(peers, for: account)
            }
            if isProtected {
                // Taking a chat out of the protection is what an intruder would do: ask first.
                PGLocalAuthGate.shared.authenticate(context: context, reason: PGStrings.Security.Auth.reasonSettings, completion: { granted in
                    if granted {
                        apply()
                    }
                })
            } else {
                apply()
            }
        }))]
    }
}
