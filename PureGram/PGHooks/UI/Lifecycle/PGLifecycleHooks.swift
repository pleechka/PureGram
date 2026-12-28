// App lifecycle for features that must react immediately (chat lock on leaving the app,
// overlays). Background work on return goes through `PGForegroundTaskScheduler` (PGCore), which
// throttles it — do not use `applicationDidBecomeActive` for network or disk work.

import Foundation
import UIKit
import Display
import AccountContext
import PGCore

public enum PGLifecycleHooks {
    /// Observers on the main thread.
    public static let applicationDidBecomeActive = PGHookPoint<() -> Void>("lifecycle.didBecomeActive")
    public static let applicationWillResignActive = PGHookPoint<() -> Void>("lifecycle.willResignActive")
    public static let applicationDidEnterBackground = PGHookPoint<() -> Void>("lifecycle.didEnterBackground")

    /// Observer: an account's root controllers (tab bar) were built — the place to start a
    /// feature's per-account UI machinery. Main thread.
    public static let rootControllersDidLoad = PGHookPoint<(AccountContext, NavigationController) -> Void>("lifecycle.rootControllersDidLoad")

    /// Policy: handle an opened URL (`puregram://`, `pg://`, or any other) before Telegram does.
    /// `true` = handled. Main thread.
    public static let openURL = PGHookPoint<(URL, AccountContext, NavigationController) -> Bool>("lifecycle.openURL")

    public static func handleURL(_ url: URL, context: AccountContext, navigationController: NavigationController) -> Bool {
        for handler in PGLifecycleHooks.openURL.handlers {
            if handler(url, context, navigationController) {
                return true
            }
        }
        return false
    }

    public static func notifyDidBecomeActive() {
        for handler in PGLifecycleHooks.applicationDidBecomeActive.handlers {
            handler()
        }
    }

    public static func notifyWillResignActive() {
        for handler in PGLifecycleHooks.applicationWillResignActive.handlers {
            handler()
        }
    }

    public static func notifyDidEnterBackground() {
        for handler in PGLifecycleHooks.applicationDidEnterBackground.handlers {
            handler()
        }
    }

    public static func notifyRootControllersDidLoad(context: AccountContext, navigationController: NavigationController) {
        for handler in PGLifecycleHooks.rootControllersDidLoad.handlers {
            handler(context, navigationController)
        }
    }
}

/// Order, visibility and extra tabs of the main tab bar. Height, labels and width are W2-5's
/// own edits in TabBarUI (not a frozen module).
public struct PGRootTabContext {
    public let context: AccountContext
    /// Telegram's controllers, for identification (`===`).
    public let contacts: ViewController
    public let calls: ViewController?
    public let chatList: ViewController
    public let settings: ViewController

    public init(context: AccountContext, contacts: ViewController, calls: ViewController?, chatList: ViewController, settings: ViewController) {
        self.context = context
        self.contacts = contacts
        self.calls = calls
        self.chatList = chatList
        self.settings = settings
    }
}

public enum PGRootHooks {
    /// Transformer of the tab controllers before they are set (reorder, hide, append).
    /// Keep the chat list: the app expects it.
    public static let tabControllers = PGHookPoint<(inout [ViewController], PGRootTabContext) -> Void>("root.tabControllers")

    public static func arrangeTabs(_ controllers: [ViewController], context: PGRootTabContext) -> [ViewController] {
        if PGRootHooks.tabControllers.isEmpty {
            return controllers
        }
        var result = controllers
        for handler in PGRootHooks.tabControllers.handlers {
            handler(&result, context)
        }
        if !result.contains(where: { $0 === context.chatList }) {
            assertionFailure("PGRootHooks.tabControllers removed the chat list")
            return controllers
        }
        return result
    }

    /// The index to select after `arrangeTabs`: where `preferred` ended up, or `fallback`.
    public static func selectedIndex(_ controllers: [ViewController], preferred: ViewController, fallback: Int) -> Int {
        if PGRootHooks.tabControllers.isEmpty {
            return fallback
        }
        return controllers.firstIndex(where: { $0 === preferred }) ?? fallback
    }
}
