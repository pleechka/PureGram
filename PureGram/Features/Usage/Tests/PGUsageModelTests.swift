import Foundation
import XCTest

final class PGUsageModelTests: XCTestCase {
    private func hex(_ text: String) -> String {
        return text.utf8.map { String(format: "%02x", $0) }.joined()
    }

    func testServerSetting() {
        let pin = String(repeating: "aB", count: 32)
        let server = PGUsageServer(setting: self.hex("https://192.0.2.1:8443|\(pin)|12,345"))
        XCTAssertEqual(server?.url.absoluteString, "https://192.0.2.1:8443")
        XCTAssertEqual(server?.certificate, pin.lowercased())
        XCTAssertEqual(server?.creators, [12, 345])
        XCTAssertEqual(PGUsageServer(setting: self.hex("https://192.0.2.1|\(pin)|"))?.creators, [])
        for wrong in ["", "0", "zz", self.hex("https://192.0.2.1"), self.hex("http://192.0.2.1|\(pin)|1"), self.hex("https://192.0.2.1|ab|1")] {
            XCTAssertNil(PGUsageServer(setting: wrong), wrong)
        }
    }

    func testPingHoldsOnlyWhatTheServerTakes() throws {
        let id = PGUsagePing.makeId()
        XCTAssertNotNil(id.range(of: "^[0-9a-f]{32}$", options: .regularExpression))
        XCTAssertNotEqual(id, PGUsagePing.makeId())
        let ping = PGUsagePing(id: id, build: "3757", system: "26.4", device: "iPhone18,2", language: "ru-RU", isLeaving: false)
        let object = try XCTUnwrap(JSONSerialization.jsonObject(with: JSONEncoder().encode(ping)) as? [String: String])
        XCTAssertEqual(object, ["id": id, "platform": "ios", "build": "3757", "os": "26.4", "device": "iPhone18,2", "lang": "ru"])
        let odd = PGUsagePing(id: id, build: "", system: "x", device: "<b>", language: "", isLeaving: true)
        XCTAssertEqual([odd.build, odd.os, odd.device, odd.lang, odd.state], ["0", "0", "b", "en", "left"])
    }

    func testReport() {
        let text = #"{"time":1,"online":2,"peak":{"count":3,"date":"2026-12-29"},"today":4,"week":5,"month":6,"total":7,"new_today":8,"new_week":9,"days":[{"date":"2026-12-29","active":4,"new":8,"peak":3}],"hours":[{"time":3600,"peak":2}],"builds":[{"platform":"ios","name":"3757","count":4}],"systems":[],"devices":[],"languages":[],"server":{"uptime":10,"bytes":4096}}"#
        let report = PGUsageReport.decode(Data(text.utf8))
        XCTAssertEqual(report?.newToday, 8)
        XCTAssertEqual(report?.builds.first?.name, "3757")
        XCTAssertEqual(report?.server.bytes, 4096)
        XCTAssertNil(report?.badges)
        XCTAssertEqual(PGUsageReport.decode(Data(text.replacingOccurrences(of: "{\"time\":1", with: "{\"badges\":5,\"time\":1").utf8))?.badges, 5)
        XCTAssertNil(PGUsageReport.decode(Data("{}".utf8)))
    }

    func testScale() {
        XCTAssertEqual([0, 1, 3, 5, 6, 43, 51, 999].map(pgUsageScale), [1, 1, 5, 5, 10, 50, 100, 1000])
    }
}
