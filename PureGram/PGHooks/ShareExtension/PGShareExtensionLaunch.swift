// Compiled into ShareExtensionContext (filegroup //PureGram/PGHooks:ShareExtensionHookSources):
// launch of PureGram in the share extension. Accounts opened there go through `Account.init`,
// whose Core point loads their PureGram settings (PGAccountHooks).

import Foundation
import PGCore
import PGFeaturesShared

private var pgShareExtensionStarted = false

/// PURE hook target: on the main thread, before `initializeAccountManagement()` and before any
/// account is opened. The first call starts PureGram in the process; a later one (iOS may keep the
/// process for the next share) reads the settings files again.
func pgShareExtensionDidStart(appGroupPath: String) {
    assert(Thread.isMainThread)
    if pgShareExtensionStarted {
        PGCore.reloadSettings()
        return
    }
    pgShareExtensionStarted = true
    PGCore.bootstrap(PGCoreEnvironment(appGroupPath: appGroupPath, process: .share))
    PGFeaturesShared.registerForExtension()
    pgShareExtensionRegisterPhotoHandlers()
    PGHookRegistry.freeze()
}
