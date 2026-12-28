import Foundation
import SwiftSignalKit
import Postbox
import TelegramCore
import PGCore

// Fake gifts: local copies of any gift, shown only on the user's own profile and only on this
// device. Nothing goes to the server.
//
// Storage is per account: `<account>/puregram/fake-gifts.json` (versioned Codable), next to the
// account's own data, so it leaves with the account. The file is read on this class's queue, and
// only while the feature is on. What the profile shows is kept in memory already resolved (sender
// peers looked up once per change), so a gift list push only concatenates.

enum PGFakeGiftsSettings {
    static let isEnabled = PGSetting<Bool>("fakeGifts.isEnabled", default: false)

    static func declare() {
        let _ = PGFakeGiftsSettings.isEnabled
    }
}

/// One fake gift as stored. The gift itself is kept as it was copied; what the profile shows
/// (owner = you, the original-info line of a collectible) is derived when it is resolved.
struct PGFakeGiftRecord: Codable, Equatable {
    var localId: Int64
    var gift: StarGift
    var fromPeer: PGPeerKey?
    var nameHidden: Bool
    var date: Int32
    var text: String?
    var entities: [MessageTextEntity]?
    var savedToProfile: Bool
    var pinnedToTop: Bool
    var number: Int32?
    /// When the gift's media was last refreshed from the server (file references expire).
    var refreshedAt: Int32
}

private struct PGFakeGiftsFile: Codable {
    var version: Int
    var nextLocalId: Int64
    var items: [PGFakeGiftRecord]
}

final class PGFakeGiftsStore {
    static let shared = PGFakeGiftsStore()

    private static let refreshInterval: Int32 = 24 * 60 * 60

    private final class AccountEntry {
        let id: AccountRecordId
        let peerId: PeerId
        let fileURL: URL
        weak var postbox: Postbox?
        var records: [PGFakeGiftRecord]?
        var nextLocalId: Int64 = -1
        var refreshStarted = false
        let resolveDisposable = MetaDisposable()

        init(id: AccountRecordId, peerId: PeerId, basePath: String, postbox: Postbox) {
            self.id = id
            self.peerId = peerId
            self.fileURL = URL(fileURLWithPath: basePath).appendingPathComponent("puregram", isDirectory: true).appendingPathComponent("fake-gifts.json")
            self.postbox = postbox
        }
    }

    private let queue = Queue(name: "org.puregram.fakeGifts", qos: .utility)
    /// Queue only.
    private var entries: [PeerId: AccountEntry] = [:]

    private let lock = PGProfileExportLock()
    /// What the profile shows, per account peer. Read on the main thread on every gift list push.
    private var resolved: [PeerId: [ProfileGiftsContext.State.StarGift]] = [:]
    private var recordSnapshots: [PeerId: [PGFakeGiftRecord]] = [:]

    private let changesPipe = ValuePipe<PeerId>()

    private init() {
    }

    // MARK: - Reading (any thread)

    func resolvedGifts(accountPeerId: PeerId) -> [ProfileGiftsContext.State.StarGift] {
        return self.lock.withLock {
            return self.resolved[accountPeerId] ?? []
        }
    }

    func records(accountPeerId: PeerId) -> [PGFakeGiftRecord] {
        return self.lock.withLock {
            return self.recordSnapshots[accountPeerId] ?? []
        }
    }

    /// Current records first, then every change of this account's list.
    func recordsSignal(accountPeerId: PeerId) -> Signal<[PGFakeGiftRecord], NoError> {
        return .single(self.records(accountPeerId: accountPeerId))
        |> then(self.changesPipe.signal()
        |> filter { $0 == accountPeerId }
        |> map { [weak self] _ -> [PGFakeGiftRecord] in
            return self?.records(accountPeerId: accountPeerId) ?? []
        })
    }

    /// The local id when `reference` points at one of this account's fake gifts.
    static func localId(of reference: StarGiftReference?, accountPeerId: PeerId) -> Int64? {
        guard let reference = reference, case let .peer(peerId, id) = reference, peerId == accountPeerId, id < 0 else {
            return nil
        }
        return id
    }

    // MARK: - Accounts

