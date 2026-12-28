import Foundation
import PresentationDataUtils
import UIKit
import Display
import SwiftSignalKit
import TelegramCore
import TelegramPresentationData
import AccountContext
import ItemListUI
import TelegramUIPreferences
import PGCore

// MARK: - Tab bar organizer (tabbar_tweaks)

enum PGTabBarScreens {
    /// Telegram's own title of a tab.
    static func defaultTitle(_ id: String, strings: PresentationStrings) -> String {
        switch id {
        case PGTabBarLayout.contacts:
            return strings.Contacts_Title
        case PGTabBarLayout.calls:
            return strings.Calls_TabTitle
        case PGTabBarLayout.chats:
            return strings.DialogList_Title
        default:
            return strings.Settings_Title
        }
    }

    static func title(_ id: String, strings: PresentationStrings) -> String {
        if let custom = InterfaceSettings.tabTitles.value[id], !custom.isEmpty {
            return custom
        }
        return PGTabBarScreens.defaultTitle(id, strings: strings)
    }

    /// Telegram's own «Calls» tab switch (Recent Calls › Show Calls Tab). The organizer hides
    /// Calls through it, so there is one setting for it, not two.
    static func showsCallsTab(context: AccountContext) -> Signal<Bool, NoError> {
        return context.sharedContext.accountManager.sharedData(keys: [ApplicationSpecificSharedDataKeys.callListSettings])
        |> map { sharedData -> Bool in
            return sharedData.entries[ApplicationSpecificSharedDataKeys.callListSettings]?.get(CallListSettings.self)?.showTab ?? CallListSettings.defaultSettings.showTab
        }
        |> distinctUntilChanged
    }

    /// One place for the order, the names and the hidden tabs. Applies at once (the tab bar is
    /// re-arranged from the settings snapshot), no restart.
    static func makeOrganizer(context: AccountContext) -> ViewController {
        weak var controllerRef: ViewController?
        let box = PGTabOrganizerBox()
        let update = PGTabBarScreens.showsCallsTab(context: context)
        |> deliverOnMainQueue
        |> map { value -> Void in
            box.showsCallsTab = value
            return Void()
        }
        let actions = PGListActions(select: { id in
            if id == "reset" {
                pgConfirmDestructive(context: context, from: controllerRef, title: PGStrings.Interface.Common.resetTitle, text: PGStrings.Interface.TabBar.resetText, confirm: PGStrings.Interface.Common.reset, action: {
                    InterfaceSettings.tabOrder.reset()
                    InterfaceSettings.tabTitles.reset()
                    InterfaceSettings.hiddenTabs.reset()
                    PGTabBarScreens.setShowsCallsTab(true, context: context)
                })
                return
            }
            PGTabBarScreens.presentTabActions(id: id, context: context, controller: controllerRef, showsCallsTab: box.showsCallsTab)
        }, reorder: { ids in
            InterfaceSettings.tabOrder.set(PGTabBarLayout.normalizedOrder(ids))
        })
        let controller = pgMakeInterfaceList(context: context, title: { PGStrings.Interface.TabBar.organizerTitle }, update: update, sections: { presentationData in
            let order = PGTabBarLayout.normalizedOrder(InterfaceSettings.tabOrder.value)
            var rows: [PGListRow] = [.header(PGStrings.Interface.TabBar.tabsHeader)]
            for id in order {
                let label = PGTabBarScreens.isHidden(id, showsCallsTab: box.showsCallsTab) ? PGStrings.Interface.Common.hiddenLabel : ""
                rows.append(.reorderable(id: id, title: PGTabBarScreens.title(id, strings: presentationData.strings), label: label))
            }
            rows.append(.footer(PGStrings.Interface.TabBar.tabsFooter))
            var sections = [PGListSection(rows)]
            if !InterfaceSettings.tabOrder.isDefault || !InterfaceSettings.tabTitles.isDefault || !InterfaceSettings.hiddenTabs.isDefault || !box.showsCallsTab {
                sections.append(PGListSection([.action(id: "reset", title: PGStrings.Interface.Common.reset, isDestructive: true)]))
            }
            return sections
        }, actions: actions)
        controllerRef = controller
        return controller
    }

