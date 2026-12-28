import Foundation
import UIKit
import Display
import SwiftSignalKit
import TelegramCore
import TelegramPresentationData
import AccountContext
import AvatarNode
import PGCore
import PGHooks

// Uses `PGSettingsTabDynamicRow`, `PGSettingsTabHooks.dynamicRows`, `.itemOrder`, `.invalidate()`
// (PGHooks/UI/Settings).

/// Shortcuts in Telegram's Settings tab (chats, mini apps, sites) and the order of its rows.
/// The tab is rebuilt from cached values only: peers, avatars and favicons arrive through one
/// subscription per account and call `invalidate()` when something visible changed.
enum PGSettingsTabPending {
    private static var peerCaches: [PGAccountID: [EnginePeer.Id: EnginePeer]] = [:]
    private static var iconCache: [String: UIImage] = [:]
    private static var iconDisposables: [String: Disposable] = [:]
    private static var peerDisposables: [PGAccountID: Disposable] = [:]
    private static var listDisposables: [PGAccountID: Disposable] = [:]
    /// The avatar shape the cached peer icons were drawn with; a change drops them.
    private static var iconShape: PGAvatarShape?

    static func register() {
        PGSettingsTabHooks.dynamicRows.register({ context, presentationData in
            return PGSettingsTabPending.rows(context: context, presentationData: presentationData)
        })

        // A logged-out account's subscriptions, peers and icons go with it: nothing here may keep its
        // `Account` (Postbox, network) alive until the process ends.
        PGAccountHooks.accountWillBeRemoved.register({ id in
            let accountID = id.pg
            Queue.mainQueue().async {
                PGSettingsTabPending.dropAccount(accountID)
            }
        })

        PGSettingsTabHooks.itemOrder.register({ section, ids, _ in
            let order = InterfaceSnapshots.shared.current.settingsItemsOrder
            if order.isEmpty {
                return ids
            }
            let ordered = PGSettingsTabLayout.orderedItems(section: section, order: order)
            if ordered.isEmpty {
                return ids
            }
            var result: [AnyHashable] = []
            for item in ordered {
                if let itemId = item.itemId, ids.contains(AnyHashable(itemId)) {
                    result.append(AnyHashable(itemId))
                }
            }
            for id in ids where !result.contains(id) {
                result.append(id)
            }
            return result
        })

        InterfaceSnapshots.shared.settingsTabChanged = {
            PGSettingsTabHooks.invalidate()
        }
    }

    private static func rows(context: AccountContext, presentationData: PresentationData) -> [PGSettingsTabDynamicRow] {
        assert(Thread.isMainThread)
        let accountID = context.account.id.pg
        PGSettingsTabPending.ensureSubscriptions(context: context)
        let shortcuts = InterfaceSettings.settingsShortcuts.value(for: accountID)
        if shortcuts.isEmpty {
            return []
        }
        let peers = PGSettingsTabPending.peerCaches[accountID] ?? [:]
        // «Скругление углов» changes how the icons are drawn: drop the ones drawn with another shape.
        let shape = PGAvatarHooks.currentShape()
        if PGSettingsTabPending.iconShape != shape {
            if PGSettingsTabPending.iconShape != nil {
                PGSettingsTabPending.dropIcons(prefix: "peer:")
            }
            PGSettingsTabPending.iconShape = shape
        }
        var result: [PGSettingsTabDynamicRow] = []
        for shortcut in shortcuts {
            let action: (AccountContext, NavigationController?) -> Void = { context, navigationController in
                PGShortcutActions.open(shortcut, context: context, navigationController: navigationController)
            }
            switch shortcut.kind {
            case .chat, .miniApp:
                guard let peerKey = shortcut.peer, let peer = peers[EnginePeer.Id(pgKey: peerKey)] else {
                    continue
                }
                let iconKey = "peer:\(accountID)|\(peer.id.toInt64())|\(peer.smallProfileImage?.resource.id.stringRepresentation ?? "")|\(shape.squareAvatars)-\(shape.cornerFraction)-\(shape.roundForums)"
                PGSettingsTabPending.loadIcon(key: iconKey, signal: peerAvatarCompleteImage(account: context.account, peer: peer, size: CGSize(width: 30.0, height: 30.0)))
                result.append(PGSettingsTabDynamicRow(
                    id: shortcut.id,
                    title: peer.displayTitle(strings: presentationData.strings, displayOrder: presentationData.nameDisplayOrder),
                    label: shortcut.kind == .miniApp ? PGStrings.Interface.SettingsTab.miniAppBadge : nil,
                    icon: PGSettingsTabPending.iconCache[iconKey],
                    action: action
                ))
            case .site:
                guard let url = shortcut.url else {
                    continue
                }
                let host = PGSiteShortcut.displayHost(of: url)
                let iconKey = "site:" + url
                PGSettingsTabPending.loadIcon(key: iconKey, signal: PGFaviconStore.shared.icon(url: url, size: 30.0))
                result.append(PGSettingsTabDynamicRow(
                    id: shortcut.id,
                    title: shortcut.title.flatMap { $0.isEmpty ? nil : $0 } ?? host,
                    label: PGStrings.Interface.SettingsTab.siteBadge,
                    icon: PGSettingsTabPending.iconCache[iconKey] ?? PGFaviconStore.monogram(for: host, size: 30.0),
                    action: action
                ))
            }
        }
        return result
    }

