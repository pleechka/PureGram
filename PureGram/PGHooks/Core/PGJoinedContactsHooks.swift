// Compiled into TelegramCore (filegroup //PureGram/PGHooks:TelegramCoreHookSources).
import Foundation
import Postbox
import SwiftSignalKit
import PGCore

/// A chat that holds nothing but «X joined Telegram» is left out of the chat list. The message itself stays, and the
/// chat comes back by the usual way with the first real message.
public enum PGJoinedContactsHooks {
    public static let hidesChats = PGHookPoint<() -> Bool>("joinedContacts.hidesChats")

    /// After the setting was changed: takes the chats that are there already out of the list, or puts them back.
    public static func apply(account: Account) -> Signal<Never, NoError> {
        return account.postbox.transaction { transaction -> Void in
            let contacts = transaction.getContactPeerIds()
            if pgHidesJoinedChats() {
                pgExcludeJoinedChats(transaction: transaction, peerIds: contacts)
            } else {
                for peerId in contacts where transaction.getPeerChatListInclusion(peerId) == .notIncluded {
                    if pgJoinedMessage(transaction: transaction, peerId: peerId) != nil {
                        transaction.updatePeerChatListInclusion(peerId, inclusion: .ifHasMessagesOrOneOf(groupId: .root, pinningIndex: nil, minTimestamp: nil))
                    }
                }
            }
        }
        |> ignoreValues
    }
}

private func pgHidesJoinedChats() -> Bool {
    return PGJoinedContactsHooks.hidesChats.handlers.contains(where: { $0() })
}

func pgExcludeJoinedChats<T: Sequence>(transaction: Transaction, peerIds: T) where T.Element == PeerId {
    guard pgHidesJoinedChats() else {
        return
    }
    for peerId in peerIds where peerId.namespace == Namespaces.Peer.CloudUser {
        guard case let .ifHasMessagesOrOneOf(_, pinningIndex, _) = transaction.getPeerChatListInclusion(peerId), pinningIndex == nil else {
            continue
        }
        guard let message = pgJoinedMessage(transaction: transaction, peerId: peerId), !pgHasOtherHistory(transaction: transaction, joined: message) else {
            continue
        }
        transaction.updatePeerChatListInclusion(peerId, inclusion: .notIncluded)
    }
}

private func pgJoinedMessage(transaction: Transaction, peerId: PeerId) -> Message? {
    guard let index = transaction.getTopPeerMessageIndex(peerId: peerId), index.id.namespace == Namespaces.Message.Cloud, let message = transaction.getMessage(index.id) else {
        return nil
    }
    for media in message.media {
        if let action = media as? TelegramMediaAction, case .peerJoined = action.action {
            return message
        }
    }
    return nil
}

private func pgHasOtherHistory(transaction: Transaction, joined: Message) -> Bool {
    let peerId = joined.id.peerId
    if let draftTimestamp = transaction.getPeerChatInterfaceState(peerId)?.overrideChatTimestamp, draftTimestamp != 0 {
        return true
    }
    for namespace in [Namespaces.Message.Cloud, Namespaces.Message.Local] {
        var hasOther = false
        transaction.scanTopMessages(peerId: peerId, namespace: namespace, limit: 2) { message in
            if message.id != joined.id {
                hasOther = true
            }
            return !hasOther
        }
        if hasOther {
            return true
        }
    }
    // Something was read before the contact joined: the older part of the chat is only on the server.
    for (namespace, state) in transaction.getCombinedPeerReadState(peerId)?.states ?? [] where namespace == Namespaces.Message.Cloud {
        if state.markedUnread {
            return true
        }
        if case let .idBased(maxIncomingReadId, maxOutgoingReadId, _, _, _) = state {
            for readId in [maxIncomingReadId, maxOutgoingReadId] where readId > 0 && readId < joined.id.id {
                return true
            }
        }
    }
    return false
}
