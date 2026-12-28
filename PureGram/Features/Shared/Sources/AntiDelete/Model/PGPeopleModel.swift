import Foundation
import PGCore

// What the contact card remembers about a person: earlier names, usernames, photos and phone numbers, and
// the user's note. One record per person plus an index over all of them. Pure model; the Postbox side is
// PGPeopleStore.

public enum PGPersonChangeKind: UInt8, CaseIterable {
    case name = 0
    case username = 1
    /// `old` and `new` are the photos' ids.
    case photo = 2
    case phone = 3
}

public struct PGPersonChange: Equatable {
    public var kind: PGPersonChangeKind
    /// When this device learned about it.
    public var time: Int32
    public var old: String
    /// Empty = gone (the photo was removed, the account was deleted).
    public var new: String
    /// The name of a contact: Telegram shows the name the user gave them, so the user changed it.
    public var isOwn: Bool

    public init(kind: PGPersonChangeKind, time: Int32, old: String, new: String, isOwn: Bool = false) {
        self.kind = kind
        self.time = time
        self.old = old
        self.new = new
        self.isOwn = isOwn
    }
}

public struct PGPersonRecord: Equatable {
    public static let maximumCount = 200
    /// Telegram sometimes answers with an older version of a person and then with the current one: a change
    /// taken back this soon was never made by the person.
    public static let flickerInterval: Int32 = 10 * 60
    private static let formatVersion: UInt8 = 1

    /// Oldest first.
    public private(set) var changes: [PGPersonChange]
    public var note: String

    public init(changes: [PGPersonChange] = [], note: String = "") {
        self.changes = changes
        self.note = note
    }

    public var isEmpty: Bool {
        return self.changes.isEmpty && self.note.isEmpty
    }

    public mutating func add(_ change: PGPersonChange) {
        if change.old == change.new {
            return
        }
        if let index = self.changes.lastIndex(where: { $0.kind == change.kind }) {
            let last = self.changes[index]
            if last.old == change.new && last.new == change.old && change.time - last.time < PGPersonRecord.flickerInterval {
                self.changes.remove(at: index)
                return
            }
        }
        self.changes.append(change)
        if self.changes.count > PGPersonRecord.maximumCount {
            self.changes.removeFirst(self.changes.count - PGPersonRecord.maximumCount)
        }
    }

    public mutating func removeAllChanges() {
        self.changes = []
    }

    public func newestFirst(_ kind: PGPersonChangeKind) -> [PGPersonChange] {
        return self.changes.reversed().filter { $0.kind == kind }
    }

    /// What others changed in this time, one change per kind: from the first old value to the last new one.
    public func summary(from: Int32, to: Int32) -> [PGPersonChange] {
        var result: [PGPersonChange] = []
        for kind in PGPersonChangeKind.allCases {
            let changes = self.changes.filter { $0.kind == kind && !$0.isOwn && $0.time >= from && $0.time <= to }
            guard let first = changes.first, var merged = changes.last else {
                continue
            }
            merged.old = first.old
            if merged.old != merged.new {
                result.append(merged)
            }
        }
        return result
    }

    public func encode() -> Data {
        var writer = PGBinaryWriter()
        writer.writeUInt8(PGPersonRecord.formatVersion)
        writer.writeString(self.note)
        writer.writeUInt32(UInt32(clamping: self.changes.count))
        for change in self.changes {
            writer.writeUInt8(change.kind.rawValue)
            writer.writeBool(change.isOwn)
            writer.writeInt32(change.time)
            writer.writeString(change.old)
            writer.writeString(change.new)
        }
        return writer.data
    }

    public init?(data: Data) {
        var reader = PGBinaryReader(data)
        guard let version = reader.readUInt8(), version == PGPersonRecord.formatVersion, let note = reader.readString(), let count = reader.readUInt32() else {
            return nil
        }
        var changes: [PGPersonChange] = []
        for _ in 0 ..< count {
            guard let rawKind = reader.readUInt8(), let isOwn = reader.readBool(), let time = reader.readInt32(), let old = reader.readString(), let new = reader.readString() else {
                return nil
            }
            // A kind of a newer version is skipped.
            if let kind = PGPersonChangeKind(rawValue: rawKind) {
                changes.append(PGPersonChange(kind: kind, time: time, old: old, new: new, isOwn: isOwn))
            }
        }
        self.init(changes: changes, note: note)
    }
}

/// Who has a record: the time of the last change and whether there is a note.
public struct PGPeopleIndex: Equatable {
    public struct Item: Equatable {
        /// 0 = only a note.
        public var lastTime: Int32
        public var hasNote: Bool
    }

    private static let formatVersion: UInt8 = 1

    public private(set) var people: [PGPeerKey: Item]

    public init(people: [PGPeerKey: Item] = [:]) {
        self.people = people
    }

    public mutating func update(_ person: PGPeerKey, record: PGPersonRecord) {
        if record.isEmpty {
            self.people.removeValue(forKey: person)
        } else {
            self.people[person] = Item(lastTime: record.changes.last?.time ?? 0, hasNote: !record.note.isEmpty)
        }
    }

    /// The last changed first; those with a note only are at the end.
    public var sorted: [(person: PGPeerKey, item: Item)] {
        return self.people.map { (person: $0.key, item: $0.value) }.sorted(by: { lhs, rhs in
            if lhs.item.lastTime != rhs.item.lastTime {
                return lhs.item.lastTime > rhs.item.lastTime
            }
            return lhs.person < rhs.person
        })
    }

    public func encode() -> Data {
        var writer = PGBinaryWriter()
        writer.writeUInt8(PGPeopleIndex.formatVersion)
        writer.writeUInt32(UInt32(clamping: self.people.count))
        for (person, item) in self.people {
            writer.writeInt32(person.namespace)
            writer.writeInt64(person.id)
            writer.writeInt32(item.lastTime)
            writer.writeBool(item.hasNote)
        }
        return writer.data
    }

    public init?(data: Data) {
        var reader = PGBinaryReader(data)
        guard let version = reader.readUInt8(), version == PGPeopleIndex.formatVersion, let count = reader.readUInt32() else {
            return nil
        }
        var people: [PGPeerKey: Item] = [:]
        for _ in 0 ..< count {
            guard let namespace = reader.readInt32(), let id = reader.readInt64(), let lastTime = reader.readInt32(), let hasNote = reader.readBool() else {
                return nil
            }
            if let person = PGPeerKey(namespace: namespace, id: id) {
                people[person] = Item(lastTime: lastTime, hasNote: hasNote)
            }
        }
        self.init(people: people)
    }
}

// MARK: - «Пока вас не было»

/// The time the user was away, by the app's own records.
public struct PGAwayPeriod: Equatable {
    public let from: Int32
    public let to: Int32

    public init(from: Int32, to: Int32) {
        self.from = from
        self.to = to
    }

    /// nil when the user was not away long enough, or the clock was set back.
    public init?(leftAt: Int32, returnedAt: Int32, minimum: Int32) {
        if leftAt <= 0 || returnedAt - leftAt < minimum {
            return nil
        }
        self.init(from: leftAt, to: returnedAt)
    }
}
