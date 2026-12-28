import Foundation
import SwiftSignalKit
import XCTest

/// Settings used only by these tests. Declared once: a second declaration of a key asserts.
enum PGTestSettings {
    static let toggle = PGSetting<Bool>("test.toggle", default: false)
    static let counter = PGSetting<Int>("test.counter", default: 7)
    static let title = PGSetting<String>("test.title", default: "")
    static let optionalText = PGSetting<String?>("test.optionalText", default: nil)
    static let list = PGSetting<[String]>("test.list", default: [])
    static let peers = PGSetting<Set<PGPeerKey>>("test.peers", default: [])
    static let shared = PGSetting<Bool>("test.sharedFlag", default: false, scope: .appGroup, flags: [.extensions])
    static let secret = PGSetting<String>("test.secret", default: "", flags: [.noExport])
    static let restart = PGSetting<Bool>("test.restart", default: false, flags: [.requiresRestart])
    static let exceptions = PGAccountSetting<[String]>("test.exceptions", default: [])
    static let accountToggle = PGAccountSetting<Bool>("test.accountToggle", default: false)
    static let accountSecret = PGAccountSetting<String>("test.accountSecret", default: "", flags: [.noExport])

    static func touchAll() {
        let _ = PGTestSettings.toggle
        let _ = PGTestSettings.counter
        let _ = PGTestSettings.title
        let _ = PGTestSettings.optionalText
        let _ = PGTestSettings.list
        let _ = PGTestSettings.peers
        let _ = PGTestSettings.shared
        let _ = PGTestSettings.secret
        let _ = PGTestSettings.restart
        let _ = PGTestSettings.exceptions
        let _ = PGTestSettings.accountToggle
        let _ = PGTestSettings.accountSecret
    }
}

final class PGSettingsStoreTests: XCTestCase {
    private var directory: PGTestDirectory!

    override func setUp() {
        super.setUp()
        PGTestSettings.touchAll()
        self.directory = PGTestDirectory()
        PGSettingsStore.shared.resetForTesting(environment: self.directory.environment())
    }

    override func tearDown() {
        PGSettingsStore.shared.flushSynchronously()
        PGSettingsStore.shared.resetForTesting(environment: nil)
        self.directory.remove()
        self.directory = nil
        super.tearDown()
    }

    private func reload(process: PGProcessKind = .app) {
        PGSettingsStore.shared.flushSynchronously()
        PGSettingsStore.shared.resetForTesting(environment: self.directory.environment(process: process))
    }

    // MARK: - Values and signals

    func testDefaultSetResetAndIsDefault() {
        XCTAssertEqual(PGTestSettings.counter.value, 7)
        XCTAssertTrue(PGTestSettings.counter.isDefault)

        PGTestSettings.counter.set(42)
        XCTAssertEqual(PGTestSettings.counter.value, 42)
        XCTAssertFalse(PGTestSettings.counter.isDefault)

        PGTestSettings.counter.reset()
        XCTAssertEqual(PGTestSettings.counter.value, 7)
        XCTAssertTrue(PGTestSettings.counter.isDefault)
    }

    func testOptionalAndCollectionValues() {
        PGTestSettings.optionalText.set("a")
        PGTestSettings.list.set(["x", "y"])
        let peer = PGPeerKey(namespace: 2, id: 1234567890)!
        PGTestSettings.peers.set([peer])
        self.reload()
        XCTAssertEqual(PGTestSettings.optionalText.value, "a")
        XCTAssertEqual(PGTestSettings.list.value, ["x", "y"])
        XCTAssertEqual(PGTestSettings.peers.value, [peer])

        PGTestSettings.optionalText.set(nil)
        self.reload()
        XCTAssertNil(PGTestSettings.optionalText.value)
    }

