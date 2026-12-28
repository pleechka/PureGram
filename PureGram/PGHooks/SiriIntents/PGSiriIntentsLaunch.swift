// Compiled into IntentsExtensionLib (filegroup //PureGram/PGHooks:SiriIntentsHookSources):
// launch of PureGram in the Siri intents extension. «Mark as read» from Siri goes through
// `applyMaxReadIndexInteractively` → `PGPresenceHooks.sendReadReceipt`, whose ghost-mode handler
// lives in PGFeaturesShared; without this launch the point is empty there and Siri reads past
// ghost mode. Accounts opened by the extension go through `Account.init` (PGAccountHooks).

import Foundation
import PGCore
import PGFeaturesShared

private var pgSiriIntentsStarted = false
private let pgSiriIntentsLock = NSLock()

/// PURE hook target: before `initializeAccountManagement()` and before any account is opened. The
/// first call starts PureGram in the process; a later one (iOS keeps the process for the next
/// request) reads the settings files again, so chat protection and ghost mode changed in the app
/// apply at once.
func pgSiriIntentsDidStart(appGroupPath: String) {
    pgSiriIntentsLock.lock()
    defer {
        pgSiriIntentsLock.unlock()
    }
    if pgSiriIntentsStarted {
        PGCore.reloadSettings()
        return
    }
    pgSiriIntentsStarted = true
    PGCore.bootstrap(PGCoreEnvironment(appGroupPath: appGroupPath, process: .intents))
    // Handlers register on the main thread (PGHookPoint contract).
    if Thread.isMainThread {
        PGFeaturesShared.registerForExtension()
    } else {
        DispatchQueue.main.sync {
            PGFeaturesShared.registerForExtension()
        }
    }
    PGHookRegistry.freeze()
}
