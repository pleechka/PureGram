import Foundation
import PGCore

// «Удалённые сообщения»: what the merged list of deleted messages shows, in which order, and how its search
// reads a query. Pure model: the list itself is in PGAntiDelete (PGDeletedFeed).

/// The kinds of chats the list can hide.
public enum PGDeletedFeedChatKind: String, CaseIterable {
    case privateChat
    case group
    case channel
    case bot
    case secretChat
}

/// What a deleted message is, by its media; a caption does not make a photo a text.
public enum PGDeletedFeedMessageKind: String, CaseIterable {
    case text
    case photo
    case video
    case round
    case voice
    /// Files and music.
    case file
    /// Stickers and GIFs.
    case sticker
    /// «Someone joined the group» and the like.
    case service
    /// Polls, locations, contacts…
    case other
}

public enum PGDeletedFeedSender: String, CaseIterable {
    case everyone
    case others
    case own
}

/// How far back the list goes, by the time of deletion.
public enum PGDeletedFeedPeriod: String, CaseIterable {
    case all
    case day
    case week
    case month

    public var seconds: Int32? {
        switch self {
        case .all:
            return nil
        case .day:
            return 24 * 60 * 60
        case .week:
            return 7 * 24 * 60 * 60
        case .month:
            return 30 * 24 * 60 * 60
        }
    }
}

public enum PGDeletedFeedSort: String, CaseIterable {
    /// By the time of deletion.
    case deletion
    /// By the time the message was sent.
    case sent
    /// Chat after chat, a chat's messages together.
    case chat
}

/// What the filters need to know about a chat.
public struct PGDeletedFeedChat: Equatable {
    public var peer: PGPeerKey
    /// The person of a secret chat: lists of chats name the person.
    public var person: PGPeerKey?
    public var kind: PGDeletedFeedChatKind
    public var isMuted: Bool
    public var isArchived: Bool
    /// Only for chats with people: the person is in the contacts.
    public var isContact: Bool

    public init(peer: PGPeerKey, person: PGPeerKey? = nil, kind: PGDeletedFeedChatKind, isMuted: Bool, isArchived: Bool, isContact: Bool) {
        self.peer = peer
        self.person = person
        self.kind = kind
        self.isMuted = isMuted
        self.isArchived = isArchived
        self.isContact = isContact
    }
}

/// The filters and the order of the list, as the settings say.
public struct PGDeletedFeedFilter: Equatable {
    public var chatKinds: Set<PGDeletedFeedChatKind>
    public var showsMuted: Bool
    public var showsArchived: Bool
    public var showsNonContacts: Bool
    /// When not empty, only these chats are shown, whatever the switches above say.
    public var onlyPeers: Set<PGPeerKey>
    public var hiddenPeers: Set<PGPeerKey>
    public var sender: PGDeletedFeedSender
    public var period: PGDeletedFeedPeriod
    public var messageKinds: Set<PGDeletedFeedMessageKind>
    public var sort: PGDeletedFeedSort
    /// The newest at the bottom, where the screen opens, as in a chat.
    public var newestFirst: Bool

    public init(
        chatKinds: Set<PGDeletedFeedChatKind> = Set(PGDeletedFeedChatKind.allCases),
        showsMuted: Bool = true,
        showsArchived: Bool = true,
        showsNonContacts: Bool = true,
        onlyPeers: Set<PGPeerKey> = [],
        hiddenPeers: Set<PGPeerKey> = [],
        sender: PGDeletedFeedSender = .everyone,
        period: PGDeletedFeedPeriod = .all,
        messageKinds: Set<PGDeletedFeedMessageKind> = Set(PGDeletedFeedMessageKind.allCases),
        sort: PGDeletedFeedSort = .deletion,
        newestFirst: Bool = true
    ) {
        self.chatKinds = chatKinds
        self.showsMuted = showsMuted
        self.showsArchived = showsArchived
        self.showsNonContacts = showsNonContacts
        self.onlyPeers = onlyPeers
        self.hiddenPeers = hiddenPeers
        self.sender = sender
        self.period = period
        self.messageKinds = messageKinds
        self.sort = sort
        self.newestFirst = newestFirst
    }

    /// Something is left out (the order hides nothing).
    public var hidesAnything: Bool {
        var everything = PGDeletedFeedFilter()
        everything.sort = self.sort
        everything.newestFirst = self.newestFirst
        return self != everything
    }

    /// The filters look at the messages themselves, not only at the index.
    public var looksAtMessages: Bool {
        return self.messageKinds.count != PGDeletedFeedMessageKind.allCases.count
    }

