import Foundation
import XCTest
import PGCore

final class PGDeletedFeedModelTests: XCTestCase {
    private func key(_ id: Int64, namespace: Int32 = 0) -> PGPeerKey {
        return PGPeerKey(namespace: namespace, id: id)!
    }

    private func chat(_ id: Int64, kind: PGDeletedFeedChatKind = .group, person: PGPeerKey? = nil, isMuted: Bool = false, isArchived: Bool = false, isContact: Bool = false) -> PGDeletedFeedChat {
        return PGDeletedFeedChat(peer: self.key(id), person: person, kind: kind, isMuted: isMuted, isArchived: isArchived, isContact: isContact)
    }

    private var calendar: Calendar {
        var calendar = Calendar(identifier: .gregorian)
        calendar.locale = Locale(identifier: "ru_RU")
        calendar.timeZone = TimeZone(identifier: "UTC")!
        return calendar
    }

    private func time(_ year: Int, _ month: Int, _ day: Int, _ hour: Int = 12) -> Int32 {
        return Int32(self.calendar.date(from: DateComponents(year: year, month: month, day: day, hour: hour))!.timeIntervalSince1970)
    }

    private func query(_ text: String, scope: PGDeletedFeedScope? = nil) -> PGDeletedFeedQuery? {
        // 27 December 2026.
        let now = Date(timeIntervalSince1970: TimeInterval(self.time(2026, 12, 27)))
        return PGDeletedFeedQuery(text: text, scope: scope, dates: PGDeletedFeedDates(calendar: self.calendar, today: "Сегодня", yesterday: "Вчера", now: now))
    }

    private func matches(_ query: PGDeletedFeedQuery?, text: String = "", kind: PGDeletedFeedMessageKind = .text, hasLink: Bool = false, sentAt: Int32 = 0, deletedAt: Int32 = 0) -> Bool {
        return query?.matches(text: pgDeletedFeedFolded(text), kind: kind, hasLink: hasLink, sentAt: sentAt, deletedAt: deletedAt) ?? true
    }

    func testEverythingIsShownByDefault() {
        let filter = PGDeletedFeedFilter()
        XCTAssertFalse(filter.hidesAnything)
        XCTAssertFalse(filter.looksAtMessages)
        for kind in PGDeletedFeedChatKind.allCases {
            XCTAssertTrue(filter.allows(self.chat(1, kind: kind, isMuted: true, isArchived: true)))
        }
        XCTAssertTrue(filter.allows(deletedAt: 0, isOutgoing: true, now: Int32.max))
    }

    func testTheOrderAloneHidesNothing() {
        XCTAssertFalse(PGDeletedFeedFilter(sort: .chat, newestFirst: false).hidesAnything)
        XCTAssertTrue(PGDeletedFeedFilter(period: .day).hidesAnything)
    }

    func testChatSwitches() {
        var filter = PGDeletedFeedFilter(chatKinds: [.privateChat, .group], showsMuted: false, showsArchived: false)
        XCTAssertTrue(filter.allows(self.chat(1)))
        XCTAssertFalse(filter.allows(self.chat(1, kind: .channel)))
        XCTAssertFalse(filter.allows(self.chat(1, isMuted: true)))
        XCTAssertFalse(filter.allows(self.chat(1, isArchived: true)))
        filter.showsNonContacts = false
        XCTAssertTrue(filter.allows(self.chat(1)), "groups are not people")
        XCTAssertFalse(filter.allows(self.chat(1, kind: .privateChat)))
        XCTAssertTrue(filter.allows(self.chat(1, kind: .privateChat, isContact: true)))
    }

    func testChosenChatsWinOverSwitchesAndHiddenOnesOverAll() {
        let filter = PGDeletedFeedFilter(chatKinds: [], showsMuted: false, onlyPeers: [self.key(1), self.key(2)], hiddenPeers: [self.key(2)])
        XCTAssertTrue(filter.allows(self.chat(1, isMuted: true)))
        XCTAssertFalse(filter.allows(self.chat(2)))
        XCTAssertFalse(filter.allows(self.chat(3)))
        XCTAssertTrue(filter.allows(self.chat(9, kind: .secretChat, person: self.key(1))), "a secret chat follows its person")
    }

