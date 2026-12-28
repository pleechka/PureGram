import Foundation
import Postbox
import SwiftSignalKit
import TelegramCore
import PGCore

/// The anti-delete index inside the account's own Postbox (ItemCache): encrypted like the rest of
/// the account, removed together with it, readable reactively through `combinedView`.
/// Collection ids 120–124 belong to PureGram (upstream uses 0…59, `Namespaces.CachedItemCollection`).
public enum PGAntiDeleteIndexStore {
    static let deletedLogsCollection: Int8 = 120
    static let editedLogsCollection: Int8 = 121
    static let bookmarksCollection: Int8 = 122
    static let archivedCollection: Int8 = 123
    static let summariesCollection: Int8 = 124

    private static func logsCollection(_ kind: PGAntiDeleteLogKind) -> Int8 {
        switch kind {
        case .deleted:
            return PGAntiDeleteIndexStore.deletedLogsCollection
        case .edited:
            return PGAntiDeleteIndexStore.editedLogsCollection
        }
    }

    private static func peerKey(_ peerId: PeerId) -> ValueBoxKey {
        let key = peerId.pgKey
        let result = ValueBoxKey(length: 4 + 8)
        result.setInt32(0, value: key.namespace)
        result.setInt64(4, value: key.id)
        return result
    }

    private static func messageKey(_ id: MessageId) -> ValueBoxKey {
        let key = id.peerId.pgKey
        let result = ValueBoxKey(length: 4 + 8 + 4 + 4)
        result.setInt32(0, value: key.namespace)
        result.setInt64(4, value: key.id)
        result.setInt32(12, value: id.namespace)
        result.setInt32(16, value: id.id)
        return result
    }

    private static func singleKey(_ value: UInt8) -> ValueBoxKey {
        let result = ValueBoxKey(length: 1)
        result.setUInt8(0, value: value)
        return result
    }

    // MARK: Entry ids (also the keys of reactive views)

    public static func logEntryId(kind: PGAntiDeleteLogKind, peerId: PeerId) -> ItemCacheEntryId {
        return ItemCacheEntryId(collectionId: PGAntiDeleteIndexStore.logsCollection(kind), key: PGAntiDeleteIndexStore.peerKey(peerId))
    }

    public static func summaryEntryId(kind: PGAntiDeleteLogKind) -> ItemCacheEntryId {
        return ItemCacheEntryId(collectionId: PGAntiDeleteIndexStore.summariesCollection, key: PGAntiDeleteIndexStore.singleKey(kind.rawValue))
    }

    public static var bookmarksEntryId: ItemCacheEntryId {
        return ItemCacheEntryId(collectionId: PGAntiDeleteIndexStore.bookmarksCollection, key: PGAntiDeleteIndexStore.singleKey(0))
    }

    public static func archivedEntryId(_ id: MessageId) -> ItemCacheEntryId {
        return ItemCacheEntryId(collectionId: PGAntiDeleteIndexStore.archivedCollection, key: PGAntiDeleteIndexStore.messageKey(id))
    }

    // MARK: Read / write (inside a transaction)

    public static func readLog(_ transaction: Transaction, kind: PGAntiDeleteLogKind, peerId: PeerId) -> PGAntiDeletePeerLog {
        guard let entry = transaction.retrieveItemCacheEntry(id: PGAntiDeleteIndexStore.logEntryId(kind: kind, peerId: peerId)) else {
            return PGAntiDeletePeerLog()
        }
        return PGAntiDeletePeerLog(data: entry.data) ?? PGAntiDeletePeerLog()
    }

    static func writeLog(_ transaction: Transaction, kind: PGAntiDeleteLogKind, peerId: PeerId, log: PGAntiDeletePeerLog) {
        let id = PGAntiDeleteIndexStore.logEntryId(kind: kind, peerId: peerId)
        if log.isEmpty {
            transaction.removeItemCacheEntry(id: id)
        } else {
            transaction.putItemCacheEntry(id: id, entry: CodableEntry(data: log.encode()))
        }
    }

    public static func readSummary(_ transaction: Transaction, kind: PGAntiDeleteLogKind) -> PGAntiDeleteSummary {
        guard let entry = transaction.retrieveItemCacheEntry(id: PGAntiDeleteIndexStore.summaryEntryId(kind: kind)) else {
            return PGAntiDeleteSummary()
        }
        return PGAntiDeleteSummary(data: entry.data) ?? PGAntiDeleteSummary()
    }

    static func writeSummary(_ transaction: Transaction, kind: PGAntiDeleteLogKind, summary: PGAntiDeleteSummary) {
        let id = PGAntiDeleteIndexStore.summaryEntryId(kind: kind)
        if summary.peers.isEmpty {
            transaction.removeItemCacheEntry(id: id)
        } else {
            transaction.putItemCacheEntry(id: id, entry: CodableEntry(data: summary.encode()))
        }
    }

    public static func readBookmarks(_ transaction: Transaction) -> PGBookmarkList {
        guard let entry = transaction.retrieveItemCacheEntry(id: PGAntiDeleteIndexStore.bookmarksEntryId) else {
            return PGBookmarkList()
        }
        return PGBookmarkList(data: entry.data) ?? PGBookmarkList()
    }

