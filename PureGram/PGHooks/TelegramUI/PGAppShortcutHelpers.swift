// Compiled into TelegramUI (filegroup //PureGram/PGHooks:TelegramUIHookSources): call-site helpers
// of `PGAppShortcutHooks` (home-screen quick actions, OWN1108-B item 4) in AppDelegate.

import Foundation
import UIKit
import SwiftSignalKit
import AccountContext
import PGHooks

/// iOS shows at most four quick actions on the icon.
private let pgQuickActionLimit = 4

/// PURE hook target: AppDelegate's quick actions — the features' items of the active account go first,
/// nearest to the icon; when the total passes four, Telegram's least needed ones make room: «App Icon»
/// (PureGram ships one icon), then «New Message». Re-emits whenever a feature's list changes. Without
/// providers: Telegram's items unchanged.
func pgApplicationShortcutItems(_ items: [ApplicationShortcutItem], context: AccountContext) -> Signal<[ApplicationShortcutItem], NoError> {
    if PGAppShortcutHooks.items.isEmpty {
        return .single(items)
    }
    return PGAppShortcutHooks.itemsSignal(context: context)
    |> map { features -> [ApplicationShortcutItem] in
        if features.isEmpty {
            return items
        }
        var result: [ApplicationShortcutItem] = features.map { feature in
            return ApplicationShortcutItem(type: .pgFeature, title: feature.title, subtitle: feature.subtitle, pgFeatureItem: feature)
        }
        var rest = items
        for dropped in [ApplicationShortcutItemType.appIcon, ApplicationShortcutItemType.compose] where result.count + rest.count > pgQuickActionLimit {
            rest.removeAll(where: { $0.type == dropped })
        }
        result.append(contentsOf: rest)
        return Array(result.prefix(pgQuickActionLimit))
    }
}

/// PURE hook target: `AppDelegate.handleShortcutItem` — a feature's quick action. Announced at once (a
/// cold launch has no account yet), performed with the first authorized context and not held behind the
/// passcode lock: the actions only take away what the app reveals (ghost mode). False = Telegram's own.
func pgHandleFeatureShortcutItem(_ shortcutItem: UIApplicationShortcutItem, authorizedContext: Signal<AuthorizedApplicationContext?, NoError>, completionHandler: @escaping (Bool) -> Void) -> Bool {
    let type = shortcutItem.type
    if !PGAppShortcutHooks.isFeatureShortcut(type) {
        return false
    }
    PGAppShortcutHooks.notifyWillPerform(type)
    let _ = (authorizedContext
    |> filter { $0 != nil }
    |> take(1)
    |> deliverOnMainQueue).start(next: { authorized in
        guard let authorized else {
            completionHandler(false)
            return
        }
        completionHandler(PGAppShortcutHooks.performFeatureShortcut(type, context: authorized.context))
    })
    return true
}