    private static func isHidden(_ id: String, showsCallsTab: Bool) -> Bool {
        if id == PGTabBarLayout.calls && !showsCallsTab {
            return true
        }
        return InterfaceSettings.hiddenTabs.value.contains(id)
    }

    private static func setShowsCallsTab(_ value: Bool, context: AccountContext) {
        let _ = updateCallListSettingsInteractively(accountManager: context.sharedContext.accountManager, { settings in
            return settings.withUpdatedShowTab(value)
        }).start()
    }

    private static func presentTabActions(id: String, context: AccountContext, controller: ViewController?, showsCallsTab: Bool) {
        let strings = context.sharedContext.currentPresentationData.with { $0 }.strings
        guard PGTabBarLayout.normalizedOrder(InterfaceSettings.tabOrder.value).contains(id) else {
            return
        }
        var buttons: [(title: String, isDestructive: Bool, action: () -> Void)] = []
        buttons.append((PGStrings.Interface.Common.rename, false, {
            pgPresentTextPrompt(from: controller, title: PGStrings.Interface.TabBar.renameTitle, text: InterfaceSettings.tabTitles.value[id] ?? "", placeholder: PGTabBarScreens.defaultTitle(id, strings: strings), cancel: strings.Common_Cancel, done: strings.Common_Done, completion: { text in
                let trimmed = String(text.trimmingCharacters(in: .whitespacesAndNewlines).prefix(24))
                var titles = InterfaceSettings.tabTitles.value
                titles[id] = trimmed.isEmpty ? nil : trimmed
                InterfaceSettings.tabTitles.set(titles)
            })
        }))
        if InterfaceSettings.tabTitles.value[id] != nil {
            buttons.append((PGStrings.Interface.Common.restoreName, false, {
                var titles = InterfaceSettings.tabTitles.value
                titles.removeValue(forKey: id)
                InterfaceSettings.tabTitles.set(titles)
            }))
        }
        if PGTabBarLayout.hideableIds.contains(id) {
            let hidden = InterfaceSettings.hiddenTabs.value
            if PGTabBarScreens.isHidden(id, showsCallsTab: showsCallsTab) {
                buttons.append((PGStrings.Interface.Common.show, false, {
                    InterfaceSettings.hiddenTabs.set(hidden.filter { $0 != id })
                    if id == PGTabBarLayout.calls {
                        PGTabBarScreens.setShowsCallsTab(true, context: context)
                    }
                }))
            } else {
                buttons.append((PGStrings.Interface.Common.hide, true, {
                    if id == PGTabBarLayout.calls {
                        PGTabBarScreens.setShowsCallsTab(false, context: context)
                    } else {
                        InterfaceSettings.hiddenTabs.set(hidden + [id])
                    }
                }))
            }
        }
        pgPresentActionSheet(context: context, from: controller, title: PGTabBarScreens.title(id, strings: strings), buttons: buttons)
    }
}

private final class PGTabOrganizerBox {
    var showsCallsTab = true
}

// MARK: - Settings tab rows (settings_structure: hide and order)

enum PGSettingsTabScreens {
    private static let sectionOrder = ["edit", "myProfile", "wallet", "proxy", "apps", "shortcuts", "advanced", "payment", "extra", "support"]

    /// A section's items in display order: the user's order first, then Telegram's.
    static func items(section: String) -> [PGSettingsTabItem] {
        let ordered = PGSettingsTabLayout.orderedItems(section: section, order: InterfaceSettings.settingsItemsOrder.value)
        var result = ordered
        for item in PGSettingsTabItem.allCases where item.section == section && !result.contains(item) {
            result.append(item)
        }
        return result
    }

