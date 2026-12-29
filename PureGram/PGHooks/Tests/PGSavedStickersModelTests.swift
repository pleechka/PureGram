import Foundation
import XCTest

final class PGSavedStickersModelTests: XCTestCase {
    private func merge(server: [Int], local: [Int], tail: Set<Int>) -> (list: [Int], tail: [Int]) {
        return PGSavedStickersModel.merge(server: server, local: local, tail: tail, serverLimit: 5)
    }

    func testFullServerKeepsWhatItPushedOut() {
        let result = self.merge(server: [6, 5, 4, 3, 2], local: [6, 5, 4, 3, 2, 1], tail: [])
        XCTAssertEqual(result.list, [6, 5, 4, 3, 2, 1])
        XCTAssertEqual(result.tail, [1])
    }

    func testRemovedOnAnotherDevice() {
        let result = self.merge(server: [3, 1], local: [3, 2, 1, 0], tail: [0])
        XCTAssertEqual(result.list, [3, 1, 0])
        XCTAssertEqual(result.tail, [0])
    }

    func testReturnedByTheServerLeavesTheTail() {
        let result = self.merge(server: [0, 5, 4, 3, 2], local: [5, 4, 3, 2, 1, 0], tail: [0])
        XCTAssertEqual(result.list, [0, 5, 4, 3, 2, 1])
        XCTAssertEqual(result.tail, [1])
    }
}
