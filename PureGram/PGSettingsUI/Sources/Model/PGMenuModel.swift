import Foundation
import UIKit
import Display
import TelegramPresentationData
import PGCore

// Declarative menu model: category → tab → section → row.
// Features register rows into existing sections (and may add deeper tabs); the screens are
// generated from the registry. Order is always the declared sparse `order`, never array position.

public enum PGMenuCategory: String, CaseIterable {
    case privacy
    case messages
    case media
    case appearance
    case security
    case more
}

public struct PGMenuTabID: Hashable, RawRepresentable {
    public let rawValue: String

    public init(rawValue: String) {
        self.rawValue = rawValue
    }

    public init(_ rawValue: String) {
        self.rawValue = rawValue
    }
}

public struct PGMenuSectionID: Hashable, RawRepresentable {
    public let rawValue: String

    public init(rawValue: String) {
        self.rawValue = rawValue
    }

    public init(_ rawValue: String) {
        self.rawValue = rawValue
    }
}

/// A screen of the menu: the root, a category or a tab.
public enum PGMenuScreenID: Hashable {
    case root
    case category(PGMenuCategory)
    case tab(PGMenuTabID)
}

/// Menu row icon. Always rendered as a 24 pt template glyph tinted with `pgMenuIconColor(theme:)`.
public enum PGMenuIcon: Equatable {
    /// A glyph from the app asset catalog (Telegram's own glyphs, e.g. "Chat/Context Menu/Eye").
    case bundle(String)
    /// An SF Symbol available on iOS 15.
    case system(String)
    /// PureGram's mark from this module's assets.
    case mark
}

public struct PGMenuChoiceOption {
    public let value: String
    public let title: () -> String

    public init(value: String, title: @escaping () -> String) {
        self.value = value
        self.title = title
    }
}

public struct PGMenuCardOption {
    public let value: String
    public let title: () -> String
    /// Drawn inside the card; called with the current theme, keep it cheap or cache it.
    public let image: (PresentationTheme) -> UIImage?

    public init(value: String, title: @escaping () -> String, image: @escaping (PresentationTheme) -> UIImage?) {
        self.value = value
        self.title = title
        self.image = image
    }
}

/// Binds a row to a PGSetting or to a PGAccountSetting of the account the menu is open for.
public struct PGMenuBinding<Value: PGSettingValue> {
    public let key: String
    public let requiresRestart: Bool
    let read: (PGAccountID) -> Value
    let write: (Value, PGAccountID) -> Void
    let isDefaultValue: (PGAccountID) -> Bool
    let resetValue: (PGAccountID) -> Void

    public static func global(_ setting: PGSetting<Value>) -> PGMenuBinding<Value> {
        return PGMenuBinding<Value>(
            key: setting.key,
            requiresRestart: setting.flags.contains(.requiresRestart),
            read: { _ in
                return setting.value
            },
            write: { value, _ in
                setting.set(value)
            },
            isDefaultValue: { _ in
                return setting.isDefault
            },
            resetValue: { _ in
                setting.reset()
            }
        )
    }

    public static func account(_ setting: PGAccountSetting<Value>) -> PGMenuBinding<Value> {
        return PGMenuBinding<Value>(
            key: setting.key,
            requiresRestart: setting.flags.contains(.requiresRestart),
            read: { account in
                return setting.value(for: account)
            },
            write: { value, account in
                setting.set(value, for: account)
            },
            isDefaultValue: { account in
                return setting.isDefault(for: account)
            },
            resetValue: { account in
                setting.reset(for: account)
            }
        )
    }

    public func value(in context: PGMenuContext) -> Value {
        return self.read(context.accountID)
    }

    /// Writes through the registry; the menu rebuilds from `PGSettingsStore.shared.revision`.
    public func set(_ value: Value, in context: PGMenuContext) {
        if self.requiresRestart {
            let current = self.read(context.accountID)
            PGMenuRestartTracker.shared.noteBeforeChange(key: self.key, launchValue: current)
        }
        self.write(value, context.accountID)
    }

    public func isDefault(in context: PGMenuContext) -> Bool {
        return self.isDefaultValue(context.accountID)
    }