    static func makeScreen(context: AccountContext) -> ViewController {
        weak var controllerRef: ViewController?
        let actions = PGListActions(select: { id in
            if id == "reset" {
                pgConfirmDestructive(context: context, from: controllerRef, title: PGStrings.Interface.Common.resetTitle, text: PGStrings.Interface.SettingsTab.resetText, confirm: PGStrings.Interface.Common.reset, action: {
                    InterfaceSettings.hiddenSettingsItems.reset()
                    InterfaceSettings.settingsItemsOrder.reset()
                })
                return
            }
            guard let item = PGSettingsTabItem(rawValue: id) else {
                return
            }
            PGSettingsTabScreens.presentItemActions(item, context: context, controller: controllerRef)
        }, reorder: { ids in
            let items = ids.compactMap(PGSettingsTabItem.init(rawValue:))
            if let section = items.first?.section {
                PGSettingsTabScreens.storeOrder(section: section, items: items)
            }
        })
        let controller = pgMakeInterfaceList(context: context, title: { PGStrings.Interface.SettingsTab.itemsTitle }, sections: { presentationData in
            let hidden = Set(InterfaceSettings.hiddenSettingsItems.value)
            var sections: [PGListSection] = []
            for section in PGSettingsTabScreens.sectionOrder {
                let items = PGSettingsTabScreens.items(section: section)
                if items.isEmpty {
                    continue
                }
                // A row is dragged only among the movable rows of its own block, so a block with one
                // of them has no grip.
                let movable = items.filter { $0.itemId != nil }.count > 1
                var rows: [PGListRow] = []
                for item in items {
                    let title = item.title(strings: presentationData.strings)
                    let label = hidden.contains(item.rawValue) ? PGStrings.Interface.Common.hiddenLabel : ""
                    if movable && item.itemId != nil {
                        rows.append(.reorderable(id: item.rawValue, title: title, label: label))
                    } else {
                        rows.append(.disclosure(id: item.rawValue, title: title, label: label, icon: nil))
                    }
                }
                sections.append(PGListSection(rows))
            }
            if var first = sections.first {
                first.rows.insert(.header(PGStrings.Interface.SettingsTab.itemsHeader), at: 0)
                sections[0] = first
            }
            sections.append(PGListSection([.footer(PGStrings.Interface.SettingsTab.itemsFooter)]))
            if !InterfaceSettings.hiddenSettingsItems.isDefault || !InterfaceSettings.settingsItemsOrder.isDefault {
                sections.append(PGListSection([.action(id: "reset", title: PGStrings.Interface.Common.reset, isDestructive: true)]))
            }
            return sections
        }, actions: actions)
        controllerRef = controller
        return controller
    }

    private static func presentItemActions(_ item: PGSettingsTabItem, context: AccountContext, controller: ViewController?) {
        let strings = context.sharedContext.currentPresentationData.with { $0 }.strings
        var buttons: [(title: String, isDestructive: Bool, action: () -> Void)] = []
        var hidden = InterfaceSettings.hiddenSettingsItems.value
        if let hiddenIndex = hidden.firstIndex(of: item.rawValue) {
            buttons.append((PGStrings.Interface.Common.show, false, {
                hidden.remove(at: hiddenIndex)
                InterfaceSettings.hiddenSettingsItems.set(hidden)
            }))
        } else {
            buttons.append((PGStrings.Interface.Common.hide, true, {
                hidden.append(item.rawValue)
                InterfaceSettings.hiddenSettingsItems.set(hidden)
            }))
        }
        pgPresentActionSheet(context: context, from: controller, title: item.title(strings: strings), buttons: buttons)
    }

    /// Replaces one section's part of the stored order.
    private static func storeOrder(section: String, items: [PGSettingsTabItem]) {
        var order = PGSettingsTabLayout.normalizedOrder(InterfaceSettings.settingsItemsOrder.value).filter { PGSettingsTabItem(rawValue: $0)?.section != section }
        order.append(contentsOf: items.map { $0.rawValue })
        InterfaceSettings.settingsItemsOrder.set(order)
    }
}

// MARK: - Shortcuts (settings_structure: «Добавить в настройки»)

enum PGShortcutScreens {
    static let maxCount = 12

