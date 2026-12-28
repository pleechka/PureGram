import Foundation
import UIKit
import Display
import SwiftSignalKit
import TelegramCore
import TelegramPresentationData
import AccountContext
import ItemListUI
import ItemListPeerItem
import LocalizedPeerData
import PGCore

/// A set of chats kept in a setting, as rows of a section: a button that opens Telegram's chat picker over the
/// chosen chats, and one row per chat, sorted by name (a tap opens the profile, a swipe removes the chat).
public struct PGMenuPeerList {
    /// Prefix of the row ids: "<feature>.<list>".
    public let id: String
    public let setting: PGAccountSetting<Set<PGPeerKey>>
    public let section: PGMenuSectionID
    /// The button's; the chats follow it.
    public let order: Int
    public let title: () -> String
    public let subtitle: (() -> String)?
    public let icon: PGMenuIcon
    public let pickerTitle: () -> String
    public let isVisible: ((PGMenuContext) -> Bool)?
    public let searchKeywords: () -> [String]

    public init(id: String, setting: PGAccountSetting<Set<PGPeerKey>>, section: PGMenuSectionID, order: Int, title: @escaping () -> String, subtitle: (() -> String)? = nil, icon: PGMenuIcon, pickerTitle: @escaping () -> String, isVisible: ((PGMenuContext) -> Bool)? = nil, searchKeywords: @escaping () -> [String] = { [] }) {
        self.id = id
        self.setting = setting
        self.section = section
        self.order = order
        self.title = title
        self.subtitle = subtitle
        self.icon = icon
        self.pickerTitle = pickerTitle
        self.isVisible = isVisible
        self.searchKeywords = searchKeywords
    }
}

extension PGMenuRegistry {
    public static func register(peerList list: PGMenuPeerList) {
        PGMenuRegistry.register(PGMenuRow(
            id: "\(list.id).choose",
            section: list.section,
            order: list.order,
            title: list.title,
            subtitle: list.subtitle,
            icon: list.icon,
            kind: .action({ menuContext in
                pgPresentPeerListPicker(list, menuContext: menuContext)
            }),
            isVisible: list.isVisible,
            searchKeywords: list.searchKeywords,
            label: { menuContext in
                let count = list.setting.value(for: menuContext.accountID).count
                return count > 0 ? "\(count)" : nil
            }
        ))
        PGMenuRegistry.register(dynamicRowsIn: list.section, { menuContext in
            return pgPeerListRows(list, menuContext: menuContext)
        })
    }
}

private func pgPresentPeerListPicker(_ list: PGMenuPeerList, menuContext: PGMenuContext) {
    let context = menuContext.context
    let account = menuContext.accountID
    let presentationData = context.sharedContext.currentPresentationData.with { $0 }
    let selected = Set(list.setting.value(for: account).map { EnginePeer.Id(pgKey: $0) })
    let controller = context.sharedContext.makeContactMultiselectionController(ContactMultiselectionControllerParams(context: context, mode: .chatSelection(ContactMultiselectionControllerMode.ChatSelection(
        title: list.pickerTitle(),
        searchPlaceholder: presentationData.strings.Common_Search,
        selectedChats: selected,
        additionalCategories: nil,
        chatListFilters: nil
    )), alwaysEnabled: true))
    let _ = (controller.result
    |> take(1)
    |> deliverOnMainQueue).start(next: { [weak controller] result in
        if case let .result(peerIds, _) = result {
            var chosen = Set<PGPeerKey>()
            for peerId in peerIds {
                if case let .peer(value) = peerId {
                    chosen.insert(value.pgKey)
                }
            }
            list.setting.set(chosen, for: account)
        }
        controller?.dismiss()
    })
    menuContext.present(controller, arguments: ViewControllerPresentationArguments(presentationAnimation: .modalSheet))
}

private func pgPeerListRows(_ list: PGMenuPeerList, menuContext: PGMenuContext) -> Signal<[PGMenuRow], NoError> {
    let context = menuContext.context
    let account = menuContext.accountID
    let revealed = ValuePromise<EnginePeer.Id?>(nil, ignoreRepeated: true)

    let peers: Signal<[EnginePeer], NoError> = list.setting.signal(for: account)
    |> distinctUntilChanged
    |> mapToSignal { keys -> Signal<[EnginePeer], NoError> in
        let peerIds = keys.map { EnginePeer.Id(pgKey: $0) }
        return context.engine.data.subscribe(EngineDataMap(peerIds.map(TelegramEngine.EngineData.Item.Peer.Peer.init)))
        |> map { map -> [EnginePeer] in
            return map.values.compactMap { $0 }
        }
    }

    return combineLatest(peers, revealed.get(), context.sharedContext.presentationData)
    |> map { peers, revealedPeerId, presentationData -> [PGMenuRow] in
        let titles = peers.map { peer -> (EnginePeer, String) in
            return (peer, peer.displayTitle(strings: presentationData.strings, displayOrder: presentationData.nameDisplayOrder))
        }
        let sorted = titles.sorted(by: { lhs, rhs in
            return lhs.1.localizedCaseInsensitiveCompare(rhs.1) == .orderedAscending
        })
        var rows: [PGMenuRow] = []
        for (index, item) in sorted.enumerated() {
            let peer = item.0
            let peerId = peer.id
            let isRevealed = revealedPeerId == peerId
            let remove: () -> Void = {
                var keys = list.setting.value(for: account)
                keys.remove(peerId.pgKey)
                list.setting.set(keys, for: account)
            }
            rows.append(PGMenuRow(id: "\(list.id).peer.\(peerId.pgKey.stringValue)", section: list.section, order: list.order + 1000 + index, title: { "" }, kind: .custom({ rowContext in
                let presentationData = rowContext.presentationData
                return ItemListPeerItem(presentationData: rowContext.itemListPresentationData, systemStyle: .glass, dateTimeFormat: presentationData.dateTimeFormat, nameDisplayOrder: presentationData.nameDisplayOrder, context: rowContext.context, peer: peer, presence: nil, text: .none, label: .none, editing: ItemListPeerItemEditing(editable: true, editing: false, revealed: isRevealed), revealOptions: ItemListPeerItemRevealOptions(options: [ItemListPeerItemRevealOption(type: .destructive, title: PGStrings.Menu.Peers.remove, action: remove)]), switchValue: nil, enabled: true, selectable: true, sectionId: rowContext.sectionId, action: {
                    Task { @MainActor in
                        rowContext.context.sharedContext.pushPeerInfoController(context: rowContext.context, peer: peer, push: { controller in
                            rowContext.push(controller)
                        })
                    }
                }, setPeerIdWithRevealedOptions: { peerId, fromPeerId in
                    if peerId != nil || fromPeerId != nil {
                        revealed.set(peerId)
                    }
                }, removePeer: { _ in
                    remove()
                })
            }), isVisible: list.isVisible))
        }
        return rows
    }
}