    func testSignalDeliversCurrentValueThenDistinctChanges() {
        PGTestSettings.counter.set(1)
        let recorder = PGSignalRecorder(PGTestSettings.counter.signal)
        PGTestSettings.counter.set(2)
        PGTestSettings.counter.set(2)
        PGTestSettings.counter.set(3)
        PGTestSettings.counter.set(1)
        XCTAssertEqual(recorder.values, [1, 2, 3, 1])
        recorder.dispose()
        PGTestSettings.counter.set(9)
        XCTAssertEqual(recorder.values, [1, 2, 3, 1])
    }

    func testRevisionGrowsOnEveryChange() {
        let recorder = PGSignalRecorder(PGSettingsStore.shared.revision)
        XCTAssertEqual(recorder.values.count, 1)
        PGTestSettings.toggle.set(true)
        PGTestSettings.toggle.set(true)
        PGTestSettings.title.set("x")
        let values = recorder.values
        XCTAssertEqual(values.count, 3)
        XCTAssertTrue(values[1] > values[0] && values[2] > values[1])
        recorder.dispose()
    }

    // MARK: - Files

    func testGlobalValueIsWrittenAndReloaded() {
        PGTestSettings.title.set("hello")
        PGSettingsStore.shared.flushSynchronously()
        let stored = self.directory.storedValues(self.directory.globalFilePath)
        XCTAssertEqual(stored?["test.title"] as? String, "hello")

        PGSettingsStore.shared.resetForTesting(environment: nil)
        XCTAssertEqual(PGTestSettings.title.value, "")
        PGSettingsStore.shared.resetForTesting(environment: self.directory.environment())
        XCTAssertEqual(PGTestSettings.title.value, "hello")
    }

    func testDefaultValuesAreNotWritten() {
        PGTestSettings.toggle.set(true)
        PGSettingsStore.shared.flushSynchronously()
        XCTAssertEqual(self.directory.storedValues(self.directory.globalFilePath)?["test.toggle"] as? Bool, true)

        PGTestSettings.toggle.set(false)
        PGSettingsStore.shared.flushSynchronously()
        let stored = self.directory.storedValues(self.directory.globalFilePath)
        XCTAssertNotNil(stored)
        XCTAssertNil(stored?["test.toggle"])
    }

    func testUnknownKeysSurviveRewrite() {
        self.directory.writeFile(self.directory.globalFilePath, "{\"version\":1,\"values\":{\"future.feature\":{\"a\":[1,2]},\"test.counter\":11}}")
        self.reload()
        XCTAssertEqual(PGTestSettings.counter.value, 11)

        PGTestSettings.counter.set(12)
        PGSettingsStore.shared.flushSynchronously()
        let stored = self.directory.storedValues(self.directory.globalFilePath)
        XCTAssertEqual(stored?["test.counter"] as? Int, 12)
        let future = stored?["future.feature"] as? [String: Any]
        XCTAssertEqual(future?["a"] as? [Int], [1, 2])
    }

    func testWritesAreCoalesced() {
        for value in 0 ..< 50 {
            PGTestSettings.counter.set(100 + value)
        }
        // Nothing is on disk before the coalescing delay.
        XCTAssertNil(self.directory.storedValues(self.directory.globalFilePath))

        let written = self.expectation(description: "coalesced write")
        DispatchQueue.main.asyncAfter(deadline: .now() + PGSettingsStore.coalescingDelay + 0.5) {
            written.fulfill()
        }
        self.wait(for: [written], timeout: 5.0)
        PGSettingsStore.shared.flushSynchronously()
        XCTAssertEqual(self.directory.storedValues(self.directory.globalFilePath)?["test.counter"] as? Int, 149)
    }

    func testFlushWritesWithoutWaitingForTheDelay() {
        PGTestSettings.counter.set(5)
        PGSettingsStore.shared.flush()
        PGSettingsStore.shared.flushSynchronously()
        XCTAssertEqual(self.directory.storedValues(self.directory.globalFilePath)?["test.counter"] as? Int, 5)
    }

