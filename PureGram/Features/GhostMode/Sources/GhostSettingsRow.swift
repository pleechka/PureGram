import Foundation
import UIKit
import Display
import SwiftSignalKit
import TelegramCore
import TelegramPresentationData
import AccountContext
import PGCore
import PGHooks
import PGFeaturesShared

/// The «Режим призрака» switch in Telegram's Settings, under the «PureGram» entry. Can be taken off
/// there with «Показывать в Настройках» (`PGGhostSettings.showsInSettings`).
enum PGGhostSettingsRow {
    private static let icon = renderSettingsIcon(name: "Item List/Icons/View", backgroundColors: [UIColor(rgb: 0x5E5CE6)])
    private static var refreshDisposables: [PGAccountID: Disposable] = [:]

    static func register() {
        PGSettingsTabHooks.rows.register(PGSettingsTabRow(
            id: "ghostMode.switch",
            placement: .menuSection,
            order: 100,
            icon: { _ in
                return PGGhostSettingsRow.icon
            },
            title: {
                return PGStrings.GhostMode.Menu.group
            },
            isVisible: { _ in
                return PGGhostSettings.showsInSettings.value
            },
            isOn: { context in
                return PGGhostSettings.isEnabled.value(for: context.account.id.pg)
            },
            action: { context, _ in
                let account = context.account.id.pg
                PGGhostPolicy.setEnabled(!PGGhostSettings.isEnabled.value(for: account), account: account)
            }
        ))

        // The switch follows ghost mode turned on or off anywhere else (the menu, a chat button, a
        // shortcut), and the row comes and goes with its own setting.
        PGLifecycleHooks.rootControllersDidLoad.register({ context, _ in
            let account = context.account.id.pg
            PGGhostSettingsRow.refreshDisposables[account]?.dispose()
            PGGhostSettingsRow.refreshDisposables[account] = (combineLatest(PGGhostSettings.isEnabled.signal(for: account), PGGhostSettings.showsInSettings.signal)
            |> map { isEnabled, isShown -> [Bool] in
                return [isEnabled, isShown]
            }
            |> distinctUntilChanged
            |> deliverOnMainQueue).start(next: { _ in
                PGSettingsTabHooks.invalidate()
            })
        })
    }
}