    /// `PGAccountHooks.accountWillStart` (the thread that creates the account).
    func accountWillStart(_ start: PGAccountStartContext) {
        if start.isSupplementary || PGCore.environment?.process.isApp != true {
            return
        }
        let entry = AccountEntry(id: start.id, peerId: start.peerId, basePath: start.basePath, postbox: start.postbox)
        self.queue.async {
            self.entries[start.peerId] = entry
            if PGFakeGiftsSettings.isEnabled.value {
                self.load(entry)
            }
        }
    }

    func accountWillBeRemoved(_ id: AccountRecordId) {
        self.queue.async {
            guard let (peerId, entry) = self.entries.first(where: { $0.value.id == id }) else {
                return
            }
            entry.resolveDisposable.dispose()
            self.entries.removeValue(forKey: peerId)
            self.lock.withLock {
                self.resolved.removeValue(forKey: peerId)
                self.recordSnapshots.removeValue(forKey: peerId)
            }
        }
    }

    /// The feature was turned on or off. Off: nothing is read or kept in memory (the files stay —
    /// "Delete all" deletes them).
    func setEnabled(_ enabled: Bool) {
        self.queue.async {
            for (_, entry) in self.entries {
                if enabled {
                    self.load(entry)
                } else {
                    entry.resolveDisposable.set(nil)
                    entry.records = nil
                }
            }
            if !enabled {
                let peerIds = Array(self.entries.keys)
                self.lock.withLock {
                    self.resolved.removeAll()
                    self.recordSnapshots.removeAll()
                }
                for peerId in peerIds {
                    self.changesPipe.putNext(peerId)
                }
                Queue.mainQueue().async {
                    PGFakeGiftsPendingPoints.storeDidChange()
                }
            }
        }
    }

    // MARK: - Changes

    /// Adds a copy of a gift to the account's profile. `completion` on the main thread.
    func add(accountPeerId: PeerId, gift: StarGift, fromPeer: PeerId?, nameHidden: Bool, date: Int32, text: String?, entities: [MessageTextEntity]?, number: Int32?, completion: @escaping (Int64?) -> Void) {
        self.queue.async {
            guard let entry = self.entries[accountPeerId] else {
                Queue.mainQueue().async {
                    completion(nil)
                }
                return
            }
            if entry.records == nil {
                self.readFile(entry)
            }
            var records = entry.records ?? []
            let localId = entry.nextLocalId
            entry.nextLocalId = min(localId - 1, -1)
            let record = PGFakeGiftRecord(localId: localId, gift: gift, fromPeer: fromPeer?.pgKey, nameHidden: nameHidden, date: date, text: text, entities: entities, savedToProfile: true, pinnedToTop: false, number: number, refreshedAt: Int32(Date().timeIntervalSince1970))
            records.insert(record, at: 0)
            self.commit(entry, records: records)
            Queue.mainQueue().async {
                completion(localId)
            }
        }
    }

    /// Hide / pin from the profile: the shown list changes at once (the profile pushes
    /// its state right after the action), the file follows on the queue.
    func updateFlags(accountPeerId: PeerId, localId: Int64, savedToProfile: Bool?, pinnedToTop: Bool?) {
        self.lock.withLock {
            if var gifts = self.resolved[accountPeerId], let index = gifts.firstIndex(where: { PGFakeGiftsStore.localId(of: $0.reference, accountPeerId: accountPeerId) == localId }) {
                var gift = gifts[index]
                if let savedToProfile = savedToProfile {
                    gift = gift.withSavedToProfile(savedToProfile)
                }
                if let pinnedToTop = pinnedToTop {
                    gift = gift.withPinnedToTop(pinnedToTop)
                }
                gifts[index] = gift
                self.resolved[accountPeerId] = gifts
            }
        }
        self.update(accountPeerId: accountPeerId, localId: localId, { record in
            if let savedToProfile = savedToProfile {
                record.savedToProfile = savedToProfile
            }
            if let pinnedToTop = pinnedToTop {
                record.pinnedToTop = pinnedToTop
            }
        })
    }

