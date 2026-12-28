import Foundation
import SwiftSignalKit
import TelegramCore
import TelegramPresentationData
import AccountContext
import ChatListUI
import PGCore
import PGHooks
import PGFeaturesShared

/// Entry point of the PGSecurity feature module. Owner: W3-4.
///
/// Settings, migrations and what the extensions need are in PGFeaturesShared
/// (`Sources/Security/`, registered before this module); here — the app: the common check
/// (`PGLocalAuthGate`), the chat lock, the secret folder, the account switch check and the account
/// button, screenshots, the passcode extras and the «Безопасность» menu.
public enum PGSecurityModule {
    private static var listRefreshDisposable: Disposable?

    /// Declares settings, menu rows, hook handlers and migrations. Called once on the main
    /// thread from `PGFeatures.registerAll()`, before `PGHookRegistry.freeze()`.
    public static func register() {
        PGSecurityMenu.register()
        PGChatLockHandlers.register()
        PGScreenshotPrivacy.register()
        PGPasscodeExtras.register()
        PGAccountSwitchGuard.shared.register()
        PGAccountHeaderButton.register()

        PGChatListHooks.folders.register({ signal, context in
            return PGSecretFolder.shared.folders(signal, context: context)
        })

        PGLifecycleHooks.rootControllersDidLoad.register({ context, _ in
            PGAuthEnvironment.shared.start(sharedContext: context.sharedContext)
            PGAccountSwitchGuard.shared.start(context: context)
            PGAccountsList.shared.start(context: context)
            PGSecretFolder.shared.startMembership(context: context)
            PGSecurityModule.observeListPolicies()
            PGStreamerMode.start()
        })
        PGLifecycleHooks.applicationDidEnterBackground.register({
            // The folder first: the chat lock covers the folder's open chats by its state.
            PGSecretFolder.shared.lockAll()
            PGChatLock.shared.applicationDidEnterBackground()
        })
        PGLifecycleHooks.applicationDidBecomeActive.register({
            PGAuthEnvironment.shared.refreshDevice()
            PGChatLock.shared.applicationDidBecomeActive()
        })
    }

    /// «Пароль на чаты» and «Защищать все чаты» change what every chat list row shows; the rows of
    /// single chats are laid out again by `PGChatListHooks.accessoryPeers`, the whole lists — by one
    /// re-emission of the PresentationData (only on these two switches, never on a timer).
    private static func observeListPolicies() {
        if PGSecurityModule.listRefreshDisposable != nil {
            return
        }
        var isFirst = true
        PGSecurityModule.listRefreshDisposable = (combineLatest(PGSecuritySharedSettings.chatLockEnabled.signal, PGSecuritySharedSettings.chatLockAllChats.signal)
        |> deliverOnMainQueue).start(next: { _, _ in
            if isFirst {
                isFirst = false
                return
            }
            PGThemeHooks.invalidate()
        })
    }
}
