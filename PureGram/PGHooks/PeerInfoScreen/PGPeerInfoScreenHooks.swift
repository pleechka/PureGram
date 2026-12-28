// Compiled into PeerInfoScreen (filegroup //PureGram/PGHooks:PeerInfoScreenHookSources):
// maps the public points (PGSettingsTabHooks, PGPeerInfoHooks) to PeerInfoScreen's internal
// item types. No feature logic.

import Foundation
import UIKit
import AsyncDisplayKit
import SwiftSignalKit
import Display
import TelegramCore
import TelegramPresentationData
import AccountContext
import PGCore
import PGHooks
import PeerInfoData // PeerInfoScreenData lives there since Telegram 13.5

/// Sections PureGram adds to the Settings tab.
struct PGSettingsTabSections {
    /// Right below «Мой профиль» (shortcuts).
    var afterMyProfile: [(AnyHashable, [PeerInfoScreenItem])] = []
    /// At the end of the tab.
    var bottom: [(AnyHashable, [PeerInfoScreenItem])] = []
}

/// PURE hook target: `settingsItems(...)` in PeerInfoSettingsItems.swift, before the sections are
/// assembled: hides Telegram's rows features asked to hide, reorders them, adds PureGram's rows.
func pgApplySettingsTabHooks(_ items: inout [SettingsSection: [PeerInfoScreenItem]], context: AccountContext, presentationData: PresentationData) -> PGSettingsTabSections {
    var sections = PGSettingsTabSections()
    func makeItem(_ row: PGSettingsTabRow) -> PeerInfoScreenItem {
        if let isOn = row.isOn {
            return PeerInfoScreenSwitchItem(id: "pg.\(row.id)", text: row.title(), value: isOn(context), icon: row.icon(presentationData.theme), toggled: { value in
                if isOn(context) != value {
                    row.action(context, context.sharedContext.mainWindow?.viewController as? NavigationController)
                }
            })
        }
        return PeerInfoScreenDisclosureItem(id: "pg.\(row.id)", text: row.title(), icon: row.icon(presentationData.theme), action: {
            row.action(context, context.sharedContext.mainWindow?.viewController as? NavigationController)
        })
    }
    // Rows with a section of their own come first after «Мой профиль» (the «PureGram» entry); the
    // client's switches and links stand under the first one.
    var menuRows = PGSettingsTabHooks.visibleRows(placement: .menuSection, context: context).map(makeItem)
    for row in PGSettingsTabHooks.visibleRows(placement: .ownSectionAfterMyProfile, context: context) {
        sections.afterMyProfile.append(("pg.section.\(row.id)" as AnyHashable, [makeItem(row)] + menuRows))
        menuRows = []
    }
    if !PGSettingsTabHooks.hiddenItem.isEmpty {
        for section in SettingsSection.allCases {
            guard let sectionItems = items[section] else {
                continue
            }
            let sectionName = "\(section)"
            items[section] = sectionItems.filter { item in
                return !PGSettingsTabHooks.isItemHidden(PGSettingsTabItemKey(section: sectionName, itemId: item.id), context: context)
            }
        }
    }
    if !PGSettingsTabHooks.itemOrder.isEmpty {
        for section in SettingsSection.allCases {
            guard let sectionItems = items[section], sectionItems.count > 1 else {
                continue
            }
            var ids = sectionItems.map { $0.id }
            for handler in PGSettingsTabHooks.itemOrder.handlers {
                ids = handler("\(section)", ids, context)
            }
            var byId: [AnyHashable: PeerInfoScreenItem] = [:]
            for item in sectionItems where byId[item.id] == nil {
                byId[item.id] = item
            }
            let reordered = ids.compactMap { byId[$0] }
            if reordered.count == sectionItems.count && Set(ids).count == ids.count {
                items[section] = reordered
            }
        }
    }
    if !PGSettingsTabHooks.dynamicRows.isEmpty {
        let navigationController = context.sharedContext.mainWindow?.viewController as? NavigationController
        var dynamicItems: [PeerInfoScreenItem] = []
        for handler in PGSettingsTabHooks.dynamicRows.handlers {
            for row in handler(context, presentationData) {
                dynamicItems.append(PeerInfoScreenDisclosureItem(id: "pg.dynamic.\(row.id)", label: row.label.flatMap { .text($0) } ?? .none, text: row.title, icon: row.icon, action: {
                    row.action(context, navigationController ?? (context.sharedContext.mainWindow?.viewController as? NavigationController))
                }))
            }
        }
        if !dynamicItems.isEmpty {
            sections.afterMyProfile.append(("pg.dynamic" as AnyHashable, dynamicItems))
        }
    }
    if PGSettingsTabHooks.rows.isEmpty {
        return sections
    }
    let above = PGSettingsTabHooks.visibleRows(placement: .aboveMyProfile, context: context).map(makeItem)
    let below = PGSettingsTabHooks.visibleRows(placement: .belowMyProfile, context: context).map(makeItem)
    if !above.isEmpty || !below.isEmpty {
        items[.myProfile] = above + (items[.myProfile] ?? []) + below
    }
    let bottom = PGSettingsTabHooks.visibleRows(placement: .bottom, context: context).map(makeItem)
    if !bottom.isEmpty {
        sections.bottom.append(("pg.bottom" as AnyHashable, bottom))
    }
    return sections
}