    func testAppGroupScopeGoesToSharedFile() {
        PGTestSettings.shared.set(true)
        PGSettingsStore.shared.flushSynchronously()
        XCTAssertEqual(self.directory.storedValues(self.directory.sharedFilePath)?["test.sharedFlag"] as? Bool, true)
        XCTAssertNil(self.directory.storedValues(self.directory.globalFilePath)?["test.sharedFlag"])
    }

    func testExtensionReadsOnlyTheSharedFile() {
        PGTestSettings.shared.set(true)
        PGTestSettings.title.set("app only")
        self.reload(process: .notificationService)
        XCTAssertTrue(PGTestSettings.shared.value)
        XCTAssertEqual(PGTestSettings.title.value, "")
    }

    /// iOS keeps the notification service's process between pushes while the app changes the files:
    /// the extension reads them again on the next push (shared.json and the push account's file).
    func testExtensionReadsChangedFilesAgain() {
        let account = PGAccountID(rawValue: 303)
        let basePath = self.directory.makeDirectory("telegram-data", "account-303")
        let accountFile = PGSettingsStore.accountFilePath(basePath: basePath)
        PGSettingsStore.shared.registerAccount(account, basePath: basePath)
        PGTestSettings.shared.set(true)
        PGTestSettings.accountToggle.set(true, for: account)
        self.reload(process: .notificationService)
        PGSettingsStore.shared.registerAccount(account, basePath: basePath)
        XCTAssertTrue(PGTestSettings.shared.value)
        XCTAssertTrue(PGTestSettings.accountToggle.value(for: account))

        let recorder = PGSignalRecorder(PGTestSettings.shared.signal)
        self.directory.writeFile(self.directory.sharedFilePath, "{\"version\":1,\"values\":{}}")
        self.directory.writeFile(accountFile, "{\"version\":1,\"values\":{}}")
        PGSettingsStore.shared.reloadFromDisk()
        XCTAssertFalse(PGTestSettings.shared.value)
        XCTAssertFalse(PGTestSettings.accountToggle.value(for: account))
        XCTAssertEqual(recorder.values, [true, false])
        recorder.dispose()

        // The next push registers the account again: its file is read again too.
        self.directory.writeFile(accountFile, "{\"version\":1,\"values\":{\"test.accountToggle\":true}}")
        PGSettingsStore.shared.registerAccount(account, basePath: basePath)
        XCTAssertTrue(PGTestSettings.accountToggle.value(for: account))
        // Extensions still never write.
        XCTAssertEqual(self.directory.storedValues(accountFile)?["test.accountToggle"] as? Bool, true)
    }

    /// In the app memory is the truth (it may hold changes not written yet): no reload.
    func testAppDoesNotReloadFromDisk() {
        PGTestSettings.shared.set(true)
        self.directory.writeFile(self.directory.sharedFilePath, "{\"version\":1,\"values\":{}}")
        PGSettingsStore.shared.reloadFromDisk()
        XCTAssertTrue(PGTestSettings.shared.value)
    }

    func testDamagedFileIsMovedAsideAndDefaultsAreUsed() {
        self.directory.writeFile(self.directory.globalFilePath, "{not json")
        self.reload()
        XCTAssertEqual(PGTestSettings.counter.value, 7)
        XCTAssertTrue(FileManager.default.fileExists(atPath: self.directory.globalFilePath + ".damaged"))

        PGTestSettings.counter.set(8)
        PGSettingsStore.shared.flushSynchronously()
        XCTAssertEqual(self.directory.storedValues(self.directory.globalFilePath)?["test.counter"] as? Int, 8)
    }

    func testNewerFileFormatIsNeverOverwritten() {
        let text = "{\"version\":2,\"values\":{\"test.counter\":21}}"
        self.directory.writeFile(self.directory.globalFilePath, text)
        self.reload()
        XCTAssertEqual(PGTestSettings.counter.value, 21)
        PGTestSettings.counter.set(22)
        PGSettingsStore.shared.flushSynchronously()
        let data = FileManager.default.contents(atPath: self.directory.globalFilePath)
        XCTAssertEqual(data.map { String(decoding: $0, as: UTF8.self) }, text)
    }

