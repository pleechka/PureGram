import Foundation
import XCTest

final class PGShareHandoffTests: XCTestCase {
    private var directory: URL!

    override func setUpWithError() throws {
        self.directory = FileManager.default.temporaryDirectory.appendingPathComponent("handoff-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: self.directory, withIntermediateDirectories: true)
    }

    override func tearDownWithError() throws {
        try? FileManager.default.removeItem(at: self.directory)
    }

    private func file(_ kind: PGShareHandoffItem.Kind, _ name: String, _ data: Data, claimedSize: Int64? = nil) throws -> PGShareHandoffFile {
        let url = self.directory.appendingPathComponent(UUID().uuidString)
        try data.write(to: url)
        return PGShareHandoffFile(item: PGShareHandoffItem(kind: kind, name: name, size: claimedSize ?? Int64(data.count)), url: url)
    }

    private var received: URL {
        return self.directory.appendingPathComponent("received", isDirectory: true)
    }

    private func exchange(_ files: [PGShareHandoffFile], link: PGShareHandoffLink = .make(), senderDelay: Double = 0.0, receiverDelay: Double = 0.0, timeout: Double = 5.0) -> (sent: Error?, received: Result<[PGShareHandoffFile], Error>) {
        final class Outcome {
            var error: Error?
        }
        let outcome = Outcome()
        let done = DispatchSemaphore(value: 0)
        DispatchQueue.global().async {
            Thread.sleep(forTimeInterval: senderDelay)
            do {
                try PGShareHandoff.send(files, link: link, timeout: timeout, isCancelled: { false })
            } catch {
                outcome.error = error
            }
            done.signal()
        }
        Thread.sleep(forTimeInterval: receiverDelay)
        let result = Result { try PGShareHandoff.receive(link: link, directory: self.received, timeout: timeout, isCancelled: { false }) }
        done.wait()
        return (outcome.error, result)
    }

    private func assertSendFails(_ files: [PGShareHandoffFile], link: PGShareHandoffLink, timeout: Double) {
        XCTAssertThrowsError(try PGShareHandoff.send(files, link: link, timeout: timeout, isCancelled: { false }))
    }

    private func assertSends(_ files: [PGShareHandoffFile], link: PGShareHandoffLink, timeout: Double) {
        XCTAssertNoThrow(try PGShareHandoff.send(files, link: link, timeout: timeout, isCancelled: { false }))
    }

    func testFilesArriveAsTheyWere() throws {
        let large = Data((0 ..< 3_000_001).map { UInt8(truncatingIfNeeded: $0 &* 31) })
        let files = [
            try self.file(.file, "Отчёт.json", Data("{}".utf8)),
            try self.file(.video, "clip.mov", large),
            try self.file(.file, "Отчёт.json", Data()),
            try self.file(.text, "text.txt", Data("Привет 👋".utf8)),
        ]
        let (error, result) = self.exchange(files)
        XCTAssertNil(error)
        let received = try result.get()
        XCTAssertEqual(received.map { $0.item }, files.map { $0.item })
        for (lhs, rhs) in zip(received, files) {
            XCTAssertEqual(try Data(contentsOf: lhs.url), try Data(contentsOf: rhs.url))
        }
        XCTAssertEqual(received[0].url.lastPathComponent, "Отчёт.json")
        XCTAssertNotEqual(received[0].url, received[2].url)
    }

    func testEitherSideMayComeLater() throws {
        let files = [try self.file(.file, "a", Data([1, 2, 3]))]
        XCTAssertEqual(try self.exchange(files, receiverDelay: 1.0).received.get().count, 1)
        try FileManager.default.removeItem(at: self.received)
        XCTAssertEqual(try self.exchange(files, senderDelay: 1.0).received.get().count, 1)
    }

    func testNobodyThere() throws {
        let files = [try self.file(.file, "a", Data([1]))]
        XCTAssertThrowsError(try PGShareHandoff.send(files, link: .make(), timeout: 0.5, isCancelled: { false })) {
            XCTAssertEqual($0 as? PGShareHandoffError, .noAnswer)
        }
        XCTAssertThrowsError(try PGShareHandoff.receive(link: .make(), directory: self.received, timeout: 0.5, isCancelled: { false })) {
            XCTAssertEqual($0 as? PGShareHandoffError, .noAnswer)
        }
        XCTAssertThrowsError(try PGShareHandoff.receive(link: .make(), directory: self.received, timeout: 5.0, isCancelled: { true })) {
            XCTAssertEqual($0 as? PGShareHandoffError, .cancelled)
        }
    }

    /// Another program on the port gets no file, and one that connects with another key is not listened to.
    func testStrangers() throws {
        let link = PGShareHandoffLink.make()
        let stranger = PGShareHandoffLink(port: link.port, key: Data(repeating: 7, count: PGShareHandoffLink.keyLength))
        let files = [try self.file(.file, "a", Data([1]))]
        let (error, result) = self.exchange(files, link: link, timeout: 1.0)
        XCTAssertNil(error)
        XCTAssertNoThrow(try result.get())

        let done = DispatchSemaphore(value: 0)
        DispatchQueue.global().async {
            self.assertSendFails(files, link: stranger, timeout: 1.0)
            done.signal()
        }
        XCTAssertThrowsError(try PGShareHandoff.receive(link: link, directory: self.received.appendingPathComponent("other"), timeout: 1.5, isCancelled: { false }))
        done.wait()
    }

    func testStrangerFirst() throws {
        let link = PGShareHandoffLink.make()
        let stranger = PGShareHandoffLink(port: link.port, key: Data(repeating: 7, count: PGShareHandoffLink.keyLength))
        let files = [try self.file(.file, "a", Data([1]))]
        let done = DispatchSemaphore(value: 0)
        DispatchQueue.global().async {
            self.assertSendFails(files, link: stranger, timeout: 0.5)
            done.signal()
        }
        let (error, result) = self.exchange(files, link: link, senderDelay: 0.7, timeout: 6.0)
        done.wait()
        XCTAssertNil(error)
        XCTAssertEqual(try result.get().count, 1)
    }

    func testBrokenOff() throws {
        let files = [try self.file(.file, "a", Data([1, 2, 3]), claimedSize: 10)]
        let (error, result) = self.exchange(files)
        XCTAssertEqual(error as? PGShareHandoffError, .storage)
        XCTAssertThrowsError(try result.get()) {
            XCTAssertEqual($0 as? PGShareHandoffError, .interrupted)
        }
        XCTAssertFalse(FileManager.default.fileExists(atPath: self.received.path))
    }

    func testTwoAtOnce() throws {
        let first = PGShareHandoffLink.make()
        let second = PGShareHandoffLink(port: first.port, key: PGShareHandoffLink.make().key)
        let files = [try self.file(.file, "a", Data([1]))]
        let done = DispatchSemaphore(value: 0)
        let other = self.directory.appendingPathComponent("second", isDirectory: true)
        DispatchQueue.global().async {
            XCTAssertEqual(try? PGShareHandoff.receive(link: second, directory: other, timeout: 5.0, isCancelled: { false }).count, 1)
            done.signal()
        }
        DispatchQueue.global().async {
            self.assertSends(files, link: second, timeout: 5.0)
            done.signal()
        }
        let (error, result) = self.exchange(files, link: first)
        done.wait()
        done.wait()
        XCTAssertNil(error)
        XCTAssertEqual(try result.get().count, 1)
    }

    func testLink() throws {
        let link = PGShareHandoffLink.make()
        XCTAssertEqual(PGShareHandoffLink(url: link.url), link)
        XCTAssertNotEqual(PGShareHandoffLink.make(), link)
        let key = String(repeating: "ab", count: 32)
        XCTAssertNotNil(PGShareHandoffLink(url: URL(string: "pg://share?port=50000&key=\(key)")!))
        for text in ["puregram://settings", "tg://share?port=50000&key=\(key)", "puregram://share?port=80&key=\(key)", "puregram://share?port=65535&key=\(key)", "puregram://share?port=50000&key=abc", "puregram://share?port=50000&key=\(key)ab", "puregram://share?port=50000&key=\(String(repeating: "zz", count: 32))", "puregram://share"] {
            XCTAssertNil(PGShareHandoffLink(url: URL(string: text)!), text)
        }
    }

    func testFileNames() {
        XCTAssertEqual(PGShareHandoff.fileName("Отчёт 1.json"), "Отчёт 1.json")
        XCTAssertEqual(PGShareHandoff.fileName("../../Library/a.plist"), "_.._Library_a.plist")
        XCTAssertEqual(PGShareHandoff.fileName(".."), "file")
        XCTAssertEqual(PGShareHandoff.fileName(""), "file")
        XCTAssertEqual(PGShareHandoff.fileName("a\nb"), "a_b")
        let long = PGShareHandoff.fileName(String(repeating: "ж", count: 300) + ".pdf")
        XCTAssertLessThanOrEqual(long.utf8.count, 200)
        XCTAssertTrue(long.hasSuffix(".pdf"))
        XCTAssertEqual(PGShareHandoff.fileName("a." + String(repeating: "b", count: 300)), "file")
    }
}
