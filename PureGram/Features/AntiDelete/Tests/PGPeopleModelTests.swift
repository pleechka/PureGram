import Foundation
import XCTest
import PGCore

final class PGPeopleModelTests: XCTestCase {
    private func key(_ id: Int64) -> PGPeerKey {
        return PGPeerKey(namespace: 0, id: id)!
    }

    func testRecordRoundTrip() {
        var record = PGPersonRecord(note: "коллега 🙂")
        record.add(PGPersonChange(kind: .name, time: 10, old: "Аня", new: "Анна"))
        record.add(PGPersonChange(kind: .photo, time: 20, old: "123", new: ""))
        record.add(PGPersonChange(kind: .name, time: 30, old: "Анна", new: "Аня К.", isOwn: true))
        XCTAssertEqual(PGPersonRecord(data: record.encode()), record)
        XCTAssertNil(PGPersonRecord(data: Data([9])))
        XCTAssertNil(PGPersonRecord(data: record.encode().dropLast(3)))
    }

    func testNewestFirst() {
        var record = PGPersonRecord()
        record.add(PGPersonChange(kind: .username, time: 10, old: "a", new: "b"))
        record.add(PGPersonChange(kind: .name, time: 15, old: "x", new: "y"))
        record.add(PGPersonChange(kind: .username, time: 5000, old: "b", new: "c"))
        XCTAssertEqual(record.newestFirst(.username).map(\.old), ["b", "a"])
    }

    func testAChangeTakenBackAtOnceIsForgotten() {
        var record = PGPersonRecord()
        record.add(PGPersonChange(kind: .photo, time: 100, old: "1", new: "2"))
        record.add(PGPersonChange(kind: .photo, time: 160, old: "2", new: "1"))
        XCTAssertTrue(record.isEmpty)
        record.add(PGPersonChange(kind: .photo, time: 1000, old: "1", new: "2"))
        record.add(PGPersonChange(kind: .photo, time: 1000 + PGPersonRecord.flickerInterval, old: "2", new: "1"))
        XCTAssertEqual(record.changes.count, 2, "later it is a real change")
    }

    func testTheOldestChangesGoFirst() {
        var record = PGPersonRecord()
        for index in 0 ..< PGPersonRecord.maximumCount + 5 {
            record.add(PGPersonChange(kind: .name, time: Int32(index), old: "\(index)", new: "\(index + 1)"))
        }
        XCTAssertEqual(record.changes.count, PGPersonRecord.maximumCount)
        XCTAssertEqual(record.changes.first?.old, "5")
    }

    func testSummaryMergesAndSkipsOwnChanges() {
        var record = PGPersonRecord()
        record.add(PGPersonChange(kind: .name, time: 5, old: "0", new: "1"))
        record.add(PGPersonChange(kind: .name, time: 10, old: "1", new: "2"))
        record.add(PGPersonChange(kind: .name, time: 20, old: "2", new: "3"))
        record.add(PGPersonChange(kind: .username, time: 15, old: "a", new: "b", isOwn: true))
        let summary = record.summary(from: 10, to: 20)
        XCTAssertEqual(summary, [PGPersonChange(kind: .name, time: 20, old: "1", new: "3")])
        XCTAssertTrue(record.summary(from: 21, to: 30).isEmpty)
    }

    func testIndex() {
        var index = PGPeopleIndex()
        var changed = PGPersonRecord()
        changed.add(PGPersonChange(kind: .name, time: 10, old: "a", new: "b"))
        index.update(self.key(1), record: PGPersonRecord(note: "n"))
        index.update(self.key(2), record: changed)
        XCTAssertEqual(index.sorted.map(\.person), [self.key(2), self.key(1)])
        XCTAssertEqual(PGPeopleIndex(data: index.encode()), index)
        index.update(self.key(1), record: PGPersonRecord())
        XCTAssertEqual(index.people.count, 1)
    }

    func testAwayPeriod() {
        XCTAssertNil(PGAwayPeriod(leftAt: 0, returnedAt: 100_000, minimum: 60), "never left yet")
        XCTAssertNil(PGAwayPeriod(leftAt: 1000, returnedAt: 1030, minimum: 60))
        XCTAssertNil(PGAwayPeriod(leftAt: 1000, returnedAt: 500, minimum: 60))
        XCTAssertEqual(PGAwayPeriod(leftAt: 1000, returnedAt: 1060, minimum: 60), PGAwayPeriod(from: 1000, to: 1060))
    }
}