    func testStoredValueOfAnotherTypeReadsTheDefault() {
        self.directory.writeFile(self.directory.globalFilePath, "{\"version\":1,\"values\":{\"test.counter\":\"seven\"}}")
        self.reload()
        XCTAssertEqual(PGTestSettings.counter.value, 7)
    }

    // MARK: - Accounts

    func testAccountValuesAreSeparateAndLiveInTheAccountDirectory() {
        let first = PGAccountID(rawValue: 101)
        let second = PGAccountID(rawValue: -202)
        let firstPath = self.directory.makeDirectory("telegram-data", "account-101")
        let secondPath = self.directory.makeDirectory("telegram-data", "account-202")
        PGSettingsStore.shared.registerAccount(first, basePath: firstPath)
        PGSettingsStore.shared.registerAccount(second, basePath: secondPath)
        XCTAssertEqual(PGSettingsStore.shared.registeredAccounts, [second, first])

        PGTestSettings.exceptions.set(["0:1"], for: first)
        XCTAssertEqual(PGTestSettings.exceptions.value(for: first), ["0:1"])
        XCTAssertEqual(PGTestSettings.exceptions.value(for: second), [])
        XCTAssertTrue(PGTestSettings.exceptions.isDefault(for: second))

        PGSettingsStore.shared.flushSynchronously()
        let firstFile = PGSettingsStore.accountFilePath(basePath: firstPath)
        XCTAssertEqual(self.directory.storedValues(firstFile)?["test.exceptions"] as? [String], ["0:1"])
        XCTAssertNil(self.directory.storedValues(PGSettingsStore.accountFilePath(basePath: secondPath)))
        XCTAssertNil(self.directory.storedValues(self.directory.globalFilePath)?["test.exceptions"])

        PGSettingsStore.shared.unregisterAccount(first)
        XCTAssertEqual(PGTestSettings.exceptions.value(for: first), [])
        PGSettingsStore.shared.registerAccount(first, basePath: firstPath)
        XCTAssertEqual(PGTestSettings.exceptions.value(for: first), ["0:1"])
    }

    func testAccountSignalIsPerAccount() {
        let first = PGAccountID(rawValue: 1)
        let second = PGAccountID(rawValue: 2)
        PGSettingsStore.shared.registerAccount(first, basePath: self.directory.makeDirectory("a1"))
        PGSettingsStore.shared.registerAccount(second, basePath: self.directory.makeDirectory("a2"))
        let recorder = PGSignalRecorder(PGTestSettings.accountToggle.signal(for: first))
        PGTestSettings.accountToggle.set(true, for: second)
        PGTestSettings.accountToggle.set(true, for: first)
        PGTestSettings.accountToggle.set(false, for: first)
        XCTAssertEqual(recorder.values, [false, true, false])
        recorder.dispose()
    }

    func testWriteForUnregisteredAccountIsIgnored() {
        let account = PGAccountID(rawValue: 77)
        PGTestSettings.accountToggle.set(true, for: account)
        XCTAssertFalse(PGTestSettings.accountToggle.value(for: account))
    }

    func testRemovedAccountDirectoryIsNotRecreated() {
        let account = PGAccountID(rawValue: 5)
        let basePath = self.directory.makeDirectory("telegram-data", "account-5")
        PGSettingsStore.shared.registerAccount(account, basePath: basePath)
        PGTestSettings.accountToggle.set(true, for: account)
        try? FileManager.default.removeItem(atPath: basePath)
        PGSettingsStore.shared.unregisterAccount(account)
        PGSettingsStore.shared.flushSynchronously()
        XCTAssertFalse(FileManager.default.fileExists(atPath: basePath))
    }

    // MARK: - Export / import / reset

