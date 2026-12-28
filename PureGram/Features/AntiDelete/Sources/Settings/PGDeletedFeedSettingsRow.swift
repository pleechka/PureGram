import Foundation
import UIKit
import Display
import SwiftSignalKit
import TelegramPresentationData
import AccountContext
import PGCore
import PGHooks
import PGFeaturesShared

/// «Удалённые сообщения» in Telegram's Settings, under the «PureGram» entry. Can be taken
/// off there with «Показывать в Настройках» (`PGAntiDeleteSettings.showsFeedInSettings`).
enum PGDeletedFeedSettingsRow {
    private static let icon = renderSettingsIcon(name: "Item List/Icons/Delete", backgroundColors: [UIColor(rgb: 0xFF453A)])
    private static var disposable: Disposable?

    static func register() {
        PGSettingsTabHooks.rows.register(PGSettingsTabRow(
            id: "antiDelete.feed",
            placement: .menuSection,
            order: 200,
            icon: { _ in
                return PGDeletedFeedSettingsRow.icon
            },
            title: {
                return PGStrings.AntiDelete.Feed.title
            },
            isVisible: { _ in
                return PGAntiDeleteSettings.showsFeedInSettings.value
            },
            action: { context, navigationController in
                navigationController?.pushViewController(pgMakeDeletedFeedController(context: context))
            }
        ))
        PGLifecycleHooks.rootControllersDidLoad.register({ _, _ in
            if PGDeletedFeedSettingsRow.disposable != nil {
                return
            }
            PGDeletedFeedSettingsRow.disposable = (PGAntiDeleteSettings.showsFeedInSettings.signal
            |> distinctUntilChanged
            |> deliverOnMainQueue).start(next: { _ in
                PGSettingsTabHooks.invalidate()
            })
        })
    }
}