    public func allows(_ chat: PGDeletedFeedChat) -> Bool {
        func contains(_ peers: Set<PGPeerKey>) -> Bool {
            if peers.contains(chat.peer) {
                return true
            }
            if let person = chat.person {
                return peers.contains(person)
            }
            return false
        }
        if contains(self.hiddenPeers) {
            return false
        }
        if !self.onlyPeers.isEmpty {
            return contains(self.onlyPeers)
        }
        if !self.chatKinds.contains(chat.kind) {
            return false
        }
        if chat.isMuted && !self.showsMuted {
            return false
        }
        if chat.isArchived && !self.showsArchived {
            return false
        }
        switch chat.kind {
        case .privateChat, .secretChat:
            return chat.isContact || self.showsNonContacts
        case .group, .channel, .bot:
            return true
        }
    }

    public func allows(deletedAt: Int32, isOutgoing: Bool, now: Int32) -> Bool {
        if let seconds = self.period.seconds, deletedAt < now - seconds {
            return false
        }
        switch self.sender {
        case .everyone:
            return true
        case .others:
            return !isOutgoing
        case .own:
            return isOutgoing
        }
    }

    /// The place of a message in the list: greater is lower on the screen, the greatest is at the bottom,
    /// where the screen opens. Messages with equal keys go by their ids. `chatTime` is the time of the
    /// chat's last deletion.
    public func orderKey(deletedAt: Int32, sentAt: Int32, chatTime: Int32) -> Int64 {
        func major(_ time: Int32) -> Int64 {
            let time = max(0, time)
            return Int64(self.newestFirst ? time : Int32.max - time) << 32
        }
        switch self.sort {
        case .deletion:
            return major(deletedAt) | Int64(max(0, sentAt))
        case .sent:
            return major(sentAt)
        case .chat:
            return major(chatTime) | Int64(max(0, sentAt))
        }
    }
}

// MARK: - Search

/// The buttons under the search field.
public enum PGDeletedFeedScope: String, CaseIterable {
    case photo
    case video
    case round
    case voice
    case file
    case sticker
    case link
    case text

    public func matches(kind: PGDeletedFeedMessageKind, hasLink: Bool) -> Bool {
        switch self {
        case .photo:
            return kind == .photo
        case .video:
            return kind == .video
        case .round:
            return kind == .round
        case .voice:
            return kind == .voice
        case .file:
            return kind == .file
        case .sticker:
            return kind == .sticker
        case .link:
            return hasLink
        case .text:
            return kind == .text
        }
    }
}

/// Days a query can name: «сегодня», «вчера», «25.12», «25.12.2026», «2026-12-25», «25 декабря», «декабрь 2026».
public struct PGDeletedFeedDates {
    private let calendar: Calendar
    private let today: String
    private let yesterday: String
    private let now: Date

    /// `calendar` has the language of the query in its locale.
    public init(calendar: Calendar, today: String, yesterday: String, now: Date) {
        self.calendar = calendar
        self.today = pgDeletedFeedFolded(today)
        self.yesterday = pgDeletedFeedFolded(yesterday)
        self.now = now
    }

    /// The first date among `words` (folded): its days as a time range, and the words without it.
    func date(in words: [String]) -> (range: Range<Int32>, rest: [String])? {
        for index in 0 ..< words.count {
            if let range = self.day(words[index]) {
                var rest = words
                rest.remove(at: index)
                return (range, rest)
            }
            guard let month = self.month(words[index]) else {
                continue
            }
            var used = [index]
            var day: Int?
            var year: Int?
            // «25 декабря» and «декабря 25».
            if index > 0, let value = Int(words[index - 1]), (1 ... 31).contains(value) {
                day = value
                used.append(index - 1)
            }
            if index + 1 < words.count, let value = Int(words[index + 1]) {
                if (1970 ... 2100).contains(value) {
                    year = value
                    used.append(index + 1)
                } else if day == nil, (1 ... 31).contains(value) {
                    day = value
                    used.append(index + 1)
                    if index + 2 < words.count, let value = Int(words[index + 2]), (1970 ... 2100).contains(value) {
                        year = value
                        used.append(index + 2)
                    }
                }
            }
            if let range = self.range(day: day, month: month, year: year) {
                return (range, words.enumerated().filter { !used.contains($0.offset) }.map { $0.element })
            }
        }
        return nil
    }

