import Foundation
import UIKit
import Display
import SwiftSignalKit
import Postbox
import TelegramCore
import TelegramPresentationData
import TelegramStringFormatting
import LocalizedPeerData
import AccountContext
import ContextUI
import AppBundle
import UndoUI
import PGCore
import PGHooks
import PGFeaturesShared

/// Toast at the bottom of the current screen.
func pgGhostToast(context: AccountContext, text: String) {
    let presentationData = context.sharedContext.currentPresentationData.with { $0 }
    context.sharedContext.mainWindow?.present(UndoOverlayController(presentationData: presentationData, content: .info(title: nil, text: text, timeout: nil, customUndoText: nil), elevatedLayout: false, action: { _ in
        return false
    }), on: .root)
}

private func pgGhostMenuIcon(_ name: String) -> (PresentationTheme) -> UIImage? {
    return { theme in
        return generateTintedImage(image: UIImage(bundleImageName: name), color: theme.contextMenu.primaryColor)
    }
}

/// «Прочитать» in the menus of messages, stories and media, and the ghost-mode items of a profile's
/// «…» menu («Исключения», «Подглядеть онлайн»).
enum PGGhostMenuItems {
    static func register() {
        PGMessageMenuHooks.items.register({ menuContext in
            return PGGhostMenuItems.messageItems(menuContext)
        }, order: 100)
        PGStoryHooks.menuItems.register({ menuContext in
            return PGGhostMenuItems.storyItems(menuContext)
        }, order: 100)
        PGGalleryHooks.menuItems.register({ menuContext in
            return PGGhostMenuItems.galleryItems(menuContext)
        }, order: 100)
        PGPeerInfoHooks.menuItems.register({ peerInfoContext in
            return PGGhostMenuItems.profileItems(peerInfoContext)
        }, order: 100)
    }

    // MARK: Message

    private static func messageItems(_ menuContext: PGMessageMenuContext) -> [PGMessageMenuEntry] {
        let context = menuContext.context
        let account = context.account.id.pg
        guard let message = menuContext.messages.max(by: { $0.id.id < $1.id.id }), message.flags.contains(.Incoming) else {
            return []
        }
        let peerId = message.id.peerId
        if peerId.namespace == Namespaces.Peer.SecretChat {
            if message.id.namespace != Namespaces.Message.SecretIncoming {
                return []
            }
        } else if message.id.namespace != Namespaces.Message.Cloud {
            return []
        }
        if !PGGhostPolicy.hides(.readReceipts, peerId: peerId, account: account) {
            return []
        }
        let threadId = menuContext.chatLocation.threadId
        let key = peerId.pgGhostReadKey(threadId: threadId)
        // Known to be read on the server already: nothing to send (no flag threaded through the menu's data).
        if peerId.namespace != Namespaces.Peer.SecretChat, let serverMax = PGGhostReadLedger.shared.serverReadMaxId(account: account, key: key), message.id.id <= serverMax {
            return []
        }
        let item = ContextMenuItem.action(ContextMenuActionItem(text: PGStrings.GhostMode.Action.read, icon: pgGhostMenuIcon("Chat/Context Menu/Read"), action: { _, f in
            f(.default)
            let _ = (PGGhostMenuItems.read(context: context, message: message, threadId: threadId)
            |> deliverOnMainQueue).start(next: { success in
                pgGhostToast(context: context, text: success ? PGStrings.GhostMode.Action.readDone : PGStrings.GhostMode.Action.failed)
            })
        }))
        return [PGMessageMenuEntry(position: .top, item: item)]
    }

    /// Reads the chat on the server up to the message (and the message's "listened" mark), then on the
    /// device. The push the local read schedules finds the server ahead and sends nothing.
    static func read(context: AccountContext, message: Message, threadId: Int64?) -> Signal<Bool, NoError> {
        let account = context.account
        let peerId = message.id.peerId
        var contents: Signal<Bool, NoError> = .single(true)
        if message.attributes.contains(where: { $0 is ConsumableContentMessageAttribute }) {
            contents = PGGhostExplicitReads.readContents(account: account, peerId: peerId, messageIds: [message.id.id])
        }
        return PGGhostExplicitReads.readHistory(account: account, peerId: peerId, threadId: threadId, maxId: message.id.id, maxTimestamp: message.timestamp)
        |> mapToSignal { success -> Signal<Bool, NoError> in
            if !success {
                return .single(false)
            }
            let local: Signal<Never, NoError>
            if threadId == nil {
                local = context.engine.messages.applyMaxReadIndexInteractively(index: message.index) |> ignoreValues
            } else {
                local = .complete()
            }
            return local
            |> mapToSignal { _ -> Signal<Bool, NoError> in
            }
            |> then(contents)
        }
    }

