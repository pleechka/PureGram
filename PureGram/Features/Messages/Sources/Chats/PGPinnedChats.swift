import Foundation
import Postbox
import TelegramCore
import PGCore

/// «Безлимитные закрепы» — always on (owner's decision 2026-10-22), the same with and without
/// Premium, in «Чаты», the archive and «Избранное».
///
/// One pinned list per place — Telegram's own, stored in Postbox and shown by the chat list as is.
/// Its first N pins (N = what the server allows this account) are the server's part; the rest is a
/// local tail that only this device knows and never goes to the server. Which pins are the tail is
/// remembered per account and list in a Postbox record written in the same transaction as the list
/// (`PGPinnedTailStore`), so a server list that does not mention them cannot be mistaken for
/// "unpinned on another device".
///
/// Folders keep Telegram's behaviour: a folder's pins are not limited on their own (any chat of the
/// folder can be pinned), only the folder's size is, and the whole folder is synchronized with the
/// server (`messages.updateDialogFilter`), so a local "tail" of folder members would be rolled back
/// by the next `updatedChatListFilters`.
enum PGPinnedChats {
    /// The local ceiling of every list. Far beyond any real list (the server allows 5…100); it only
    /// keeps Postbox's 16-bit pinning index safe.
    static let localLimit = 1000

    static func register() {
        PGPinnedChatsHooks.pinLimit.register({ _ in
            return PGPinnedChats.localLimit
        })
        PGPinnedChatsHooks.listFromServer.register({ request in
            return PGPinnedChats.listFromServer(request)
        })
        PGPinnedChatsHooks.sync.register({ request in
            return PGPinnedChats.sync(request)
        })
        PGPinnedChatsHooks.listToServer.register({ request in
            return PGPinnedChats.listToServer(request)
        })
    }

    /// Items the server limit counts. Secret chats are pinned only locally and limited separately,
    /// as upstream does.
    static func isCounted(_ list: PGPinnedList) -> (PinnedItemId) -> Bool {
        switch list {
        case .chats:
            return { item in
                switch item {
                case let .peer(peerId):
                    return peerId.namespace != Namespaces.Peer.SecretChat
                }
            }
        case .savedMessages:
            return { _ in
                return true
            }
        }
    }

    /// The server's list arrived (chat list holes, account state reset, Saved Messages).
    static func listFromServer(_ request: PGPinnedListRequest) -> [PinnedItemId] {
        let isCounted = PGPinnedChats.isCounted(request.list)
        let record = PGPinnedTailStore.read(request.list, transaction: request.transaction)
        let tail = record ?? PGPinnedTailModel.positionalTail(request.local, limit: request.serverLimit, isCounted: isCounted)
        if tail.isEmpty {
            return request.proposed
        }
        let result = PGPinnedTailModel.fromServer(server: request.proposed, local: request.local, tail: tail, isCounted: isCounted)
        PGPinnedTailStore.write(result.tail, list: request.list, current: record, transaction: request.transaction)
        return result.stored
    }

    /// A «Чаты» / archive synchronization.
    static func sync(_ request: PGPinnedSyncRequest) -> PGPinnedSyncResult? {
        let list = PGPinnedList.chats(request.groupId)
        let isCounted = PGPinnedChats.isCounted(list)
        let record = PGPinnedTailStore.read(list, transaction: request.transaction)
        // Without a record the tail is guessed by position; pins the server reports are never in it
        // (it may hold more than the limit: Premium ended, the app configuration not loaded yet).
        let remoteSet = Set(request.remote)
        let tail = record ?? PGPinnedTailModel.positionalTail(request.previous, limit: request.serverLimit, isCounted: isCounted).filter { !remoteSet.contains($0) }
        if tail.isEmpty && request.merged.filter(isCounted).count <= request.serverLimit {
            // Nothing local-only and nothing to cut: upstream's merge as is.
            return nil
        }
        let result = PGPinnedTailModel.sync(previous: request.previous, local: request.local, remote: request.remote, tail: tail, limit: request.serverLimit, isCounted: isCounted)
        PGPinnedTailStore.write(result.tail, list: list, current: record, transaction: request.transaction)
        return PGPinnedSyncResult(stored: result.stored, toServer: result.toServer)
    }

    /// The Saved Messages list goes to the server.
    static func listToServer(_ request: PGPinnedListRequest) -> [PinnedItemId] {
        let record = PGPinnedTailStore.read(request.list, transaction: request.transaction)
        let tail = record ?? []
        if tail.isEmpty && request.proposed.count <= request.serverLimit {
            return request.proposed
        }
        let result = PGPinnedTailModel.push(proposed: request.proposed, tail: tail, limit: request.serverLimit, isCounted: PGPinnedChats.isCounted(request.list))
        PGPinnedTailStore.write(result.tail, list: request.list, current: record, transaction: request.transaction)
        return result.toServer
    }
}

/// The tail of one list: its local-only pins, in the order they were last stored.
struct PGPinnedTailRecord: Codable, Equatable {
    /// `PeerId.toInt64()` — the encoding Postbox itself uses for pinned Saved Messages threads.
    var peerIds: [Int64]
}

/// The tail records live in the account's own Postbox (preferences table), next to the lists they
/// describe, and are written only through the transaction a hook passes — never `UserDefaults`, never
/// a file. Logging out deletes them with the account.
enum PGPinnedTailStore {
    static func key(_ list: PGPinnedList, prefix: String = PGEarlierData.folderName) -> ValueBoxKey {
        switch list {
        case let .chats(groupId):
            return ValueBoxKey("\(prefix).pinnedChats.tail.\(groupId.rawValue)")
        case .savedMessages:
            return ValueBoxKey("\(prefix).pinnedChats.tail.saved")
        }
    }

    /// nil — no record yet (first run). The record of a build up to 3749 is read until the next write.
    static func read(_ list: PGPinnedList, transaction: Transaction) -> [PinnedItemId]? {
        let stored = transaction.getPreferencesEntry(key: PGPinnedTailStore.key(list)) ?? transaction.getPreferencesEntry(key: PGPinnedTailStore.key(list, prefix: PGEarlierData.earlierFolderName))
        guard let entry = stored, let record = entry.get(PGPinnedTailRecord.self) else {
            return nil
        }
        return record.peerIds.map { PinnedItemId.peer(PeerId($0)) }
    }

    /// Writes only a change. An empty tail is kept as an empty record once one exists, so the
    /// positional fallback of a missing record never comes back.
    static func write(_ tail: [PinnedItemId], list: PGPinnedList, current: [PinnedItemId]?, transaction: Transaction) {
        if let current {
            if current == tail {
                return
            }
        } else if tail.isEmpty {
            return
        }
        let peerIds = tail.map { item -> Int64 in
            switch item {
            case let .peer(peerId):
                return peerId.toInt64()
            }
        }
        transaction.setPreferencesEntry(key: PGPinnedTailStore.key(list), value: PreferencesEntry(PGPinnedTailRecord(peerIds: peerIds)))
    }
}
