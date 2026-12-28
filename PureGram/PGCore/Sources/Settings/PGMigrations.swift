import Foundation

/// One-time changes of stored settings: a value that moved to another key or got another form. Each
/// feature registers its own in its `register()`; PGCore only runs them.
///
///     PGMigrations.registerGlobal(id: "messageMenu.order.v1") {
///         …
///     }
///
/// A migration runs once: its id is stored in `global.json` (account migrations: in the account's
/// file) after the body returns. Ids are stable; to migrate again, register a new id. Bodies run
/// in the app process only, global ones on the launch thread, account ones on the thread that
/// creates the `Account`; they may only read and write the client's own settings.
public enum PGMigrations {
    private struct GlobalEntry {
        let id: String
        let body: () -> Void
    }

    private struct AccountEntry {
        let id: String
        let body: (PGAccountID) -> Void
    }

    private static let lock = PGUnfairLock()
    private static var globalEntries: [GlobalEntry] = []
    private static var accountEntries: [AccountEntry] = []

    static let completedGlobal = PGSetting<[String]>("core.migrations.done", default: [], flags: [.noExport])
    static let completedAccount = PGAccountSetting<[String]>("core.migrations.accountDone", default: [], flags: [.noExport])

    /// `id` is unique and stable ("messageMenu.order.v1"). Runs once, the flag is stored in global.json.
    public static func registerGlobal(id: String, _ body: @escaping () -> Void) {
        let isDuplicate = PGMigrations.lock.withLock { () -> Bool in
            if PGMigrations.globalEntries.contains(where: { $0.id == id }) {
                return true
            }
            PGMigrations.globalEntries.append(GlobalEntry(id: id, body: body))
            return false
        }
        assert(!isDuplicate, "Duplicate migration id \(id)")
    }

    /// Runs once per account, when the account registers (and for accounts registered before the
    /// migration was declared, from `PGCore.runGlobalMigrations()`).
    public static func registerAccount(id: String, _ body: @escaping (PGAccountID) -> Void) {
        let isDuplicate = PGMigrations.lock.withLock { () -> Bool in
            if PGMigrations.accountEntries.contains(where: { $0.id == id }) {
                return true
            }
            PGMigrations.accountEntries.append(AccountEntry(id: id, body: body))
            return false
        }
        assert(!isDuplicate, "Duplicate migration id \(id)")
    }

    /// `PGCore.runGlobalMigrations()`: every pending global migration, then the pending account
    /// migrations of the accounts already registered. App process only.
    static func runPending() {
        guard PGSettingsStore.shared.processKind == .app else {
            return
        }
        let entries = PGMigrations.lock.withLock {
            return PGMigrations.globalEntries
        }
        var completed = PGMigrations.completedGlobal.value
        var didRun = false
        for entry in entries where !completed.contains(entry.id) {
            PGLog.info("migrations", "running \(entry.id)")
            entry.body()
            completed.append(entry.id)
            didRun = true
        }
        if didRun {
            PGMigrations.completedGlobal.set(completed)
        }
        for account in PGSettingsStore.shared.registeredAccounts {
            PGMigrations.runPendingAccountMigrations(for: account)
        }
        if didRun {
            PGSettingsStore.shared.flush()
        }
    }

    static func runPendingAccountMigrations(for account: PGAccountID) {
        guard PGSettingsStore.shared.processKind == .app else {
            return
        }
        let entries = PGMigrations.lock.withLock {
            return PGMigrations.accountEntries
        }
        if entries.isEmpty {
            return
        }
        var completed = PGMigrations.completedAccount.value(for: account)
        var didRun = false
        for entry in entries where !completed.contains(entry.id) {
            PGLog.info("migrations", "running \(entry.id) for an account")
            entry.body(account)
            completed.append(entry.id)
            didRun = true
        }
        if didRun {
            PGMigrations.completedAccount.set(completed, for: account)
        }
    }

    /// Tests only.
    static func resetForTesting() {
        PGMigrations.lock.withLock {
            PGMigrations.globalEntries.removeAll()
            PGMigrations.accountEntries.removeAll()
        }
    }
}
