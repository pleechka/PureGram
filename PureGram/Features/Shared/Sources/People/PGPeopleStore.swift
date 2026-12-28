import Foundation
import Postbox
import SwiftSignalKit
import TelegramCore
import PGCore

/// The records of people inside the account's own Postbox (ItemCache), like the anti-delete index:
/// encrypted with the account and removed together with it. Collections 125 and 126 (`PGAntiDeleteIndexStore`
/// has 120–124).
public enum PGPeopleStore {
    private static let recordsCollection: Int8 = 125
    private static let indexCollection: Int8 = 126

    private static func recordEntryId(_ peerId: PeerId) -> ItemCacheEntryId {
        let person = peerId.pgKey
        let key = ValueBoxKey(length: 4 + 8)
        key.setInt32(0, value: person.namespace)
        key.setInt64(4, value: person.id)
        return ItemCacheEntryId(collectionId: PGPeopleStore.recordsCollection, key: key)
    }

    private static var indexEntryId: ItemCacheEntryId {
        let key = ValueBoxKey(length: 1)
        key.setUInt8(0, value: 0)
        return ItemCacheEntryId(collectionId: PGPeopleStore.indexCollection, key: key)
    }

    // MARK: Inside a transaction

    public static func readRecord(_ transaction: Transaction, peerId: PeerId) -> PGPersonRecord {
        return transaction.retrieveItemCacheEntry(id: PGPeopleStore.recordEntryId(peerId)).flatMap { PGPersonRecord(data: $0.data) } ?? PGPersonRecord()
    }

    public static func readIndex(_ transaction: Transaction) -> PGPeopleIndex {
        return transaction.retrieveItemCacheEntry(id: PGPeopleStore.indexEntryId).flatMap { PGPeopleIndex(data: $0.data) } ?? PGPeopleIndex()
    }

    static func update(_ transaction: Transaction, peerId: PeerId, _ f: (inout PGPersonRecord) -> Void) {
        let previous = PGPeopleStore.readRecord(transaction, peerId: peerId)
        var record = previous
        f(&record)
        if record == previous {
            return
        }
        PGPeopleStore.write(transaction, peerId: peerId, record: record)
        var index = PGPeopleStore.readIndex(transaction)
        index.update(peerId.pgKey, record: record)
        PGPeopleStore.write(transaction, index: index)
    }

    private static func write(_ transaction: Transaction, peerId: PeerId, record: PGPersonRecord) {
        let id = PGPeopleStore.recordEntryId(peerId)
        if record.isEmpty {
            transaction.removeItemCacheEntry(id: id)
        } else {
            transaction.putItemCacheEntry(id: id, entry: CodableEntry(data: record.encode()))
        }
    }

    private static func write(_ transaction: Transaction, index: PGPeopleIndex) {
        if index.people.isEmpty {
            transaction.removeItemCacheEntry(id: PGPeopleStore.indexEntryId)
        } else {
            transaction.putItemCacheEntry(id: PGPeopleStore.indexEntryId, entry: CodableEntry(data: index.encode()))
        }
    }

    // MARK: Screens

    public static func recordSignal(postbox: Postbox, peerId: PeerId) -> Signal<PGPersonRecord, NoError> {
        let key = PostboxViewKey.cachedItem(PGPeopleStore.recordEntryId(peerId))
        return postbox.combinedView(keys: [key])
        |> map { views -> PGPersonRecord in
            return (views.views[key] as? CachedItemView)?.value.flatMap { PGPersonRecord(data: $0.data) } ?? PGPersonRecord()
        }
        |> distinctUntilChanged
    }

    public static func indexSignal(postbox: Postbox) -> Signal<PGPeopleIndex, NoError> {
        let key = PostboxViewKey.cachedItem(PGPeopleStore.indexEntryId)
        return postbox.combinedView(keys: [key])
        |> map { views -> PGPeopleIndex in
            return (views.views[key] as? CachedItemView)?.value.flatMap { PGPeopleIndex(data: $0.data) } ?? PGPeopleIndex()
        }
        |> distinctUntilChanged
    }

    /// An empty note removes it.
    public static func setNote(postbox: Postbox, accountId: AccountRecordId, peerId: PeerId, note: String) -> Signal<Never, NoError> {
        PGPeopleNotes.shared.set(note, account: accountId, peerId: peerId)
        return postbox.transaction { transaction -> Void in
            PGPeopleStore.update(transaction, peerId: peerId, { record in
                record.note = note
            })
        }
        |> ignoreValues
    }

    /// Forgets the changes of these people (nil = of everyone); notes stay.
    public static func clearHistory(postbox: Postbox, accountId: AccountRecordId, peerId: PeerId?) -> Signal<Never, NoError> {
        return postbox.transaction { transaction -> Void in
            let people = peerId.map { [$0] } ?? PGPeopleStore.readIndex(transaction).people.keys.map { PeerId(pgKey: $0) }
            for person in people {
                PGPeopleStore.update(transaction, peerId: person, { record in
                    record.removeAllChanges()
                })
            }
        }
        |> ignoreValues
        |> afterCompleted {
            if let basePath = PGAntiDeleteAccounts.shared.basePath(for: accountId) {
                PGPeoplePhotos.remove(basePath: basePath, peerId: peerId)
            }
        }
    }
}

/// The notes in memory: a profile asks for its rows on every layout.
public final class PGPeopleNotes {
    public static let shared = PGPeopleNotes()

    private let notes = Atomic<[AccountRecordId: [PeerId: String]]>(value: [:])

    private init() {
    }

    public func note(account: AccountRecordId, peerId: PeerId) -> String? {
        return self.notes.with { $0[account]?[peerId] }
    }

    func set(_ note: String, account: AccountRecordId, peerId: PeerId) {
        let _ = self.notes.modify { notes in
            var notes = notes
            notes[account, default: [:]][peerId] = note.isEmpty ? nil : note
            return notes
        }
    }

    func load(account: AccountRecordId, postbox: Postbox) {
        let _ = postbox.transaction({ transaction -> [PeerId: String] in
            var result: [PeerId: String] = [:]
            for (person, item) in PGPeopleStore.readIndex(transaction).people where item.hasNote {
                let peerId = PeerId(pgKey: person)
                result[peerId] = PGPeopleStore.readRecord(transaction, peerId: peerId).note
            }
            return result
        }).start(next: { loaded in
            let _ = self.notes.modify { notes in
                var notes = notes
                // A note written meanwhile wins.
                notes[account] = loaded.merging(notes[account] ?? [:], uniquingKeysWith: { _, current in current })
                return notes
            }
        })
    }
}
