import Foundation
import XCTest

final class PGKeysTests: XCTestCase {
    func testPeerKeyStringRoundTrip() {
        let key = PGPeerKey(namespace: 2, id: 1234567890)
        XCTAssertEqual(key?.stringValue, "2:1234567890")
        XCTAssertEqual(PGPeerKey(string: "2:1234567890"), key)
        XCTAssertEqual(PGPeerKey(string: "3:-5"), PGPeerKey(namespace: 3, id: -5))
    }

    func testPeerKeyRejectsNonCanonicalText() {
        for text in ["", "2", ":5", "2:", "8:1", "-1:1", "02:5", "2:05", "2:+5", " 2:5", "2:5 ", "2:5:6", "a:b", "2:-0"] {
            XCTAssertNil(PGPeerKey(string: text), text)
        }
        XCTAssertNil(PGPeerKey(namespace: 8, id: 1))
        XCTAssertNil(PGPeerKey(namespace: -1, id: 1))
    }

    func testMessageKeyStringRoundTrip() {
        let peer = PGPeerKey(namespace: 0, id: 777000)!
        let key = PGMessageKey(peer: peer, namespace: 0, id: 1234)
        XCTAssertEqual(key.stringValue, "0:777000/0:1234")
        XCTAssertEqual(PGMessageKey(string: "0:777000/0:1234"), key)
        XCTAssertEqual(PGMessageKey(string: "2:5/3:-7")?.namespace, 3)
        for text in ["0:777000", "0:777000/", "0:777000/0", "0:777000/0:1234/1", "9:1/0:1", "0:1/0:99999999999"] {
            XCTAssertNil(PGMessageKey(string: text), text)
        }
    }

    func testCodableUsesTheStringForms() throws {
        let peer = PGPeerKey(namespace: 1, id: 42)!
        let message = PGMessageKey(peer: peer, namespace: 0, id: 7)
        let account = PGAccountID(rawValue: -9)
        let encoder = JSONEncoder()
        XCTAssertEqual(String(decoding: try encoder.encode(peer), as: UTF8.self), "\"1:42\"")
        XCTAssertEqual(try JSONDecoder().decode(String.self, from: try encoder.encode(message)), "1:42/0:7")
        XCTAssertEqual(String(decoding: try encoder.encode(account), as: UTF8.self), "-9")

        let decoder = JSONDecoder()
        XCTAssertEqual(try decoder.decode(PGPeerKey.self, from: Data("\"1:42\"".utf8)), peer)
        XCTAssertEqual(try decoder.decode(PGMessageKey.self, from: Data("\"1:42/0:7\"".utf8)), message)
        XCTAssertEqual(try decoder.decode(PGAccountID.self, from: Data("-9".utf8)), account)
        XCTAssertThrowsError(try decoder.decode(PGPeerKey.self, from: Data("\"9:1\"".utf8)))
        XCTAssertEqual(try decoder.decode(Set<PGPeerKey>.self, from: Data("[\"1:42\"]".utf8)), [peer])
    }

    func testOrdering() {
        let a = PGPeerKey(namespace: 0, id: 5)!
        let b = PGPeerKey(namespace: 0, id: 6)!
        let c = PGPeerKey(namespace: 1, id: 1)!
        XCTAssertEqual([c, b, a].sorted(), [a, b, c])
        XCTAssertTrue(PGMessageKey(peer: a, namespace: 1, id: 1) < PGMessageKey(peer: b, namespace: 0, id: 0))
        XCTAssertTrue(PGAccountID(rawValue: -1) < PGAccountID(rawValue: 1))
    }

    func testAccountIdStringForm() {
        XCTAssertEqual(PGAccountID(rawValue: -42).stringValue, "-42")
        XCTAssertEqual(PGAccountID(string: "-42"), PGAccountID(rawValue: -42))
        XCTAssertNil(PGAccountID(string: "042"))
        XCTAssertNil(PGAccountID(string: "x"))
    }
}