    public func reset(in context: PGMenuContext) {
        if self.requiresRestart {
            let current = self.read(context.accountID)
            PGMenuRestartTracker.shared.noteBeforeChange(key: self.key, launchValue: current)
        }
        self.resetValue(context.accountID)
    }

    func isPendingRestart(in context: PGMenuContext) -> Bool {
        guard self.requiresRestart else {
            return false
        }
        return PGMenuRestartTracker.shared.differsFromLaunch(key: self.key, current: self.read(context.accountID))
    }
}

/// Type-erased view of a binding, used for the navbar reset button, «Нужен перезапуск» and duplicate checks.
struct PGMenuAnyBinding {
    let key: String
    let isDefault: (PGMenuContext) -> Bool
    let reset: (PGMenuContext) -> Void
    let isPendingRestart: (PGMenuContext) -> Bool

    init<Value>(_ binding: PGMenuBinding<Value>) {
        self.key = binding.key
        self.isDefault = { context in
            return binding.isDefault(in: context)
        }
        self.reset = { context in
            binding.reset(in: context)
        }
        self.isPendingRestart = { context in
            return binding.isPendingRestart(in: context)
        }
    }
}

public enum PGMenuRowKind {
    case toggle(PGMenuBinding<Bool>)
    /// ≤ 6 options → action sheet, more → a list screen. The current value is shown in accent color.
    case choice(PGMenuBinding<String>, options: [PGMenuChoiceOption])
    /// Ticks update only the previews of the screen; the setting is written on release.
    case slider(PGMenuBinding<Double>, range: ClosedRange<Double>, step: Double, format: (Double) -> String)
    /// «Кнопка с подписью»: icon + title + grey subtitle, no chevron.
    case tab(PGMenuTabID)
    case action((PGMenuContext) -> Void)
    /// Master switch with an «N/M» counter; children must be `.toggle` rows.
    case expandableGroup(master: PGMenuBinding<Bool>, children: [PGMenuRow])
    /// The same block without a master switch (2026-10-27): the title, a summary on the right made by
    /// `summary` from the visible children (not called, and nothing shown, while none is on), a
    /// chevron; a tap opens the children in place. Children must be `.toggle` rows.
    case expandableList(children: [PGMenuRow], summary: (PGMenuGroupCount) -> String)
    case preview(PGMenuPreview)
    /// Escape hatch: build any list item. Use `context.sectionId` and `context.itemListPresentationData`.
    case custom((PGMenuContext) -> ListViewItem)
    /// Discrete slider with a label above every tick (2…6 options).
    case discreteChoice(PGMenuBinding<String>, options: [PGMenuChoiceOption])
    /// N cards with a picture, one selected.
    case cards(PGMenuBinding<String>, options: [PGMenuCardOption])
}

public struct PGMenuRow {
    /// Globally unique, "<feature>.<row>". Also the search target and the highlight tag.
    public let id: String
    public let section: PGMenuSectionID
    /// Sparse, step 100. The position on screen is `order`, never array arithmetic.
    public let order: Int
    /// PGStrings accessor, evaluated at display time.
    public let title: () -> String
    /// Grey subtitle; text examples «привет → ПРИВЕТ» go here.
    public let subtitle: (() -> String)?
    public let icon: PGMenuIcon?
    public let kind: PGMenuRowKind
    public let isVisible: ((PGMenuContext) -> Bool)?
    public let searchKeywords: () -> [String]
    /// Accent label on the right of `.tab` / `.action` rows. Must reflect the feature's own state.
    public let label: ((PGMenuContext) -> String?)?
    public let isEnabled: ((PGMenuContext) -> Bool)?
    /// Red action row (resets, deletions). Only meaningful for `.action`.
    public let isDestructive: Bool

    public init(
        id: String,
        section: PGMenuSectionID,
        order: Int,
        title: @escaping () -> String,
        subtitle: (() -> String)? = nil,
        icon: PGMenuIcon? = nil,
        kind: PGMenuRowKind,
        isVisible: ((PGMenuContext) -> Bool)? = nil,
        searchKeywords: @escaping () -> [String] = { [] },
        label: ((PGMenuContext) -> String?)? = nil,
        isEnabled: ((PGMenuContext) -> Bool)? = nil,
        isDestructive: Bool = false
    ) {
        self.id = id
        self.section = section
        self.order = order
        self.title = title
        self.subtitle = subtitle
        self.icon = icon
        self.kind = kind
        self.isVisible = isVisible
        self.searchKeywords = searchKeywords
        self.label = label
        self.isEnabled = isEnabled
        self.isDestructive = isDestructive
    }