    func update(accountPeerId: PeerId, localId: Int64, _ transform: @escaping (inout PGFakeGiftRecord) -> Void) {
        self.queue.async {
            guard let entry = self.entries[accountPeerId], var records = entry.records, let index = records.firstIndex(where: { $0.localId == localId }) else {
                return
            }
            transform(&records[index])
            records[index].localId = localId
            self.commit(entry, records: records)
        }
    }

    func remove(accountPeerId: PeerId, localId: Int64) {
        self.queue.async {
            guard let entry = self.entries[accountPeerId], var records = entry.records else {
                return
            }
            records.removeAll(where: { $0.localId == localId })
            self.commit(entry, records: records)
        }
    }

    /// Deletes the account's fake gifts and their file.
    func removeAll(accountPeerId: PeerId) {
        self.queue.async {
            guard let entry = self.entries[accountPeerId] else {
                return
            }
            entry.records = []
            try? FileManager.default.removeItem(at: entry.fileURL)
            self.publish(entry, records: [], gifts: [])
        }
    }

    // MARK: - Media refresh

    /// File references in a stored gift expire. Once per session per account (while the own
    /// profile's gifts are shown), plain gifts older than a day get fresh media from the gift catalog
    /// cached on the device. Nothing is asked from the server: «nothing is sent» is the feature's
    /// promise, and a request by slug told the server which collectibles the user hangs on himself.
    /// A collectible keeps the media it was copied with (already downloaded files stay in the cache).
    func refreshIfNeeded(account: Account) {
        let accountPeerId = account.peerId
        self.queue.async { [self] in
            guard let entry = self.entries[accountPeerId], !entry.refreshStarted, let records = entry.records, !records.isEmpty else {
                return
            }
            entry.refreshStarted = true
            let now = Int32(Date().timeIntervalSince1970)
            let hasStaleGeneric = records.contains { record in
                if case .generic = record.gift {
                    return now - record.refreshedAt > PGFakeGiftsStore.refreshInterval
                }
                return false
            }
            if !hasStaleGeneric {
                return
            }
            let engine = TelegramEngine(account: account)
            let _ = (engine.payments.cachedStarGifts()
            |> take(1)
            |> deliverOn(self.queue)).start(next: { [weak self] catalog in
                guard let self = self, let entry = self.entries[accountPeerId], var records = entry.records else {
                    return
                }
                var catalogById: [Int64: StarGift] = [:]
                for gift in catalog ?? [] {
                    if case let .generic(generic) = gift {
                        catalogById[generic.id] = gift
                    }
                }
                var changed = false
                for index in records.indices where now - records[index].refreshedAt > PGFakeGiftsStore.refreshInterval {
                    if case let .generic(generic) = records[index].gift, let fresh = catalogById[generic.id] {
                        records[index].gift = fresh
                        records[index].refreshedAt = now
                        changed = true
                    }
                }
                if changed {
                    self.commit(entry, records: records)
                }
            })
        }
    }

    // MARK: - Private (queue)

    private func load(_ entry: AccountEntry) {
        if entry.records == nil {
            self.readFile(entry)
        }
        self.resolve(entry)
    }

    private func readFile(_ entry: AccountEntry) {
        var records: [PGFakeGiftRecord] = []
        if let data = try? Data(contentsOf: entry.fileURL), let file = try? JSONDecoder().decode(PGFakeGiftsFile.self, from: data), file.version == 1 {
            records = file.items
            entry.nextLocalId = min(file.nextLocalId, (records.map { $0.localId }.min() ?? 0) - 1, -1)
        }
        entry.records = records
    }

    private func writeFile(_ entry: AccountEntry) {
        let file = PGFakeGiftsFile(version: 1, nextLocalId: entry.nextLocalId, items: entry.records ?? [])
        guard let data = try? JSONEncoder().encode(file) else {
            return
        }
        try? FileManager.default.createDirectory(at: entry.fileURL.deletingLastPathComponent(), withIntermediateDirectories: true, attributes: nil)
        try? data.write(to: entry.fileURL, options: .atomic)
    }

    private func commit(_ entry: AccountEntry, records: [PGFakeGiftRecord]) {
        entry.records = records
        self.writeFile(entry)
        self.resolve(entry)
    }

