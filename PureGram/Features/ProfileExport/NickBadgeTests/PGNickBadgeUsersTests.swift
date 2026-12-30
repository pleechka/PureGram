import Foundation
import XCTest

final class PGNickBadgeUsersTests: XCTestCase {
    /// The same values are checked on Android and in `server/stats`.
    func testCode() {
        XCTAssertEqual(pgNickBadgeCode(5000000001), 0x6d620b35a46ff235)
        XCTAssertEqual(pgNickBadgeCode(5000000002), 0x2f1499fff813e3bf)
    }

    func testList() {
        XCTAssertEqual(pgParseNickBadgeUsers(Data(#"{"version":1,"users":"bWILNaRv8jU="}"#.utf8)), [pgNickBadgeCode(5000000001)])
        XCTAssertEqual(pgParseNickBadgeUsers(Data(#"{"version":1,"users":""}"#.utf8)), [])
        for wrong in ["", "{}", #"{"version":2,"users":""}"#, #"{"version":1,"users":"bWI="}"#, #"{"version":1,"users":"?"}"#] {
            XCTAssertNil(pgParseNickBadgeUsers(Data(wrong.utf8)), wrong)
        }
    }

    func testSessionLivesWithItsAccount() throws {
        var sessions = PGNickBadgeSessions()
        let first = try XCTUnwrap(sessions.next(userIds: [5000000001, 7], now: 100.0))
        XCTAssertEqual(first.userId, "7")
        XCTAssertEqual(sessions.next(userIds: [5000000001, 7], now: 100.0), first)
        sessions.finish(first, answer: .accepted, now: 100.0)
        let second = try XCTUnwrap(sessions.next(userIds: [5000000001, 7], now: 101.0))
        XCTAssertNotEqual(second.sessionId, first.sessionId)
        let body = try XCTUnwrap(JSONSerialization.jsonObject(with: XCTUnwrap(second.body)) as? [String: String])
        XCTAssertEqual(body, ["user": "6d620b35a46ff235", "session": second.sessionId, "state": "here"])
        XCTAssertNotNil(second.sessionId.range(of: "^[0-9a-f]{32}$", options: .regularExpression))
        sessions.finish(second, answer: .accepted, now: 101.0)
        XCTAssertNil(sessions.next(userIds: [5000000001, 7], now: 200.0))

        XCTAssertEqual(try JSONDecoder().decode(PGNickBadgeSessions.self, from: JSONEncoder().encode(sessions)), sessions)
        XCTAssertEqual(sessions.next(userIds: [5000000001, 7], now: 100.0 + PGNickBadgeSessions.renewal), first)
        XCTAssertEqual(sessions.next(userIds: [5000000001, 7], now: 50.0), first)

        let left = try XCTUnwrap(sessions.next(userIds: [7], now: 200.0))
        XCTAssertEqual(left, PGNickBadgeSessions.Report(userId: "5000000001", sessionId: second.sessionId, isLeaving: true))
        XCTAssertEqual(sessions.next(userIds: [5000000001, 7], now: 200.0), second)
        XCTAssertEqual(sessions.next(userIds: [7], now: 200.0), left)
        sessions.finish(left, answer: .accepted, now: 200.0)
        XCTAssertNil(sessions.next(userIds: [7], now: 200.0))
        XCTAssertEqual(sessions.next(userIds: [], now: 200.0)?.isLeaving, true)
    }

    func testTakenNumberIsReplaced() throws {
        var sessions = PGNickBadgeSessions()
        let report = try XCTUnwrap(sessions.next(userIds: [7], now: 1.0))
        sessions.finish(report, answer: .taken, now: 1.0)
        XCTAssertNotEqual(sessions.next(userIds: [7], now: 1.0)?.sessionId, report.sessionId)
    }
}
