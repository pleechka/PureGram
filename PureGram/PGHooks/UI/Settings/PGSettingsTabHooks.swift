// The «Settings» tab: PureGram's rows (the «PureGram» entry, shortcuts) and hiding of
// Telegram's own rows. Applied by `pgSettingsTabItems` (filegroup PeerInfoScreen/) inside
// `settingsItems(...)` in PeerInfoSettingsItems.swift. Signature fixed by FOUNDATION_SPEC §4.1.

import Foundation
import UIKit
import SwiftSignalKit
import Display
import TelegramPresentationData
import AccountContext
import PGCore

public struct PGSettingsTabRow {
    /// `ownSectionAfterMyProfile`: a section of its own right after «Мой профиль» (before the
    /// dynamic rows), one row per section. `menuSection`: under the first of those rows, in its
    /// section (the client's own switches and links next to its «PureGram» entry).
    public enum Placement { case aboveMyProfile, belowMyProfile, ownSectionAfterMyProfile, menuSection, bottom }
    public let id: String
    public let placement: Placement
    public let order: Int
    public let icon: (PresentationTheme) -> UIImage?        // 30 pt tile like the neighbours
    public let title: () -> String
    public let isVisible: (AccountContext) -> Bool
    /// Not nil: the row is a switch with this value, and `action` flips it. The owner calls
    /// `PGSettingsTabHooks.invalidate()` when the value changes elsewhere.
    public let isOn: ((AccountContext) -> Bool)?
    public let action: (AccountContext, NavigationController?) -> Void
    public init(id: String, placement: Placement, order: Int,
                icon: @escaping (PresentationTheme) -> UIImage?, title: @escaping () -> String,
                isVisible: @escaping (AccountContext) -> Bool = { _ in true },
                isOn: ((AccountContext) -> Bool)? = nil,
                action: @escaping (AccountContext, NavigationController?) -> Void) {
        self.id = id
        self.placement = placement
        self.order = order
        self.icon = icon
        self.title = title
        self.isVisible = isVisible
        self.isOn = isOn
        self.action = action
    }
}

/// A row of Telegram's own Settings tab: `section` is the case name of PeerInfoScreen's
/// `SettingsSection` ("myProfile", "shortcuts", "advanced", "payment", …), `itemId` the item's id
/// inside it (see the table in HOOKS.md).
public struct PGSettingsTabItemKey: Hashable {
    public let section: String
    public let itemId: AnyHashable

    public init(section: String, itemId: AnyHashable) {
        self.section = section
        self.itemId = itemId
    }
}

public enum PGSettingsTabHooks {
    public static let rows = PGHookPoint<PGSettingsTabRow>("settingsTab.rows")

    /// Policy: `true` hides one of Telegram's own rows («Скрыть в настройках»). Asked for every row
    /// on every rebuild of the tab: answer from a snapshot.
    public static let hiddenItem = PGHookPoint<(PGSettingsTabItemKey, AccountContext) -> Bool>("settingsTab.hiddenItem")

    /// The visible rows of a placement, in `order`.
    public static func visibleRows(placement: PGSettingsTabRow.Placement, context: AccountContext) -> [PGSettingsTabRow] {
        if PGSettingsTabHooks.rows.isEmpty {
            return []
        }
        return PGSettingsTabHooks.rows.handlers.filter { row in
            return row.placement == placement && row.isVisible(context)
        }.sorted(by: { $0.order < $1.order })
    }

    public static func isItemHidden(_ key: PGSettingsTabItemKey, context: AccountContext) -> Bool {
        for handler in PGSettingsTabHooks.hiddenItem.handlers {
            if handler(key, context) {
                return true
            }
        }
        return false
    }
}

/// A per-account row of the Settings tab (shortcuts to chats, mini apps, sites). Built from cached
/// values on every rebuild of the tab; the provider calls `PGSettingsTabHooks.invalidate()` when
/// something visible changed.
public struct PGSettingsTabDynamicRow {
    public let id: String
    public let title: String
    public let label: String?
    /// 30 pt, already rounded / tiled by the provider; nil = no icon yet.
    public let icon: UIImage?
    public let action: (AccountContext, NavigationController?) -> Void

    public init(id: String, title: String, label: String?, icon: UIImage?, action: @escaping (AccountContext, NavigationController?) -> Void) {
        self.id = id
        self.title = title
        self.label = label
        self.icon = icon
        self.action = action
    }
}

extension PGSettingsTabHooks {
    /// Providers (all, in registration order): rows of a section right below «Мой профиль».
    /// Called on the main thread on every rebuild of the tab: answer from caches.
    public static let dynamicRows = PGHookPoint<(AccountContext, PresentationData) -> [PGSettingsTabDynamicRow]>("settingsTab.dynamicRows")

    /// Transformer: the order of Telegram's own rows inside one section (`section` as in
    /// `PGSettingsTabItemKey`), given their ids in Telegram's order. Must return the same ids;
    /// a result that loses or adds ids is ignored.
    public static let itemOrder = PGHookPoint<(String, [AnyHashable], AccountContext) -> [AnyHashable]>("settingsTab.itemOrder")

    /// Re-emits when a feature changed what the tab shows (main thread).
    public static var revision: Signal<Int, NoError> {
        return pgSettingsTabRevisionPromise.get()
    }

    /// Rebuilds the Settings tab (hidden rows, order, dynamic rows changed). Main thread.
    public static func invalidate() {
        assert(Thread.isMainThread)
        pgSettingsTabRevisionValue += 1
        pgSettingsTabRevisionPromise.set(pgSettingsTabRevisionValue)
    }

    /// True when some feature changes the tab beyond static rows (the tab then listens to `revision`).
    public static var changesTab: Bool {
        if PGSettingsTabHooks.rows.handlers.contains(where: { $0.placement == .menuSection || $0.isOn != nil }) {
            return true
        }
        return !PGSettingsTabHooks.dynamicRows.isEmpty || !PGSettingsTabHooks.itemOrder.isEmpty || !PGSettingsTabHooks.hiddenItem.isEmpty
    }
}

private let pgSettingsTabRevisionPromise = ValuePromise<Int>(0, ignoreRepeated: true)
private var pgSettingsTabRevisionValue = 0