    // MARK: Story

    private static func storyItems(_ menuContext: PGStoryMenuContext) -> [ContextMenuItem] {
        let context = menuContext.context
        let account = context.account.id.pg
        let peerId = menuContext.peer.id
        if peerId == context.account.peerId || !PGGhostPolicy.hides(.storyViews, peerId: peerId, account: account) {
            return []
        }
        let storyId = menuContext.storyItem.id
        let isExpired = menuContext.storyItem.expirationTimestamp <= Int32(Date().timeIntervalSince1970)
        return [.action(ContextMenuActionItem(text: PGStrings.GhostMode.Action.readStory, icon: pgGhostMenuIcon("Chat/Context Menu/Eye"), action: { _, f in
            f(.default)
            let _ = (PGGhostExplicitReads.readStory(account: context.account, peerId: peerId, storyId: storyId, isExpired: isExpired)
            |> deliverOnMainQueue).start(next: { success in
                pgGhostToast(context: context, text: success ? PGStrings.GhostMode.Action.readStoryDone : PGStrings.GhostMode.Action.failed)
            })
        }))]
    }

    // MARK: Gallery (self-destructing media)

    private static func galleryItems(_ menuContext: PGGalleryMenuContext) -> [ContextMenuItem] {
        let context = menuContext.context
        let account = context.account.id.pg
        guard let message = menuContext.message, message.flags.contains(.Incoming), message.pgRawContainsSecretMedia else { // raw: kept media opens in the regular gallery (PGRestrictionHooks.secretMediaDisplay)
            return []
        }
        let peerId = message.id.peerId
        // Secret chats report "opened" through their own layer, which an explicit read here can
        // not reach; ghost mode keeps that report on the device (`.messageContents`).
        if peerId.namespace == Namespaces.Peer.SecretChat || message.id.namespace != Namespaces.Message.Cloud {
            return []
        }
        if !PGGhostPolicy.hides(.readReceipts, peerId: peerId, account: account) {
            return []
        }
        let messageId = message.id
        return [.action(ContextMenuActionItem(text: PGStrings.GhostMode.Action.readMedia, icon: pgGhostMenuIcon("Chat/Context Menu/Eye"), action: { _, f in
            f(.default)
            let _ = (PGGhostExplicitReads.readContents(account: context.account, peerId: peerId, messageIds: [messageId.id])
            |> deliverOnMainQueue).start(next: { success in
                pgGhostToast(context: context, text: success ? PGStrings.GhostMode.Action.readMediaDone : PGStrings.GhostMode.Action.failed)
            })
        }))]
    }

    // MARK: Profile