    func testExportSkipsSecretsAndImportRestores() {
        let account = PGAccountID(rawValue: 9)
        PGSettingsStore.shared.registerAccount(account, basePath: self.directory.makeDirectory("acc9"))
        PGTestSettings.counter.set(33)
        PGTestSettings.title.set("exported")
        PGTestSettings.secret.set("hash")
        PGTestSettings.exceptions.set(["2:5"], for: account)
        PGTestSettings.accountSecret.set("token", for: account)

        let data = PGSettingsStore.shared.exportData(accounts: [account])
        let text = String(decoding: data, as: UTF8.self)
        XCTAssertFalse(text.contains("test.secret"))
        XCTAssertFalse(text.contains("test.accountSecret"))
        XCTAssertTrue(text.contains("test.counter"))

        PGSettingsStore.shared.resetAll(accounts: [account])
        XCTAssertEqual(PGTestSettings.counter.value, 7)
        XCTAssertEqual(PGTestSettings.exceptions.value(for: account), [])
        // Secrets survive "reset all".
        XCTAssertEqual(PGTestSettings.secret.value, "hash")
        XCTAssertEqual(PGTestSettings.accountSecret.value(for: account), "token")

        let diff: PGSettingsImportDiff
        do {
            diff = try PGSettingsStore.shared.importPreview(data)
        } catch {
            XCTFail("import preview failed: \(error)")
            return
        }
        let counterChange = diff.changes.first(where: { $0.key == "test.counter" })
        XCTAssertEqual(counterChange?.oldValue, "7")
        XCTAssertEqual(counterChange?.newValue, "33")
        XCTAssertEqual(counterChange?.scope, .global)
        let accountChange = diff.changes.first(where: { $0.key == "test.exceptions" })
        XCTAssertEqual(accountChange?.account, account)
        XCTAssertEqual(accountChange?.scope, .account)
        XCTAssertNil(diff.changes.first(where: { $0.key == "test.toggle" }), "unchanged values are not in the diff")

        PGSettingsStore.shared.applyImport(diff)
        XCTAssertEqual(PGTestSettings.counter.value, 33)
        XCTAssertEqual(PGTestSettings.title.value, "exported")
        XCTAssertEqual(PGTestSettings.exceptions.value(for: account), ["2:5"])
    }

    func testImportBumpsRevisionOnce() {
        PGTestSettings.counter.set(1)
        PGTestSettings.title.set("a")
        let data = PGSettingsStore.shared.exportData(accounts: [])
        PGSettingsStore.shared.resetAll(accounts: [])
        let diff = try? PGSettingsStore.shared.importPreview(data)
        XCTAssertEqual(diff?.changes.count, 2)
        let recorder = PGSignalRecorder(PGSettingsStore.shared.revision)
        if let diff = diff {
            PGSettingsStore.shared.applyImport(diff)
        }
        XCTAssertEqual(recorder.values.count, 2)
        recorder.dispose()
    }

    func testImportRejectsForeignAndNewerFiles() {
        XCTAssertThrowsError(try PGSettingsStore.shared.importPreview(Data("not json".utf8))) { error in
            XCTAssertEqual(error as? PGSettingsImportError, .invalidFormat)
        }
        XCTAssertThrowsError(try PGSettingsStore.shared.importPreview(Data("{\"format\":\"other\",\"version\":1}".utf8))) { error in
            XCTAssertEqual(error as? PGSettingsImportError, .invalidFormat)
        }
        XCTAssertThrowsError(try PGSettingsStore.shared.importPreview(Data("{\"format\":\"puregram.settings\",\"version\":2}".utf8))) { error in
            XCTAssertEqual(error as? PGSettingsImportError, .unsupportedVersion(2))
        }
    }

    func testImportSortsOutUnknownSecretAndMistypedKeys() {
        let text = """
        {"format":"puregram.settings","version":1,
         "global":{"test.counter":"many","test.secret":"stolen","nobody.knows":1,"test.toggle":true},
         "appGroup":{},"accounts":{}}
        """
        guard let diff = try? PGSettingsStore.shared.importPreview(Data(text.utf8)) else {
            XCTFail("import preview failed")
            return
        }
        XCTAssertEqual(diff.unknownKeys, ["nobody.knows"])
        XCTAssertEqual(diff.skippedKeys, ["test.counter", "test.secret"])
        XCTAssertEqual(diff.changes.map { $0.key }, ["test.toggle"])
        PGSettingsStore.shared.applyImport(diff)
        XCTAssertEqual(PGTestSettings.secret.value, "")
        XCTAssertTrue(PGTestSettings.toggle.value)
    }