    /// The children of an expandable row (with or without a master switch); nil for any other row.
    var groupChildren: [PGMenuRow]? {
        switch self.kind {
        case let .expandableGroup(_, children):
            return children
        case let .expandableList(children, _):
            return children
        default:
            return nil
        }
    }

    var isToggle: Bool {
        if case .toggle = self.kind {
            return true
        } else {
            return false
        }
    }

    var anyBindings: [PGMenuAnyBinding] {
        switch self.kind {
        case let .toggle(binding):
            return [PGMenuAnyBinding(binding)]
        case let .choice(binding, _):
            return [PGMenuAnyBinding(binding)]
        case let .slider(binding, _, _, _):
            return [PGMenuAnyBinding(binding)]
        case let .discreteChoice(binding, _):
            return [PGMenuAnyBinding(binding)]
        case let .cards(binding, _):
            return [PGMenuAnyBinding(binding)]
        case let .expandableGroup(master, children):
            var result = [PGMenuAnyBinding(master)]
            for child in children {
                result.append(contentsOf: child.anyBindings)
            }
            return result
        case let .expandableList(children, _):
            var result: [PGMenuAnyBinding] = []
            for child in children {
                result.append(contentsOf: child.anyBindings)
            }
            return result
        case .tab, .action, .preview, .custom:
            return []
        }
    }
}

/// Segment of a tab screen with parallel views («Чаты / Папки / Типы чатов»), shown in the navbar.
public struct PGMenuSegment {
    public let id: String
    public let title: () -> String

    public init(id: String, title: @escaping () -> String) {
        self.id = id
        self.title = title
    }
}

/// Header of a sub-screen: an emoji or a bundled animated sticker over a short text.
public struct PGMenuTopView {
    public enum Content: Equatable {
        case emoji(String)
        /// Name of a bundled `.tgs` (as `AnimatedStickerNodeLocalFileSource(name:)` expects).
        case animation(String)
    }

    public let content: Content
    public let text: () -> String

    public init(content: Content, text: @escaping () -> String) {
        self.content = content
        self.text = text
    }
}

public struct PGMenuTabDescriptor {
    public let id: PGMenuTabID
    /// The screen this tab is opened from (a category, or a tab for deeper feature tabs).
    public let parent: PGMenuScreenID
    public let title: () -> String
    public let topView: PGMenuTopView?
    public let segments: [PGMenuSegment]
    /// Optional fully custom screen (history lists, editors). `nil` = generated from sections.
    public let makeScreen: ((PGMenuContext) -> ViewController)?
    public let searchKeywords: () -> [String]

    public init(
        id: PGMenuTabID,
        parent: PGMenuScreenID,
        title: @escaping () -> String,
        topView: PGMenuTopView? = nil,
        segments: [PGMenuSegment] = [],
        makeScreen: ((PGMenuContext) -> ViewController)? = nil,
        searchKeywords: @escaping () -> [String] = { [] }
    ) {
        self.id = id
        self.parent = parent
        self.title = title
        self.topView = topView
        self.segments = segments
        self.makeScreen = makeScreen
        self.searchKeywords = searchKeywords
    }
}

public struct PGMenuSectionDescriptor {
    public let id: PGMenuSectionID
    public let screen: PGMenuScreenID
    /// Sparse, step 100.
    public let order: Int
    /// `nil` = shown in every segment of the screen.
    public let segment: String?
    public let header: (() -> String)?
    public let footer: ((PGMenuContext) -> String?)?
    public let isVisible: ((PGMenuContext) -> Bool)?

    public init(
        id: PGMenuSectionID,
        screen: PGMenuScreenID,
        order: Int,
        segment: String? = nil,
        header: (() -> String)? = nil,
        footer: ((PGMenuContext) -> String?)? = nil,
        isVisible: ((PGMenuContext) -> Bool)? = nil
    ) {
        self.id = id
        self.screen = screen
        self.order = order
        self.segment = segment
        self.header = header
        self.footer = footer
        self.isVisible = isVisible
    }
}
