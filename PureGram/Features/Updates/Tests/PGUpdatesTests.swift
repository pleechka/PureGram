import Foundation
import XCTest

final class PGUpdatesTests: XCTestCase {
    private func list(url: String = "https://t.me/PureGramChannel", version: Int = 1) -> Data {
        return Data("""
        {"version": \(version), "later": true,
         "ios": {"build": 3770, "version": "13.5", "url": "\(url)", "changes": {"ru": ["Раз", "Два"], "en": ["One"]}},
         "android": {"build": 80, "version": "13.4.6", "url": "https://github.com/pleechka/PureGram"}}
        """.utf8)
    }

    func testParse() {
        let update = PGUpdate.parse(self.list(), platform: "ios")
        XCTAssertEqual(update?.build, 3770)
        XCTAssertEqual(update?.version, "13.5")
        XCTAssertEqual(update?.changes(languageCode: "ru"), ["Раз", "Два"])
        XCTAssertEqual(update?.changes(languageCode: "uk"), ["One"])
        let android = PGUpdate.parse(self.list(), platform: "android")
        XCTAssertEqual(android?.build, 80)
        XCTAssertEqual(android?.changes(languageCode: "ru"), [])
    }

    func testRefusesOtherListsAndPlaces() {
        XCTAssertNil(PGUpdate.parse(self.list(version: 2), platform: "ios"))
        XCTAssertNil(PGUpdate.parse(Data("404: Not Found".utf8), platform: "ios"))
        XCTAssertNil(PGUpdate.parse(Data("{\"version\": 1}".utf8), platform: "ios"))
        for url in ["http://t.me/PureGramChannel", "https://t.me.example.com/x", "https://example.com", "https://t.me@example.com", "tg://resolve?domain=x", ""] {
            XCTAssertNil(PGUpdate.parse(self.list(url: url), platform: "ios"), url)
        }
    }

    func testReminder() throws {
        let update = try XCTUnwrap(PGUpdate.parse(self.list(), platform: "ios"))
        func isDue(_ current: Int, _ last: PGUpdateReminder?, _ now: Double) -> Bool {
            return PGUpdateReminder.isDue(update, currentBuild: current, last: last, now: now)
        }
        XCTAssertTrue(isDue(3764, nil, 0.0))
        XCTAssertFalse(isDue(3770, nil, 0.0))
        XCTAssertFalse(isDue(3771, nil, 0.0))
        let last = PGUpdateReminder(build: 3770, date: 1000.0)
        XCTAssertFalse(isDue(3764, last, 1000.0 + 3600.0))
        XCTAssertTrue(isDue(3764, last, 1000.0 + PGUpdateReminder.interval))
        XCTAssertTrue(isDue(3764, last, 500.0))
        XCTAssertTrue(isDue(3764, PGUpdateReminder(build: 3768, date: 1000.0), 1001.0))
    }

    func testPublishedList() throws {
        guard let path = ProcessInfo.processInfo.environment["PG_UPDATES_LIST"] else {
            return
        }
        let data = try Data(contentsOf: URL(fileURLWithPath: path))
        XCTAssertNotNil(PGUpdate.parse(data, platform: "ios"))
        XCTAssertNotNil(PGUpdate.parse(data, platform: "android"))
    }
}