    static func makeScreen(context: AccountContext) -> ViewController {
        let account = context.account.id.pg
        let peers = Promise<[EnginePeer.Id: EnginePeer]>([:])
        let peerIds: Signal<[EnginePeer.Id], NoError> = InterfaceSettings.settingsShortcuts.signal(for: account)
        |> map { shortcuts -> [EnginePeer.Id] in
            return shortcuts.compactMap { $0.peer.flatMap { EnginePeer.Id(pgKey: $0) } }
        }
        |> distinctUntilChanged
        peers.set(peerIds
        |> mapToSignal { ids -> Signal<[EnginePeer.Id: EnginePeer], NoError> in
            if ids.isEmpty {
                return .single([:])
            }
            return context.engine.data.subscribe(EngineDataMap(ids.map(TelegramEngine.EngineData.Item.Peer.Peer.init(id:))))
            |> map { result -> [EnginePeer.Id: EnginePeer] in
                var mapped: [EnginePeer.Id: EnginePeer] = [:]
                for (id, peer) in result {
                    if let peer {
                        mapped[id] = peer
                    }
                }
                return mapped
            }
        })
        let favicons = Promise<[String: UIImage]>([:])
        favicons.set(InterfaceSettings.settingsShortcuts.signal(for: account)
        |> map { shortcuts -> [String] in
            return shortcuts.compactMap { $0.kind == .site ? $0.url : nil }
        }
        |> distinctUntilChanged
        |> mapToSignal { urls -> Signal<[String: UIImage], NoError> in
            if urls.isEmpty {
                return .single([:])
            }
            return combineLatest(urls.map { url in
                return PGFaviconStore.shared.icon(url: url, size: 29.0) |> map { (url, $0) }
            })
            |> map { pairs -> [String: UIImage] in
                var result: [String: UIImage] = [:]
                for (url, image) in pairs {
                    if let image {
                        result[url] = image
                    }
                }
                return result
            }
        })

        // Resolved peers and favicons are copied into the box on the main queue right before the
        // list is rebuilt from them.
        let box = PGShortcutScreenBox()
        let state = combineLatest(peers.get(), favicons.get())
        |> deliverOnMainQueue
        |> map { peers, icons -> Void in
            box.peers = peers
            box.favicons = icons
            return Void()
        }
        weak var controllerRef: ViewController?

        let actions = PGListActions(select: { id in
            switch id {
            case "add.chat":
                PGShortcutScreens.promptPeer(context: context, controller: controllerRef, kind: .chat)
            case "add.miniApp":
                PGShortcutScreens.promptPeer(context: context, controller: controllerRef, kind: .miniApp)
            case "add.site":
                PGShortcutScreens.promptSite(context: context, controller: controllerRef)
            default:
                PGShortcutScreens.presentShortcutActions(id: id, context: context, controller: controllerRef)
            }
        })
        let controller = pgMakeInterfaceList(context: context, title: { PGStrings.Interface.Shortcuts.title }, update: state, sections: { presentationData in
            let shortcuts = InterfaceSettings.settingsShortcuts.value(for: account)
            var listRows: [PGListRow] = [.header(PGStrings.Interface.Shortcuts.listHeader)]
            for shortcut in shortcuts {
                switch shortcut.kind {
                case .chat, .miniApp:
                    let label = shortcut.kind == .miniApp ? PGStrings.Interface.SettingsTab.miniAppBadge : ""
                    if let key = shortcut.peer, let peer = box.peers[EnginePeer.Id(pgKey: key)] {
                        listRows.append(.peer(id: shortcut.id, peer: peer, title: peer.displayTitle(strings: presentationData.strings, displayOrder: presentationData.nameDisplayOrder), label: label))
                    } else {
                        listRows.append(.disclosure(id: shortcut.id, title: PGStrings.Interface.Shortcuts.unavailable, label: label, icon: nil))
                    }
                case .site:
                    let url = shortcut.url ?? ""
                    let title = (shortcut.title?.isEmpty == false ? shortcut.title : nil) ?? PGSiteShortcut.displayHost(of: url)
                    let icon = box.favicons[url] ?? PGFaviconStore.monogram(for: PGSiteShortcut.host(of: url) ?? url, size: 29.0)
                    listRows.append(.disclosure(id: shortcut.id, title: title, label: PGStrings.Interface.SettingsTab.siteBadge, icon: icon))
                }
            }
            if shortcuts.isEmpty {
                listRows.append(.footer(PGStrings.Interface.Shortcuts.empty))
            }
            var sections = [PGListSection(listRows)]
            if shortcuts.count < PGShortcutScreens.maxCount {
                sections.append(PGListSection([
                    .action(id: "add.chat", title: PGStrings.Interface.Shortcuts.addChat, isDestructive: false),
                    .action(id: "add.miniApp", title: PGStrings.Interface.Shortcuts.addMiniApp, isDestructive: false),
                    .action(id: "add.site", title: PGStrings.Interface.Shortcuts.addSite, isDestructive: false),
                    .footer(PGStrings.Interface.Shortcuts.footer)
                ]))
            }
            return sections
        }, actions: actions)
        controllerRef = controller
        return controller
    }

