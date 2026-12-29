import Foundation
import XCTest

final class PGChatToolsModelTests: XCTestCase {
    private let utc = TimeZone(secondsFromGMT: 0)!

    func testStatistics() {
        var statistics = PGChatStatistics()
        XCTAssertNil(statistics.busiestHour)
        XCTAssertEqual(statistics.averagePerDay, 0.0)
        // Thursday 1970-01-01 and the Saturday after it.
        statistics.add(PGChatStatisticsRecord(timestamp: 3600 * 9, authorId: 1, kind: .text, characters: 5), timeZone: self.utc)
        statistics.add(PGChatStatisticsRecord(timestamp: 3600 * 9 + 60, authorId: 2, kind: .voiceMessage, duration: 12, bytes: 100), timeZone: self.utc)
        statistics.add(PGChatStatisticsRecord(timestamp: 86400 * 2 + 3600 * 23, authorId: 2, kind: .text, characters: 7, reactions: 3, isForwarded: true), timeZone: self.utc)
        XCTAssertEqual(statistics.total, 3)
        XCTAssertEqual(statistics.averagePerDay, 1.0)
        XCTAssertEqual(statistics.busiestHour, 9)
        XCTAssertEqual(statistics.busiestWeekday, 3)
        XCTAssertEqual(statistics.busiestDay?.day, 0)
        XCTAssertEqual(statistics.busiestDay?.count, 2)
        XCTAssertEqual(statistics.characters, 12)
        XCTAssertEqual(statistics.voiceSeconds, 12)
        XCTAssertEqual(statistics.reactions, 3)
        XCTAssertEqual(statistics.forwarded, 1)
        XCTAssertEqual(statistics.topAuthors(1).map { $0.id }, [2])
        XCTAssertEqual(statistics.sortedKinds.map { $0.kind }, [.text, .voiceMessage])
        XCTAssertEqual(statistics.firstTimestamp, 3600 * 9)
    }

    func testTimeZoneMovesTheDay() {
        var statistics = PGChatStatistics()
        statistics.add(PGChatStatisticsRecord(timestamp: 3600, authorId: nil, kind: .text), timeZone: TimeZone(secondsFromGMT: -7200)!)
        XCTAssertEqual(statistics.busiestDay?.day, -1)
        XCTAssertEqual(statistics.busiestHour, 23)
        XCTAssertEqual(statistics.busiestWeekday, 2)
    }

    private func item(_ id: Int32, media: Int64, bytes: Int64 = 10, preview: UInt8? = 1, isVideo: Bool = false, canDelete: Bool = true) -> PGDuplicateItem {
        return PGDuplicateItem(messageId: id, timestamp: id, mediaId: media, fingerprint: PGDuplicateItem.Fingerprint(isVideo: isVideo, width: 1, height: 1, bytes: bytes, duration: 0, preview: preview.map { Data([$0]) }), canDelete: canDelete)
    }

    func testDuplicates() {
        var finder = PGDuplicateFinder()
        for item in [self.item(9, media: 1), self.item(8, media: 2, preview: 7), self.item(5, media: 1), self.item(3, media: 4), self.item(3, media: 4), self.item(2, media: 5, preview: nil), self.item(1, media: 6, preview: nil)] {
            finder.add(item)
        }
        XCTAssertEqual(finder.scanned, 6)
        XCTAssertEqual(finder.duplicates.map { $0.items.map { $0.messageId } }, [[3, 5, 9]])
        XCTAssertEqual(finder.duplicates.first?.original.messageId, 3)
        XCTAssertEqual(finder.duplicates.first?.savedBytes, 20)
        finder.remove([5, 9])
        XCTAssertTrue(finder.duplicates.isEmpty)
    }

    func testOnlyWhatMayBeDeleted() {
        var finder = PGDuplicateFinder()
        finder.add(self.item(1, media: 1))
        finder.add(self.item(2, media: 1, canDelete: false))
        XCTAssertEqual(finder.duplicates.first?.removable, [])
    }

    func testMessageNumber() {
        XCTAssertEqual(PGMessageIdInput.parse(" #42 "), 42)
        for wrong in ["", "0", "-5", "abc", "99999999999"] {
            XCTAssertNil(PGMessageIdInput.parse(wrong))
        }
    }
}
