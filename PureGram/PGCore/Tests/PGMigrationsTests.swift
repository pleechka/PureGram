import Foundation
import XCTest

final class PGMigrationsTests: XCTestCase {
    private var directory: PGTestDirectory!

    override func setUp() {
        super.setUp()
        PGTestSettings.touchAll()
        self.directory = PGTestDirectory()
        PGSettingsStore.shared.resetForTesting(environment: self.directory.environment())
        PGMigrations.resetForTesting()
    }

    override func tearDown() {
        PGMigrations.resetForTesting()
        PGSettingsStore.shared.flushSynchronously()
        PGSettingsStore.shared.resetForTesting(environment: nil)
        self.directory.remove()
        super.tearDown()
    }

    func testGlobalMigrationRunsOnceAndIsRemembered() {
        var runs = 0
        PGMigrations.registerGlobal(id: "test.v1") {
            runs += 1
            PGTestSettings.toggle.set(true)
        }
        PGMigrations.runPending()
        XCTAssertEqual(runs, 1)
        XCTAssertTrue(PGTestSettings.toggle.value)

        PGMigrations.runPending()
        XCTAssertEqual(runs, 1)

        // The flag survives a relaunch.
        PGSettingsStore.shared.flushSynchronously()
        PGSettingsStore.shared.resetForTesting(environment: self.directory.environment())
        PGMigrations.runPending()
        XCTAssertEqual(runs, 1)
        XCTAssertTrue(PGMigrations.completedGlobal.value.contains("test.v1"))
    }

    func testMigrationsDoNotRunInExtensions() {
        PGSettingsStore.shared.resetForTesting(environment: self.directory.environment(process: .share))
        var runs = 0
        PGMigrations.registerGlobal(id: "test.extension") {
            runs += 1
        }
        PGMigrations.runPending()
        XCTAssertEqual(runs, 0)
    }

    func testAccountMigrationRunsPerAccount() {
        let first = PGAccountID(rawValue: 11)
        let second = PGAccountID(rawValue: 12)
        PGSettingsStore.shared.registerAccount(first, basePath: self.directory.makeDirectory("a11"))
        var seen: [PGAccountID] = []
        PGMigrations.registerAccount(id: "test.account.v1") { account in
            seen.append(account)
            PGTestSettings.accountToggle.set(true, for: account)
        }
        PGMigrations.runPending()
        XCTAssertEqual(seen, [first])
        XCTAssertTrue(PGTestSettings.accountToggle.value(for: first))

        PGSettingsStore.shared.registerAccount(second, basePath: self.directory.makeDirectory("a12"))
        XCTAssertEqual(seen, [first, second])

        PGMigrations.runPending()
        XCTAssertEqual(seen, [first, second])
    }
}