/// PURE hook target: the end of `settingsItems(...)`: PureGram's sections go to their places.
func pgInsertSettingsTabSections(_ result: inout [(AnyHashable, [PeerInfoScreenItem])], _ sections: PGSettingsTabSections) {
    if !sections.afterMyProfile.isEmpty {
        var index = 0
        for (offset, entry) in result.enumerated() {
            if let section = entry.0.base as? SettingsSection, section.rawValue <= SettingsSection.myProfile.rawValue {
                index = offset + 1
            }
        }
        result.insert(contentsOf: sections.afterMyProfile, at: index)
    }
    result.append(contentsOf: sections.bottom)
}

/// PURE hook target: PeerInfoScreen — the Settings tab is rebuilt when a feature changed what it
/// shows (`PGSettingsTabHooks.invalidate()`), not only when Telegram's data changes.
func pgSettingsTabRefreshing<T>(_ signal: Signal<T, NoError>) -> Signal<T, NoError> {
    if !PGSettingsTabHooks.changesTab {
        return signal
    }
    return combineLatest(signal, PGSettingsTabHooks.revision)
    |> map { value, _ -> T in
        return value
    }
}

/// The group the profile was opened from (a member's profile opened from a group message).
func pgPeerInfoSourceChatPeerId(_ interaction: PeerInfoInteraction) -> EnginePeer.Id? {
    return pgPeerInfoSourceMessageId(interaction)?.peerId
}

/// The message the profile was opened from (a tap on its author), if any.
func pgPeerInfoSourceMessageId(_ interaction: PeerInfoInteraction) -> EngineMessage.Id? {
    return (interaction.getController() as? PeerInfoScreenImpl)?.controllerNode.sourceMessageId
}

/// The point context of a profile's info items; nil before the peer is known.
func pgPeerInfoContext(data: PeerInfoScreenData, context: AccountContext, interaction: PeerInfoInteraction) -> PGPeerInfoContext? {
    guard let peer = data.peer else {
        return nil
    }
    let sourceMessageId = pgPeerInfoSourceMessageId(interaction)
    return PGPeerInfoContext(context: context, peer: peer, chatPeer: data.chatPeer, isSettings: false, controller: interaction.getController(), sourceChatPeerId: sourceMessageId?.peerId, sourceMessageId: sourceMessageId, cachedData: data.cachedData)
}

/// PURE hook target: `infoItems(...)` in PeerInfoProfileItems.swift — Telegram's items features hide.
func pgPeerInfoHidesItem(_ kind: PGPeerInfoItemKind, data: PeerInfoScreenData, context: AccountContext, interaction: PeerInfoInteraction) -> Bool {
    return PGPeerInfoHooks.hidesItem(kind, context: pgPeerInfoContext(data: data, context: context, interaction: interaction))
}

/// PURE hook target: `infoItems(...)` in PeerInfoProfileItems.swift: feature rows (ID, DC, dates).
func pgAppendPeerInfoRows(_ items: inout [PeerInfoScreenItem], data: PeerInfoScreenData, context: AccountContext, interaction: PeerInfoInteraction) {
    if PGPeerInfoHooks.infoRows.isEmpty {
        return
    }
    guard let peerInfoContext = pgPeerInfoContext(data: data, context: context, interaction: interaction) else {
        return
    }
    let rows = PGPeerInfoHooks.rows(context: peerInfoContext)
    // A comment closes its card (a bot's «Открывая это мини-приложение…» under «Открыть приложение»):
    // rows after it got the card's background drawn over the comment. They go in front of it.
    var insertionIndex = items.count
    while insertionIndex > 0 && items[insertionIndex - 1] is PeerInfoScreenCommentItem {
        insertionIndex -= 1
    }
    for row in rows {
        var itemAction: ((ASDisplayNode, Promise<Bool>?) -> Void)?
        if let action = row.action {
            itemAction = { _, _ in
                action()
            }
        }
        var itemLongTapAction: ((ASDisplayNode) -> Void)?
        if let longTapAction = row.longTapAction {
            itemLongTapAction = { _ in
                longTapAction()
            }
        }
        items.insert(PeerInfoScreenLabeledValueItem(id: "pg.\(row.id)", label: row.label, rightLabel: row.rightLabel, text: row.text, action: itemAction, longTapAction: itemLongTapAction, requestLayout: { animated in
            interaction.requestLayout(animated)
        }), at: insertionIndex)
        insertionIndex += 1
    }
}

/// PURE hook target: `PeerInfoScreenNode`, right after `paneContainerNode.update(...)` — the shared
/// media area as features see it (PGPeerInfoHooks.paneContainerDidLayout). Without handlers: nothing.
func pgPeerInfoPaneContainerDidLayout(_ node: PeerInfoScreenNode) {
    if PGPeerInfoHooks.paneContainerDidLayout.isEmpty {
        return
    }
    let hasPanes = !node.state.isEditing && !(node.data?.availablePanes ?? []).isEmpty
    let layout = PGPeerInfoPaneLayout(context: node.context, peerId: node.peerId, isSettings: node.isSettings, hasPanes: hasPanes, paneContainer: node.paneContainerNode, controller: node.controller)
    for handler in PGPeerInfoHooks.paneContainerDidLayout.handlers {
        handler(layout)
    }
}
