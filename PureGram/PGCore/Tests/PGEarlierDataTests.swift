import Foundation
import XCTest

final class PGEarlierDataTests: XCTestCase {
    private var directory: PGTestDirectory!

    override func setUp() {
        super.setUp()
        self.directory = PGTestDirectory()
    }

    override func tearDown() {
        self.directory.remove()
        super.tearDown()
    }

    private func text(_ components: String...) -> String? {
        var path = self.directory.path
        for component in components {
            path = (path as NSString).appendingPathComponent(component)
        }
        return FileManager.default.contents(atPath: path).map { String(decoding: $0, as: UTF8.self) }
    }

    func testTheFolderMovesWithEverythingInIt() {
        let earlier = PGEarlierData.earlierFolderName
        self.directory.writeFile(self.directory.subpath(earlier, "settings", "global.json"), "g")
        self.directory.writeFile(self.directory.subpath(earlier, "antiDelete", "media", "1.jpg"), "m")
        PGEarlierData.moveFolder(in: self.directory.path)
        XCTAssertEqual(self.text(PGEarlierData.folderName, "settings", "global.json"), "g")
        XCTAssertEqual(self.text(PGEarlierData.folderName, "antiDelete", "media", "1.jpg"), "m")
        XCTAssertFalse(FileManager.default.fileExists(atPath: self.directory.subpath(earlier)))
        // Nothing to do any more.
        PGEarlierData.moveFolder(in: self.directory.path)
        XCTAssertEqual(self.text(PGEarlierData.folderName, "settings", "global.json"), "g")
    }

    func testAnExistingFolderKeepsItsFilesAndGetsTheMissingOnes() {
        let earlier = PGEarlierData.earlierFolderName
        self.directory.writeFile(self.directory.subpath(earlier, "settings", "global.json"), "earlier")
        self.directory.writeFile(self.directory.subpath(earlier, "settings", "shared.json"), "shared")
        self.directory.writeFile(self.directory.subpath(earlier, "people", "7.jpg"), "p")
        self.directory.writeFile(self.directory.subpath(PGEarlierData.folderName, "settings", "global.json"), "present")
        PGEarlierData.moveFolder(in: self.directory.path)
        XCTAssertEqual(self.text(PGEarlierData.folderName, "settings", "global.json"), "present")
        XCTAssertEqual(self.text(PGEarlierData.folderName, "settings", "shared.json"), "shared")
        XCTAssertEqual(self.text(PGEarlierData.folderName, "people", "7.jpg"), "p")
        XCTAssertFalse(FileManager.default.fileExists(atPath: self.directory.subpath(earlier)))
    }

    func testStoredIds() {
        let earlier = PGEarlierData.idPrefix
        XCTAssertEqual(PGEarlierData.renamedIds(["tg.reply", earlier + ".localEdit", "tg.copy"]), ["tg.reply", "pg.localEdit", "tg.copy"])
        XCTAssertNil(PGEarlierData.renamedIds(["tg.reply"]))
        XCTAssertNil(PGEarlierData.renamedIds([]))
    }
}