    static func writeBookmarks(_ transaction: Transaction, list: PGBookmarkList) {
        if list.isEmpty {
            transaction.removeItemCacheEntry(id: PGAntiDeleteIndexStore.bookmarksEntryId)
        } else {
            transaction.putItemCacheEntry(id: PGAntiDeleteIndexStore.bookmarksEntryId, entry: CodableEntry(data: list.encode()))
        }
    }

    /// Bookmarks the list's cap pushed out lose their mark on the message too: a «🔖» that no list
    /// shows would be a bookmark the user can not find.
    static func deactivateBookmarks(_ transaction: Transaction, _ entries: [PGBookmarkEntry], now: Int32) {
        for entry in entries {
            transaction.updateMessage(MessageId(pgKey: entry.message), update: { current in
                let isActive = current.attributes.contains(where: { attribute in
                    return (attribute as? PGBookmarkMessageAttribute)?.isActive == true
                })
                if !isActive {
                    return .skip
                }
                return .update(pgStoreMessage(current, attributes: pgReplacingAttribute(current.attributes, with: PGBookmarkMessageAttribute(title: "", createdAt: now, isActive: false))))
            })
        }
    }

    public static func readArchived(_ transaction: Transaction, id: MessageId) -> PGAntiDeleteArchivedContent? {
        guard let entry = transaction.retrieveItemCacheEntry(id: PGAntiDeleteIndexStore.archivedEntryId(id)) else {
            return nil
        }
        return PGAntiDeleteArchivedContent(data: entry.data)
    }

    static func writeArchived(_ transaction: Transaction, id: MessageId, content: PGAntiDeleteArchivedContent?) {
        let entryId = PGAntiDeleteIndexStore.archivedEntryId(id)
        if let content {
            transaction.putItemCacheEntry(id: entryId, entry: CodableEntry(data: content.encode()))
        } else {
            transaction.removeItemCacheEntry(id: entryId)
        }
    }

    /// Adds entries of one chat and updates the summary. Returns the new summary and what the cap
    /// pushed out (their messages are deleted for real by the caller: nothing lists them anymore).
    @discardableResult
    static func apply(_ transaction: Transaction, kind: PGAntiDeleteLogKind, peerId: PeerId, entries: [PGAntiDeleteLogEntry], summary: inout PGAntiDeleteSummary) -> [PGAntiDeleteLogEntry] {
        var log = PGAntiDeleteIndexStore.readLog(transaction, kind: kind, peerId: peerId)
        let dropped = log.upsert(entries)
        PGAntiDeleteIndexStore.writeLog(transaction, kind: kind, peerId: peerId, log: log)
        summary.update(peer: peerId.pgKey, log: log)
        return dropped
    }

    /// Removes entries of one chat and updates the summary.
    static func remove(_ transaction: Transaction, kind: PGAntiDeleteLogKind, peerId: PeerId, refs: Set<PGAntiDeleteMessageRef>, summary: inout PGAntiDeleteSummary) {
        if refs.isEmpty {
            return
        }
        var log = PGAntiDeleteIndexStore.readLog(transaction, kind: kind, peerId: peerId)
        if log.remove(refs) == 0 {
            return
        }
        PGAntiDeleteIndexStore.writeLog(transaction, kind: kind, peerId: peerId, log: log)
        summary.update(peer: peerId.pgKey, log: log)
    }

    // MARK: Reactive reads (UI)

    public static func summarySignal(postbox: Postbox, kind: PGAntiDeleteLogKind) -> Signal<PGAntiDeleteSummary, NoError> {
        let key = PostboxViewKey.cachedItem(PGAntiDeleteIndexStore.summaryEntryId(kind: kind))
        return postbox.combinedView(keys: [key])
        |> map { views -> PGAntiDeleteSummary in
            guard let view = views.views[key] as? CachedItemView, let value = view.value else {
                return PGAntiDeleteSummary()
            }
            return PGAntiDeleteSummary(data: value.data) ?? PGAntiDeleteSummary()
        }
        |> distinctUntilChanged
    }

    public static func logSignal(postbox: Postbox, kind: PGAntiDeleteLogKind, peerId: PeerId) -> Signal<PGAntiDeletePeerLog, NoError> {
        let key = PostboxViewKey.cachedItem(PGAntiDeleteIndexStore.logEntryId(kind: kind, peerId: peerId))
        return postbox.combinedView(keys: [key])
        |> map { views -> PGAntiDeletePeerLog in
            guard let view = views.views[key] as? CachedItemView, let value = view.value else {
                return PGAntiDeletePeerLog()
            }
            return PGAntiDeletePeerLog(data: value.data) ?? PGAntiDeletePeerLog()
        }
        |> distinctUntilChanged
    }

    public static func bookmarksSignal(postbox: Postbox) -> Signal<PGBookmarkList, NoError> {
        let key = PostboxViewKey.cachedItem(PGAntiDeleteIndexStore.bookmarksEntryId)
        return postbox.combinedView(keys: [key])
        |> map { views -> PGBookmarkList in
            guard let view = views.views[key] as? CachedItemView, let value = view.value else {
                return PGBookmarkList()
            }
            return PGBookmarkList(data: value.data) ?? PGBookmarkList()
        }
        |> distinctUntilChanged
    }
}
