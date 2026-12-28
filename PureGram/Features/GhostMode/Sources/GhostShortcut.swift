import Foundation
import SwiftSignalKit
import TelegramCore
import AccountContext
import PGCore
import PGHooks
import PGFeaturesShared

/// «Войти с призраком» on the app icon (OWN1108-B item 4): offered while ghost mode of the active
/// account is off, gone as soon as it is on. A tap turns ghost mode on exactly as the master switch of
/// the menu does (`PGGhostSettings.isEnabled`; everything that follows the setting follows it), and the
/// app opens as usual. On a cold launch the presence starts before the action reaches the account, so
/// "online" is held back from the tap until ghost mode is on.
enum PGGhostShortcut {
    static let enterType = "puregram.ghostMode.enter"

    static func register() {
        PGAppShortcutHooks.items.register({ context in
            let account = context.account.id.pg
            return combineLatest(PGGhostSettings.isEnabled.signal(for: account), PGLocalization.shared.languageCodeSignal)
            |> map { isEnabled, _ -> [PGAppShortcutItem] in
                if isEnabled {
                    return []
                }
                return [PGAppShortcutItem(type: PGGhostShortcut.enterType, title: PGStrings.GhostMode.Shortcut.enter, systemImageName: "eye.slash")]
            }
        })
        PGAppShortcutHooks.willPerform.register({ type in
            if type == PGGhostShortcut.enterType {
                PGGhostPresence.shared.holdForLaunchShortcut()
            }
        })
        PGAppShortcutHooks.perform.register({ type, context in
            if type != PGGhostShortcut.enterType {
                return false
            }
            let account = context.account.id.pg
            if !PGGhostSettings.isEnabled.value(for: account) {
                PGGhostPolicy.setEnabled(true, account: account)
            }
            PGGhostPresence.shared.releaseLaunchShortcutHold()
            return true
        })
    }
}