    private static func update(context: AccountContext, _ f: (inout [PGSettingsShortcut]) -> Void) {
        let account = context.account.id.pg
        var shortcuts = InterfaceSettings.settingsShortcuts.value(for: account)
        f(&shortcuts)
        InterfaceSettings.settingsShortcuts.set(shortcuts, for: account)
    }

    private static func presentShortcutActions(id: String, context: AccountContext, controller: ViewController?) {
        let presentationData = context.sharedContext.currentPresentationData.with { $0 }
        let shortcuts = InterfaceSettings.settingsShortcuts.value(for: context.account.id.pg)
        guard let index = shortcuts.firstIndex(where: { $0.id == id }) else {
            return
        }
        let shortcut = shortcuts[index]
        var buttons: [(title: String, isDestructive: Bool, action: () -> Void)] = []
        buttons.append((PGStrings.Interface.Common.open, false, {
            PGShortcutActions.open(shortcut, context: context, navigationController: controller?.navigationController as? NavigationController)
        }))
        if let moved = pgMoved(shortcuts, index: index, by: -1) {
            buttons.append((PGStrings.Interface.Common.moveUp, false, {
                PGShortcutScreens.update(context: context, { $0 = moved })
            }))
        }
        if let moved = pgMoved(shortcuts, index: index, by: 1) {
            buttons.append((PGStrings.Interface.Common.moveDown, false, {
                PGShortcutScreens.update(context: context, { $0 = moved })
            }))
        }
        if shortcut.kind == .site {
            buttons.append((PGStrings.Interface.Common.rename, false, {
                pgPresentTextPrompt(from: controller, title: PGStrings.Interface.Shortcuts.siteTitlePrompt, text: shortcut.title ?? "", placeholder: PGSiteShortcut.displayHost(of: shortcut.url ?? ""), cancel: presentationData.strings.Common_Cancel, done: presentationData.strings.Common_Done, completion: { text in
                    let trimmed = String(text.trimmingCharacters(in: .whitespacesAndNewlines).prefix(40))
                    PGShortcutScreens.update(context: context, { list in
                        if let i = list.firstIndex(where: { $0.id == id }) {
                            list[i].title = trimmed.isEmpty ? nil : trimmed
                        }
                    })
                })
            }))
        }
        buttons.append((presentationData.strings.Common_Delete, true, {
            PGShortcutScreens.update(context: context, { list in
                list.removeAll(where: { $0.id == id })
            })
        }))
        pgPresentActionSheet(context: context, from: controller, buttons: buttons)
    }