    /// Looks the senders up once and publishes what the profile shows.
    private func resolve(_ entry: AccountEntry) {
        guard let records = entry.records else {
            return
        }
        guard PGFakeGiftsSettings.isEnabled.value, let postbox = entry.postbox else {
            self.publish(entry, records: records, gifts: [])
            return
        }
        let accountPeerId = entry.peerId
        let senderIds = Set(records.compactMap { $0.fromPeer.map(PeerId.init(pgKey:)) })
        entry.resolveDisposable.set((postbox.transaction { transaction -> [PeerId: EnginePeer] in
            var peers: [PeerId: EnginePeer] = [:]
            for peerId in senderIds {
                if let peer = transaction.getPeer(peerId) {
                    peers[peerId] = EnginePeer(peer)
                }
            }
            return peers
        }
        |> deliverOn(self.queue)).start(next: { [weak self, weak entry] peers in
            guard let self = self, let entry = entry, entry.records == records else {
                return
            }
            let gifts = records.map { PGFakeGiftsStore.profileGift($0, accountPeerId: accountPeerId, peers: peers) }
            self.publish(entry, records: records, gifts: gifts)
        }))
    }

    private func publish(_ entry: AccountEntry, records: [PGFakeGiftRecord], gifts: [ProfileGiftsContext.State.StarGift]) {
        let peerId = entry.peerId
        self.lock.withLock {
            self.resolved[peerId] = gifts
            self.recordSnapshots[peerId] = records
        }
        self.changesPipe.putNext(peerId)
        Queue.mainQueue().async {
            PGFakeGiftsPendingPoints.storeDidChange()
        }
    }

    /// What the profile shows for a record: a collectible is owned by you and its original-info line
    /// names the chosen sender, date and caption.
    static func profileGift(_ record: PGFakeGiftRecord, accountPeerId: PeerId, peers: [PeerId: EnginePeer]) -> ProfileGiftsContext.State.StarGift {
        let fromPeerId = record.fromPeer.map(PeerId.init(pgKey:))
        let fromPeer = fromPeerId.flatMap { peers[$0] }
        var gift = record.gift
        if case let .unique(uniqueGift) = gift {
            var attributes = uniqueGift.attributes.filter { attribute in
                if case .originalInfo = attribute {
                    return false
                }
                return true
            }
            attributes.append(.originalInfo(senderPeerId: record.nameHidden ? nil : fromPeerId, recipientPeerId: accountPeerId, date: record.date, text: record.text, entities: record.entities))
            gift = .unique(StarGift.UniqueGift(
                id: uniqueGift.id,
                giftId: uniqueGift.giftId,
                title: uniqueGift.title,
                number: uniqueGift.number,
                slug: uniqueGift.slug,
                owner: .peerId(accountPeerId),
                attributes: attributes,
                availability: uniqueGift.availability,
                giftAddress: nil,
                resellAmounts: nil,
                resellForTonOnly: false,
                releasedBy: uniqueGift.releasedBy,
                valueAmount: uniqueGift.valueAmount,
                valueCurrency: uniqueGift.valueCurrency,
                valueUsdAmount: uniqueGift.valueUsdAmount,
                flags: uniqueGift.flags,
                themePeerId: nil,
                peerColor: uniqueGift.peerColor,
                hostPeerId: nil,
                minOfferStars: nil,
                craftChancePermille: nil
            ))
        }
        return ProfileGiftsContext.State.StarGift(
            gift: gift,
            reference: .peer(peerId: accountPeerId, id: record.localId),
            fromPeer: record.nameHidden ? nil : fromPeer,
            date: record.date,
            text: record.text,
            entities: record.entities,
            nameHidden: record.nameHidden,
            savedToProfile: record.savedToProfile,
            pinnedToTop: record.pinnedToTop,
            convertStars: nil,
            canUpgrade: false,
            canExportDate: nil,
            upgradeStars: nil,
            transferStars: nil,
            canTransferDate: nil,
            canResaleDate: nil,
            collectionIds: nil,
            prepaidUpgradeHash: nil,
            upgradeSeparate: false,
            dropOriginalDetailsStars: nil,
            number: record.number,
            isRefunded: false,
            canCraftAt: nil
        )
    }
}
