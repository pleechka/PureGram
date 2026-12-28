import Foundation

/// The process PGCore runs in. Extensions only read settings and never run migrations.
public enum PGProcessKind: String {
    case app
    case notificationService
    case notificationContent
    case share
    case widget
    case intents
    case broadcastUpload
    case other

    public var isApp: Bool {
        return self == .app
    }
}

public struct PGCoreEnvironment {
    /// Path of the App Group container (`group.<base bundle id>`).
    public let appGroupPath: String
    public let process: PGProcessKind

    public init(appGroupPath: String, process: PGProcessKind) {
        self.appGroupPath = appGroupPath
        self.process = process
    }

    var puregramPath: String {
        return (self.appGroupPath as NSString).appendingPathComponent(PGEarlierData.folderName)
    }

    var settingsDirectoryPath: String {
        return (self.puregramPath as NSString).appendingPathComponent("settings")
    }

    var inboxDirectoryPath: String {
        return (self.puregramPath as NSString).appendingPathComponent("inbox")
    }
}

/// Entry points called once per process from the launch path (see FOUNDATION_SPEC §2).
public enum PGCore {
    private static let lock = PGUnfairLock()
    private static var currentEnvironment: PGCoreEnvironment?

    /// The environment passed to `bootstrap`, or nil before it.
    public static var environment: PGCoreEnvironment? {
        return PGCore.lock.withLock {
            return PGCore.currentEnvironment
        }
    }

    /// Loads the settings files of this process. Call first, before any feature registers.
    public static func bootstrap(_ environment: PGCoreEnvironment) {
        let isFirst = PGCore.lock.withLock { () -> Bool in
            if PGCore.currentEnvironment != nil {
                return false
            }
            PGCore.currentEnvironment = environment
            return true
        }
        if !isFirst {
            assertionFailure("PGCore.bootstrap must be called once")
            return
        }
        PGLog.bootstrap(process: environment.process)
        // Before the first file is read: the folders of builds up to 3740 had another name.
        PGEarlierData.moveFolder(in: environment.appGroupPath)
        if environment.process.isApp {
            for directory in [FileManager.SearchPathDirectory.applicationSupportDirectory, .cachesDirectory] {
                if let path = NSSearchPathForDirectoriesInDomains(directory, .userDomainMask, true).first {
                    PGEarlierData.moveFolder(in: path)
                }
            }
        }
        PGSettingsStore.shared.bootstrap(environment)
        // Registers core.language and resolves the language before the first string is read.
        let _ = PGLocalization.shared
    }

    /// Extensions: reads the settings files again (iOS reuses an extension's process for the next
    /// request while the app goes on changing them). Call at the start of every request after the
    /// first; does nothing in the app.
    public static func reloadSettings() {
        PGSettingsStore.shared.reloadFromDisk()
    }

    /// Runs the registered one-time migrations. App process only, after
    /// all modules have registered (`PGFeatures.registerAll()`).
    public static func runGlobalMigrations() {
        PGMigrations.runPending()
    }
}