    func testSenderAndPeriod() {
        let filter = PGDeletedFeedFilter(sender: .others, period: .day)
        XCTAssertTrue(filter.allows(deletedAt: 100_000, isOutgoing: false, now: 100_500))
        XCTAssertFalse(filter.allows(deletedAt: 100_000, isOutgoing: true, now: 100_500))
        XCTAssertFalse(filter.allows(deletedAt: 100_000, isOutgoing: false, now: 100_000 + 24 * 60 * 60 + 1))
    }

    func testOrder() {
        // (deleted, sent, the chat's last deletion)
        let messages: [(Int32, Int32, Int32)] = [(50, 10, 90), (90, 5, 90), (70, 30, 80), (80, 1, 80)]
        func order(_ filter: PGDeletedFeedFilter) -> [Int] {
            return messages.indices.sorted(by: { lhs, rhs in
                let l = messages[lhs]
                let r = messages[rhs]
                return filter.orderKey(deletedAt: l.0, sentAt: l.1, chatTime: l.2) < filter.orderKey(deletedAt: r.0, sentAt: r.1, chatTime: r.2)
            })
        }
        XCTAssertEqual(order(PGDeletedFeedFilter(sort: .deletion)), [0, 2, 3, 1])
        XCTAssertEqual(order(PGDeletedFeedFilter(sort: .deletion, newestFirst: false)), [1, 3, 2, 0])
        XCTAssertEqual(order(PGDeletedFeedFilter(sort: .sent)), [3, 1, 0, 2])
        // Chat by chat; inside a chat always in the chat's own order.
        XCTAssertEqual(order(PGDeletedFeedFilter(sort: .chat)), [3, 2, 1, 0])
        XCTAssertEqual(order(PGDeletedFeedFilter(sort: .chat, newestFirst: false)), [1, 0, 3, 2])
    }

    func testWordsAreFoundInAnyOrderAndCase() {
        let query = self.query("Ёлка ПРИВЕТ")
        XCTAssertTrue(self.matches(query, text: "привет, где елка?"))
        XCTAssertFalse(self.matches(query, text: "привет"))
        XCTAssertNil(self.query("   "))
    }

    func testScope() {
        XCTAssertTrue(self.matches(self.query("", scope: .photo), kind: .photo))
        XCTAssertFalse(self.matches(self.query("", scope: .photo), kind: .video))
        XCTAssertTrue(self.matches(self.query("", scope: .link), kind: .text, hasLink: true))
        XCTAssertFalse(self.matches(self.query("кот", scope: .photo), text: "пёс", kind: .photo))
    }

    func testDates() {
        let day = self.time(2026, 12, 25)
        for text in ["25.12", "25.12.2026", "25/12/26", "2026-12-25", "25 декабря", "25 декабря 2026", "декабрь", "декабрь 2026"] {
            XCTAssertTrue(self.matches(self.query(text), sentAt: day), text)
            XCTAssertTrue(self.matches(self.query(text), deletedAt: day), text)
            XCTAssertFalse(self.matches(self.query(text), sentAt: self.time(2026, 11, 25)), text)
        }
        XCTAssertTrue(self.matches(self.query("сегодня"), sentAt: self.time(2026, 12, 27, 1)))
        XCTAssertTrue(self.matches(self.query("вчера"), sentAt: self.time(2026, 12, 26, 23)))
        XCTAssertFalse(self.matches(self.query("вчера"), sentAt: self.time(2026, 12, 27, 1)))
        XCTAssertFalse(self.matches(self.query("31.02"), sentAt: self.time(2026, 3, 3)))
    }

    func testADayAheadIsOfTheLastYear() {
        XCTAssertTrue(self.matches(self.query("30.12"), sentAt: self.time(2025, 12, 30)))
        XCTAssertFalse(self.matches(self.query("30.12"), sentAt: self.time(2026, 12, 30)))
    }

    func testWordsBesideADate() {
        let day = self.time(2026, 12, 25)
        XCTAssertTrue(self.matches(self.query("маша 25 декабря"), text: "Маша: привет", sentAt: day))
        XCTAssertFalse(self.matches(self.query("петя 25 декабря"), text: "Маша: привет", sentAt: day))
        // The words of a date are looked for as text too.
        XCTAssertTrue(self.matches(self.query("25 декабря"), text: "встреча 25 декабря", sentAt: 0))
    }
}