    private func day(_ word: String) -> Range<Int32>? {
        if word == self.today {
            return self.range(from: self.now, component: .day)
        }
        if word == self.yesterday {
            guard let date = self.calendar.date(byAdding: .day, value: -1, to: self.now) else {
                return nil
            }
            return self.range(from: date, component: .day)
        }
        let separators = CharacterSet(charactersIn: "./-")
        let parts = word.components(separatedBy: separators)
        if parts.count < 2 || parts.count > 3 || parts.contains(where: { $0.isEmpty || $0.count > 4 }) {
            return nil
        }
        let numbers = parts.compactMap { Int($0) }
        if numbers.count != parts.count {
            return nil
        }
        if parts[0].count == 4 {
            // 2026-12-25
            return numbers.count == 3 ? self.range(day: numbers[2], month: numbers[1], year: numbers[0]) : nil
        }
        var year: Int?
        if numbers.count == 3 {
            year = numbers[2] < 100 ? 2000 + numbers[2] : numbers[2]
        }
        return self.range(day: numbers[0], month: numbers[1], year: year)
    }

    private func month(_ word: String) -> Int? {
        if word.count < 3 || word.first?.isLetter != true {
            return nil
        }
        for symbols in [self.calendar.monthSymbols, self.calendar.standaloneMonthSymbols, self.calendar.shortMonthSymbols, self.calendar.shortStandaloneMonthSymbols] {
            if let index = symbols.firstIndex(where: { pgDeletedFeedFolded($0).trimmingCharacters(in: CharacterSet(charactersIn: ".")) == word }) {
                return index + 1
            }
        }
        return nil
    }

    /// Without a year it is the last such day, or month, that has come.
    private func range(day: Int?, month: Int, year: Int?) -> Range<Int32>? {
        if !(1 ... 12).contains(month) {
            return nil
        }
        var components = DateComponents()
        components.year = year ?? self.calendar.component(.year, from: self.now)
        components.month = month
        components.day = day ?? 1
        guard var date = self.calendar.date(from: components) else {
            return nil
        }
        if year == nil, date > self.now, let previous = self.calendar.date(byAdding: .year, value: -1, to: date) {
            date = previous
        }
        // 31.02 rolls over to March: not a date.
        if self.calendar.component(.month, from: date) != month {
            return nil
        }
        return self.range(from: date, component: day == nil ? .month : .day)
    }

    private func range(from date: Date, component: Calendar.Component) -> Range<Int32>? {
        guard let interval = self.calendar.dateInterval(of: component, for: date) else {
            return nil
        }
        let start = Int32(clamping: Int64(interval.start.timeIntervalSince1970))
        let end = Int32(clamping: Int64(interval.end.timeIntervalSince1970))
        return start < end ? start ..< end : nil
    }
}

/// What the search field says: every word must be in the message (its text, its file, its author or its chat).
/// A date may stand for the day the message was sent or deleted; the same words are still looked for as text.
public struct PGDeletedFeedQuery: Equatable {
    public let scope: PGDeletedFeedScope?
    private let words: [String]
    private let dates: Range<Int32>?
    private let wordsBesideDate: [String]

    /// nil when there is nothing to search for.
    public init?(text: String, scope: PGDeletedFeedScope?, dates: PGDeletedFeedDates) {
        let words = pgDeletedFeedFolded(text).components(separatedBy: .whitespacesAndNewlines).filter { !$0.isEmpty }
        if words.isEmpty && scope == nil {
            return nil
        }
        self.scope = scope
        self.words = words
        if let found = dates.date(in: words) {
            self.dates = found.range
            self.wordsBesideDate = found.rest
        } else {
            self.dates = nil
            self.wordsBesideDate = []
        }
    }

    /// `text` is folded already (`pgDeletedFeedFolded`).
    public func matches(text: String, kind: PGDeletedFeedMessageKind, hasLink: Bool, sentAt: Int32, deletedAt: Int32) -> Bool {
        if let scope = self.scope, !scope.matches(kind: kind, hasLink: hasLink) {
            return false
        }
        if self.words.allSatisfy({ text.contains($0) }) {
            return true
        }
        guard let dates = self.dates, dates.contains(sentAt) || dates.contains(deletedAt) else {
            return false
        }
        return self.wordsBesideDate.allSatisfy({ text.contains($0) })
    }
}

/// Text as the search compares it: no case, no accents («ё» is «е»).
public func pgDeletedFeedFolded(_ text: String) -> String {
    return text.folding(options: [.caseInsensitive, .diacriticInsensitive, .widthInsensitive], locale: nil)
}