    /// Starts loading an icon once per key; its arrival rebuilds the tab.
    private static func loadIcon(key: String, signal: Signal<UIImage?, NoError>) {
        if PGSettingsTabPending.iconCache[key] != nil || PGSettingsTabPending.iconDisposables[key] != nil {
            return
        }
        PGSettingsTabPending.iconDisposables[key] = (signal
        |> deliverOnMainQueue).start(next: { image in
            guard let image else {
                return
            }
            PGSettingsTabPending.iconCache[key] = image
            PGSettingsTabHooks.invalidate()
        })
    }

    private static func dropIcons(prefix: String) {
        for key in Array(PGSettingsTabPending.iconDisposables.keys) where key.hasPrefix(prefix) {
            PGSettingsTabPending.iconDisposables.removeValue(forKey: key)?.dispose()
        }
        for key in Array(PGSettingsTabPending.iconCache.keys) where key.hasPrefix(prefix) {
            PGSettingsTabPending.iconCache.removeValue(forKey: key)
        }
    }

    private static func dropAccount(_ accountID: PGAccountID) {
        PGSettingsTabPending.peerDisposables.removeValue(forKey: accountID)?.dispose()
        PGSettingsTabPending.listDisposables.removeValue(forKey: accountID)?.dispose()
        PGSettingsTabPending.peerCaches.removeValue(forKey: accountID)
        PGSettingsTabPending.dropIcons(prefix: "peer:\(accountID)|")
    }

    /// One subscription per account: shortcuts → their peers; the list itself rebuilds the tab.
    /// The engine is held weakly: an account without shortcuts is not kept by the subscription at all,
    /// and the peer subscription of one with shortcuts ends at its logout (`dropAccount`).
    private static func ensureSubscriptions(context: AccountContext) {
        let accountID = context.account.id.pg
        if PGSettingsTabPending.peerDisposables[accountID] != nil {
            return
        }
        let engine = context.engine
        let signal = InterfaceSettings.settingsShortcuts.signal(for: accountID)
        |> map { shortcuts -> [EnginePeer.Id] in
            return shortcuts.compactMap { shortcut -> EnginePeer.Id? in
                guard shortcut.kind != .site, let peerKey = shortcut.peer else {
                    return nil
                }
                return EnginePeer.Id(pgKey: peerKey)
            }
        }
        |> distinctUntilChanged
        |> mapToSignal { [weak engine] peerIds -> Signal<[EnginePeer.Id: EnginePeer], NoError> in
            guard let engine, !peerIds.isEmpty else {
                return .single([:])
            }
            return engine.data.subscribe(EngineDataMap(peerIds.map { TelegramEngine.EngineData.Item.Peer.Peer(id: $0) }))
            |> map { peers -> [EnginePeer.Id: EnginePeer] in
                var result: [EnginePeer.Id: EnginePeer] = [:]
                for (id, maybePeer) in peers {
                    if let peer = maybePeer {
                        result[id] = peer
                    }
                }
                return result
            }
        }
        |> deliverOnMainQueue
        PGSettingsTabPending.peerDisposables[accountID] = signal.start(next: { peers in
            let previous = PGSettingsTabPending.peerCaches[accountID]
            PGSettingsTabPending.peerCaches[accountID] = peers
            if let previous, Set(previous.keys) == Set(peers.keys), PGSettingsTabPending.sameTitles(previous, peers) {
                return
            }
            PGSettingsTabHooks.invalidate()
        })
        // Shortcut list changes (add, remove, rename a site) rebuild the tab too.
        PGSettingsTabPending.listDisposables[accountID] = (InterfaceSettings.settingsShortcuts.signal(for: accountID)
        |> distinctUntilChanged
        |> deliverOnMainQueue).start(next: { _ in
            PGSettingsTabHooks.invalidate()
        })
    }

    private static func sameTitles(_ lhs: [EnginePeer.Id: EnginePeer], _ rhs: [EnginePeer.Id: EnginePeer]) -> Bool {
        for (id, peer) in lhs {
            guard let other = rhs[id] else {
                return false
            }
            if peer.compactDisplayTitle != other.compactDisplayTitle || peer.smallProfileImage?.resource.id != other.smallProfileImage?.resource.id {
                return false
            }
        }
        return true
    }
}
