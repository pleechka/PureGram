import Foundation
import UIKit
import Display
import TelegramPresentationData
import AccountContext
import PGCore
import PGHooks

/// Entry point of the module. `PGFeatures.registerAll()` calls `register()` first, before any
/// feature registers its rows (FOUNDATION_SPEC §2, §5.4).
public enum PGSettingsUI {
    private static var isRegistered = false

    public static func register() {
        assert(Thread.isMainThread)
        if self.isRegistered {
            return
        }
        self.isRegistered = true

        // The «PureGram» row in Telegram's Settings: a section of its own right after «My Profile»
        // (owner, 2026-10-28), the standard 30 pt tile.
        PGSettingsTabHooks.rows.register(PGSettingsTabRow(
            id: "puregram.menu",
            placement: .ownSectionAfterMyProfile,
            order: 0,
            icon: { _ in
                return pgSettingsTileIcon()
            },
            title: {
                return PGStrings.Menu.title
            },
            action: { context, navigationController in
                navigationController?.pushViewController(pgMakeSettingsController(context: context))
            }
        ), order: 0)

        pgRegisterMenuSkeleton()
        pgRegisterBuiltInRows()
        pgRegisterLicensesTab()
    }

    /// Categories and tabs without rows are hidden, so nothing dead is ever reachable. The demo
    /// registration (`Demo/`) turns this on to show the whole skeleton before the features exist.
    public static var showsEmptyScreens: Bool {
        get {
            return PGMenuStorage.shared.showsEmptyTabs
        }
        set {
            PGMenuStorage.shared.showsEmptyTabs = newValue
        }
    }
}

/// Screens that live above this module in the dependency graph. Filled at launch from TelegramUI
/// (W1-2 / orchestrator, see USAGE.md). A `nil` closure hides the row that needs it.
public final class PGSettingsUIEnvironment {
    public static let shared = PGSettingsUIEnvironment()

    /// Telegram's own language screen (`SettingsUI.LocalizationListController`), linked from
    /// «Настройки PureGram › Язык»: PureGram's language follows Telegram's by default.
    public var makeTelegramLanguageController: ((AccountContext) -> ViewController)?

    private init() {
    }
}