    /// `@username`, `t.me/username` or a numeric ID (as the chat list search by ID reads it).
    private static func promptPeer(context: AccountContext, controller: ViewController?, kind: PGSettingsShortcut.Kind) {
        let presentationData = context.sharedContext.currentPresentationData.with { $0 }
        let title = kind == .miniApp ? PGStrings.Interface.Shortcuts.miniAppPrompt : PGStrings.Interface.Shortcuts.chatPrompt
        pgPresentTextPrompt(from: controller, title: title, message: PGStrings.Interface.Shortcuts.peerPromptText, text: "", placeholder: "@username", cancel: presentationData.strings.Common_Cancel, done: presentationData.strings.Common_Done, completion: { text in
            var query = text.trimmingCharacters(in: .whitespacesAndNewlines)
            for prefix in ["https://", "http://", "t.me/", "telegram.me/", "@"] where query.lowercased().hasPrefix(prefix) {
                query = String(query.dropFirst(prefix.count))
            }
            if let slash = query.firstIndex(of: "/") {
                query = String(query[..<slash])
            }
            if query.isEmpty {
                return
            }
            let resolve: Signal<EnginePeer?, NoError>
            let candidates = PGChatListFeature.peerIdCandidates(query)
            if !candidates.isEmpty {
                resolve = context.engine.data.get(EngineDataMap(candidates.map(TelegramEngine.EngineData.Item.Peer.Peer.init(id:))))
                |> map { result -> EnginePeer? in
                    for id in candidates {
                        if let peer = result[id] ?? nil {
                            return peer
                        }
                    }
                    return nil
                }
            } else {
                resolve = context.engine.peers.resolvePeerByName(name: query, referrer: nil)
                |> mapToSignal { result -> Signal<EnginePeer?, NoError> in
                    guard case let .result(peer) = result else {
                        return .complete()
                    }
                    return .single(peer)
                }
                |> take(1)
            }
            let _ = (resolve |> deliverOnMainQueue).start(next: { peer in
                guard let peer else {
                    controller?.present(textAlertController(context: context, title: nil, text: PGStrings.Interface.Shortcuts.notFound, actions: [TextAlertAction(type: .defaultAction, title: presentationData.strings.Common_OK, action: {})]), in: .window(.root))
                    return
                }
                if kind == .miniApp {
                    guard case let .user(user) = peer, let botInfo = user.botInfo, botInfo.flags.contains(.hasWebApp) else {
                        controller?.present(textAlertController(context: context, title: nil, text: PGStrings.Interface.Shortcuts.notMiniApp, actions: [TextAlertAction(type: .defaultAction, title: presentationData.strings.Common_OK, action: {})]), in: .window(.root))
                        return
                    }
                }
                let key = peer.id.pgKey
                let id = (kind == .miniApp ? "miniApp:" : "chat:") + "\(key)"
                PGShortcutScreens.update(context: context, { list in
                    if !list.contains(where: { $0.id == id }) && list.count < PGShortcutScreens.maxCount {
                        list.append(PGSettingsShortcut(id: id, kind: kind, peer: key, url: nil, title: nil))
                    }
                })
            })
        })
    }

    private static func promptSite(context: AccountContext, controller: ViewController?) {
        let presentationData = context.sharedContext.currentPresentationData.with { $0 }
        pgPresentTextPrompt(from: controller, title: PGStrings.Interface.Shortcuts.sitePrompt, text: "", placeholder: "https://", keyboard: .URL, cancel: presentationData.strings.Common_Cancel, done: presentationData.strings.Common_Done, completion: { text in
            guard let url = PGSiteShortcut.normalizedURL(text) else {
                controller?.present(textAlertController(context: context, title: nil, text: PGStrings.Interface.Shortcuts.invalidUrl, actions: [TextAlertAction(type: .defaultAction, title: presentationData.strings.Common_OK, action: {})]), in: .window(.root))
                return
            }
            let id = "site:" + url
            PGShortcutScreens.update(context: context, { list in
                if !list.contains(where: { $0.id == id }) && list.count < PGShortcutScreens.maxCount {
                    list.append(PGSettingsShortcut(id: id, kind: .site, peer: nil, url: url, title: nil))
                }
            })
        })
    }
}

private final class PGShortcutScreenBox {
    var peers: [EnginePeer.Id: EnginePeer] = [:]
    var favicons: [String: UIImage] = [:]
}
