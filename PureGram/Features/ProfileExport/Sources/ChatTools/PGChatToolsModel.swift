import Foundation

enum PGChatMessageKind: String, CaseIterable {
    case text
    case photo
    case video
    case videoMessage
    case voiceMessage
    case music
    case gif
    case sticker
    case file
    case poll
    case location
    case other
}

struct PGChatStatisticsRecord {
    var timestamp: Int32
    var authorId: Int64?
    var kind: PGChatMessageKind
    var characters: Int = 0
    var duration: Int = 0
    var bytes: Int64 = 0
    var reactions: Int = 0
    var isForwarded: Bool = false
}

struct PGChatStatistics: Equatable {
    var total = 0
    var kinds: [PGChatMessageKind: Int] = [:]
    var authors: [Int64: Int] = [:]
    var hours = [Int](repeating: 0, count: 24)
    /// Monday first.
    var weekdays = [Int](repeating: 0, count: 7)
    /// Local days since 1970.
    var days: [Int: Int] = [:]
    var characters = 0
    var voiceSeconds = 0
    var videoMessageSeconds = 0
    var bytes: Int64 = 0
    var reactions = 0
    var forwarded = 0
    var firstTimestamp: Int32?
    var lastTimestamp: Int32?

    mutating func add(_ record: PGChatStatisticsRecord, timeZone: TimeZone) {
        self.total += 1
        self.kinds[record.kind, default: 0] += 1
        if let authorId = record.authorId {
            self.authors[authorId, default: 0] += 1
        }
        let local = Int(record.timestamp) + timeZone.secondsFromGMT(for: Date(timeIntervalSince1970: TimeInterval(record.timestamp)))
        let day = Int((Double(local) / 86400.0).rounded(.down))
        self.days[day, default: 0] += 1
        self.hours[(local - day * 86400) / 3600] += 1
        self.weekdays[((day + 3) % 7 + 7) % 7] += 1
        self.characters += record.characters
        switch record.kind {
        case .voiceMessage:
            self.voiceSeconds += record.duration
        case .videoMessage:
            self.videoMessageSeconds += record.duration
        default:
            break
        }
        self.bytes += record.bytes
        self.reactions += record.reactions
        if record.isForwarded {
            self.forwarded += 1
        }
        self.firstTimestamp = min(self.firstTimestamp ?? record.timestamp, record.timestamp)
        self.lastTimestamp = max(self.lastTimestamp ?? record.timestamp, record.timestamp)
    }

    var averagePerDay: Double {
        guard let first = self.days.keys.min(), let last = self.days.keys.max() else {
            return 0.0
        }
        return Double(self.total) / Double(last - first + 1)
    }

    var busiestDay: (day: Int, count: Int)? {
        return self.days.max(by: { ($0.value, $1.key) < ($1.value, $0.key) }).map { (day: $0.key, count: $0.value) }
    }

    var busiestHour: Int? {
        return self.total == 0 ? nil : self.hours.firstIndex(of: self.hours.max() ?? 0)
    }

    var busiestWeekday: Int? {
        return self.total == 0 ? nil : self.weekdays.firstIndex(of: self.weekdays.max() ?? 0)
    }

    var sortedKinds: [(kind: PGChatMessageKind, count: Int)] {
        return PGChatMessageKind.allCases.compactMap { kind in
            return self.kinds[kind].map { (kind: kind, count: $0) }
        }.sorted(by: { $0.count > $1.count })
    }

    func topAuthors(_ limit: Int) -> [(id: Int64, count: Int)] {
        return self.authors.sorted(by: { ($0.value, $1.key) > ($1.value, $0.key) }).prefix(limit).map { (id: $0.key, count: $0.value) }
    }

    static func percent(_ count: Int, of total: Int) -> Int {
        return total == 0 ? 0 : Int((Double(count) * 100.0 / Double(total)).rounded())
    }
}

/// Two files are the same when it is one file sent twice, or when size, resolution, length and the preview match.
struct PGDuplicateItem: Equatable {
    struct Fingerprint: Hashable {
        var isVideo: Bool
        var width: Int
        var height: Int
        var bytes: Int64
        var duration: Int
        var preview: Data?
    }

    var messageId: Int32
    var timestamp: Int32
    var mediaId: Int64
    var fingerprint: Fingerprint
    var canDelete: Bool
}

struct PGDuplicateGroup: Equatable {
    /// Oldest first; the first one stays.
    var items: [PGDuplicateItem]

    var original: PGDuplicateItem {
        return self.items[0]
    }

    var removable: [PGDuplicateItem] {
        return self.items.dropFirst().filter { $0.canDelete }
    }

    var savedBytes: Int64 {
        return self.removable.reduce(0, { $0 + $1.fingerprint.bytes })
    }
}

struct PGDuplicateFinder {
    private var groups: [[PGDuplicateItem]] = []
    private var groupByMedia: [Int64: Int] = [:]
    private var groupByFingerprint: [PGDuplicateItem.Fingerprint: Int] = [:]
    private var knownMessages = Set<Int32>()

    private(set) var scanned = 0

    mutating func add(_ item: PGDuplicateItem) {
        if !self.knownMessages.insert(item.messageId).inserted {
            return
        }
        self.scanned += 1
        let isComparable = item.fingerprint.bytes > 0 && (item.fingerprint.preview != nil || item.fingerprint.isVideo)
        let index: Int
        if let known = self.groupByMedia[item.mediaId] ?? (isComparable ? self.groupByFingerprint[item.fingerprint] : nil) {
            index = known
            self.groups[index].append(item)
        } else {
            index = self.groups.count
            self.groups.append([item])
        }
        self.groupByMedia[item.mediaId] = index
        if isComparable {
            self.groupByFingerprint[item.fingerprint] = index
        }
    }

    mutating func remove(_ messageIds: Set<Int32>) {
        for index in self.groups.indices {
            self.groups[index].removeAll(where: { messageIds.contains($0.messageId) })
        }
    }

    /// Newest finds first.
    var duplicates: [PGDuplicateGroup] {
        return self.groups.filter { $0.count > 1 }.map { items in
            return PGDuplicateGroup(items: items.sorted(by: { ($0.timestamp, $0.messageId) < ($1.timestamp, $1.messageId) }))
        }.sorted(by: { ($0.items.last?.messageId ?? 0) > ($1.items.last?.messageId ?? 0) })
    }
}

enum PGMessageIdInput {
    static func parse(_ text: String) -> Int32? {
        var value = text.trimmingCharacters(in: .whitespacesAndNewlines)
        if value.hasPrefix("#") {
            value.removeFirst()
        }
        guard let id = Int32(value), id > 0 else {
            return nil
        }
        return id
    }
}