    private static func profileItems(_ peerInfoContext: PGPeerInfoContext) -> [ContextMenuItem] {
        if peerInfoContext.isSettings {
            return []
        }
        let context = peerInfoContext.context
        let account = context.account.id.pg
        let peer = peerInfoContext.peer
        if peer.id == context.account.peerId {
            return []
        }
        PGGhostPeerTraits.shared.learn(peer, account: account)
        var items: [ContextMenuItem] = []

        let explicit = PGGhostPolicy.explicitException(for: peer.id, account: account)
        let source = PGGhostPolicy.exceptionSource(for: peer.id, account: account)
        let isAlways = PGGhostPolicy.isAlwaysGhost(peer.id, account: account)
        if isAlways || !PGGhostPolicy.isEnabled(account) {
            // «Всегда призрак»: this chat alone, while ghost mode itself is off.
            items.append(.action(ContextMenuActionItem(text: isAlways ? PGStrings.GhostMode.Profile.removeAlways : PGStrings.GhostMode.Profile.addAlways, icon: pgGhostMenuIcon(isAlways ? "Chat/Context Menu/Eye" : "Chat/Context Menu/EyeLocked"), action: { _, f in
                f(.default)
                var chats = PGGhostSettings.alwaysChats.value(for: account)
                if isAlways {
                    chats.remove(peer.id.pgKey)
                    if peer.id.namespace == Namespaces.Peer.SecretChat, case let .secretChat(user)? = PGGhostPeerTraits.shared.kind(of: peer.id, account: account) {
                        chats.remove(user.pgKey)
                    }
                } else {
                    chats.insert(peer.id.pgKey)
                }
                PGGhostSettings.alwaysChats.set(chats, for: account)
                pgGhostToast(context: context, text: isAlways ? PGStrings.GhostMode.Profile.alwaysRemoved : PGStrings.GhostMode.Profile.alwaysAdded)
            })))
        }
        if !isAlways && (PGGhostPolicy.isEnabled(account) || explicit != nil) {
            let key = peer.id.pgGhostKey
            let navigationController = peerInfoContext.controller?.navigationController as? NavigationController
            switch source {
            case .explicit:
                items.append(.action(ContextMenuActionItem(text: PGStrings.GhostMode.Profile.editException, icon: pgGhostMenuIcon("Chat/Context Menu/Settings"), action: { _, f in
                    f(.default)
                    navigationController?.pushViewController(pgGhostExceptionController(context: context, peerId: peer.id))
                })))
                items.append(.action(ContextMenuActionItem(text: PGStrings.GhostMode.Profile.removeException, textColor: .destructive, icon: { theme in
                    return generateTintedImage(image: UIImage(bundleImageName: "Chat/Context Menu/Delete"), color: theme.contextMenu.destructiveColor)
                }, action: { _, f in
                    f(.default)
                    pgGhostUpdateExceptions(account: account) { exceptions in
                        exceptions.removeValue(forKey: key)
                    }
                    pgGhostToast(context: context, text: PGStrings.GhostMode.Profile.removed)
                })))
            case .type, .folder:
                // Excepted through its type or a folder: «Убрать» pulls this one chat back into ghost mode.
                items.append(.action(ContextMenuActionItem(text: PGStrings.GhostMode.Profile.removeException, icon: pgGhostMenuIcon("Chat/Context Menu/EyeLocked"), action: { _, f in
                    f(.default)
                    pgGhostUpdateExceptions(account: account) { exceptions in
                        exceptions[key] = .forcedGhost
                    }
                    pgGhostToast(context: context, text: PGStrings.GhostMode.Profile.forced)
                })))
            case .forced:
                items.append(.action(ContextMenuActionItem(text: PGStrings.GhostMode.Profile.restoreException, icon: pgGhostMenuIcon("Chat/Context Menu/Eye"), action: { _, f in
                    f(.default)
                    pgGhostUpdateExceptions(account: account) { exceptions in
                        exceptions.removeValue(forKey: key)
                    }
                    pgGhostToast(context: context, text: PGStrings.GhostMode.Profile.added)
                })))
            case .none:
                items.append(.action(ContextMenuActionItem(text: PGStrings.GhostMode.Profile.addException, icon: pgGhostMenuIcon("Chat/Context Menu/Eye"), action: { _, f in
                    f(.default)
                    pgGhostUpdateExceptions(account: account) { exceptions in
                        exceptions[key] = PGGhostException()
                    }
                    pgGhostToast(context: context, text: PGStrings.GhostMode.Profile.added)
                })))
            }
        }

        if case let .user(user) = peer, user.botInfo == nil, !user.flags.contains(.isSupport), !user.isDeleted {
            items.append(.action(ContextMenuActionItem(text: PGStrings.GhostMode.Profile.peek, icon: pgGhostMenuIcon("Chat/Context Menu/Eye"), action: { _, f in
                f(.default)
                let _ = (PGGhostPeekOnline.peek(context: context, peerId: user.id)
                |> deliverOnMainQueue).start(next: { result in
                    let presentationData = context.sharedContext.currentPresentationData.with { $0 }
                    let name = EnginePeer.user(user).compactDisplayTitle
                    switch result {
                    case let .presence(presence):
                        if let presence = presence {
                            let (status, _) = stringAndActivityForUserPresence(strings: presentationData.strings, dateTimeFormat: presentationData.dateTimeFormat, presence: presence, relativeTo: Int32(Date().timeIntervalSince1970))
                            pgGhostToast(context: context, text: PGStrings.GhostMode.Profile.peekResult(name: name, status: status))
                        } else {
                            pgGhostToast(context: context, text: PGStrings.GhostMode.Profile.peekHidden(name: name))
                        }
                    case .failed:
                        pgGhostToast(context: context, text: PGStrings.GhostMode.Action.failed)
                    }
                })
            })))
        }
        return items
    }
}