    func testImportMapsTheOnlyAccountSection() {
        let here = PGAccountID(rawValue: 1000)
        PGSettingsStore.shared.registerAccount(here, basePath: self.directory.makeDirectory("acc1000"))
        let text = """
        {"format":"puregram.settings","version":1,"global":{},"appGroup":{},
         "accounts":{"555":{"test.accountToggle":true}}}
        """
        guard let diff = try? PGSettingsStore.shared.importPreview(Data(text.utf8)) else {
            XCTFail("import preview failed")
            return
        }
        XCTAssertEqual(diff.unmatchedAccounts, [])
        XCTAssertEqual(diff.changes.first?.account, here)

        let other = PGAccountID(rawValue: 2000)
        PGSettingsStore.shared.registerAccount(other, basePath: self.directory.makeDirectory("acc2000"))
        guard let ambiguous = try? PGSettingsStore.shared.importPreview(Data(text.utf8)) else {
            XCTFail("import preview failed")
            return
        }
        XCTAssertEqual(ambiguous.unmatchedAccounts, [PGAccountID(rawValue: 555)])
        guard let mapped = try? PGSettingsStore.shared.importPreview(Data(text.utf8), accountMapping: [PGAccountID(rawValue: 555): other]) else {
            XCTFail("import preview failed")
            return
        }
        XCTAssertEqual(mapped.changes.first?.account, other)
    }

    // MARK: - Registry

    func testRegistryKnowsDeclaredSettings() {
        let _ = PGLocalization.languageOverride
        let keys = PGSettingsStore.shared.registeredKeys
        XCTAssertTrue(keys.contains("test.toggle"))
        XCTAssertTrue(keys.contains("test.exceptions"))
        XCTAssertTrue(keys.contains("core.language"))
        XCTAssertTrue(PGTestSettings.restart.flags.contains(.requiresRestart))
        XCTAssertEqual(PGTestSettings.shared.scope, .appGroup)
    }

    #if DEBUG
    func testUnreadSettingsAreReported() {
        let _ = PGTestSettings.toggle.value
        let unread = PGSettingsStore.shared.debugUnreadKeys()
        XCTAssertFalse(unread.contains("test.toggle"))
        XCTAssertTrue(unread.contains("test.restart"), "declared, shown in a menu, never read: a dead toggle")
    }
    #endif

    func testKeyValidation() {
        XCTAssertTrue(PGSettingsStore.isValidKey("ghostMode.hideReadReceipts"))
        XCTAssertTrue(PGSettingsStore.isValidKey("a.b.c2"))
        XCTAssertFalse(PGSettingsStore.isValidKey("ghostMode"))
        XCTAssertFalse(PGSettingsStore.isValidKey("GhostMode.x"))
        XCTAssertFalse(PGSettingsStore.isValidKey("ghost-mode.x"))
        XCTAssertFalse(PGSettingsStore.isValidKey("ghostMode..x"))
        XCTAssertFalse(PGSettingsStore.isValidKey("ghostMode.x "))
    }

    func testReadIsCheap() {
        PGTestSettings.toggle.set(true)
        let iterations = 1_000_000
        var count = 0
        let start = CFAbsoluteTimeGetCurrent()
        for _ in 0 ..< iterations {
            if PGTestSettings.toggle.value {
                count += 1
            }
        }
        let perRead = (CFAbsoluteTimeGetCurrent() - start) / Double(iterations)
        XCTAssertEqual(count, iterations)
        // Generous bound for unoptimized test builds; the target in release is tens of nanoseconds.
        XCTAssertLessThan(perRead, 2.0e-6)
    }
}
