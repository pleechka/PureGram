import Foundation
import XCTest

final class PGGhostOfflinePlanTests: XCTestCase {
    func testLooksOftenAfterConnectingThenRarely() {
        var plan = PGGhostOfflinePlan()
        XCTAssertEqual(plan.restart(), 0.3)
        XCTAssertEqual((0 ..< 6).map { _ in plan.next(wasOnline: false, isOnline: false) }, [2.0, 4.0, 8.0, 15.0, 30.0, 30.0])
    }

    func testStartsAgainAfterAnOnlineWasTakenOff() {
        var plan = PGGhostOfflinePlan()
        let _ = plan.restart()
        for _ in 0 ..< 8 {
            let _ = plan.next(wasOnline: false, isOnline: false)
        }
        XCTAssertEqual(plan.next(wasOnline: true, isOnline: false), 2.0)
        XCTAssertEqual(plan.next(wasOnline: false, isOnline: false), 4.0)
    }

    func testIsPatientWithAnotherDevice() {
        var plan = PGGhostOfflinePlan()
        let _ = plan.restart()
        let delays = (0 ..< 12).map { _ in plan.next(wasOnline: true, isOnline: true) }
        XCTAssertEqual(delays.prefix(4), [2.0, 4.0, 8.0, 15.0])
        XCTAssertEqual(delays.suffix(3), [120.0, 120.0, 120.0])
        XCTAssertEqual(plan.next(wasOnline: true, isOnline: false), 2.0)
    }
}
