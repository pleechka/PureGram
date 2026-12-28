import Foundation
import UIKit
import Display
import SwiftSignalKit
import Postbox
import TelegramCore
import TelegramPresentationData
import AccountContext
import ContextUI
import PGCore
import PGHooks
import PGSettingsUI
import PGFeaturesShared

/// «Пункты меню» of the message menu (OWN1108-B item 12): every item of the long-press menu of a message
/// — Telegram's and PureGram's — in a list ordered by its grip ≡, with show / hide for the ones that can
/// be hidden. The screen lives here because this zone owns the reorderable list; the hiding itself stays
/// PGMessages' filter (`PGMessageMenuCustomization`), this file only orders.
///
/// Items are told apart by stable ids («tg.reply», «pg.saveToCloud»…), never by stored text: a menu item
/// carries no id, so its id is found by the text it is built with, in the current language, at the moment
/// the menu is built. An item no id is known for (Telegram's rare ones, counters like «История (3)») keeps
/// its own relative order next to the ordered block.
struct PGMessageMenuCatalogItem {
    let id: String
    /// The row's title on the screen.
    let title: (PresentationStrings) -> String
    /// Every text the item can have in a menu of these messages.
    let texts: (PresentationStrings, [Message]) -> [String]
    /// The switch that hides the item (with «Своё меню сообщения» on); nil = it can only be moved.
    let visibility: PGSetting<Bool>?

    init(id: String, title: @escaping (PresentationStrings) -> String, texts: ((PresentationStrings, [Message]) -> [String])? = nil, visibility: PGSetting<Bool>? = nil) {
        self.id = id
        self.title = title
        if let texts {
            self.texts = texts
        } else {
            self.texts = { strings, _ in
                return [title(strings)]
            }
        }
        self.visibility = visibility
    }
}

enum PGMessageMenuOrder {
    /// Telegram's order, PureGram's items where they appear by default (top ones first, bottom ones last).
    static let catalog: [PGMessageMenuCatalogItem] = [
        PGMessageMenuCatalogItem(id: "pg.read", title: { _ in PGStrings.GhostMode.Action.read }),
        PGMessageMenuCatalogItem(id: "pg.markOpened", title: { _ in PGStrings.Restrictions.KeptMedia.markOpened }),
        PGMessageMenuCatalogItem(id: "tg.reply", title: { _ in PGStrings.MessageMenu.Menu.reply }, texts: { strings, _ in
            return [strings.Conversation_ContextMenuReply]
        }, visibility: PGMessagesSettings.menuShowReply),
        PGMessageMenuCatalogItem(id: "tg.copy", title: { $0.Conversation_ContextMenuCopy }),
        PGMessageMenuCatalogItem(id: "tg.translate", title: { $0.Conversation_ContextMenuTranslate }),
        PGMessageMenuCatalogItem(id: "tg.speak", title: { $0.Conversation_ContextMenuSpeak }),
        PGMessageMenuCatalogItem(id: "tg.saveMedia", title: { _ in PGStrings.MessageMenu.Menu.saveMedia }, texts: { strings, _ in
            return [strings.Gallery_SaveImage, strings.Gallery_SaveVideo]
        }, visibility: PGMessagesSettings.menuShowSaveMedia),
        PGMessageMenuCatalogItem(id: "tg.saveToFiles", title: { $0.Conversation_SaveToFiles }),
        PGMessageMenuCatalogItem(id: "tg.replies", title: { _ in PGStrings.MessageMenu.Menu.replies }, texts: { strings, messages in
            var result = [strings.Conversation_ContextViewThread]
            for message in messages {
                for attribute in message.attributes {
                    if let attribute = attribute as? ReplyThreadMessageAttribute, attribute.count > 0 {
                        result.append(strings.Conversation_ContextViewReplies(attribute.count))
                    }
                }
            }
            return result
        }, visibility: PGMessagesSettings.menuShowReplies),
        PGMessageMenuCatalogItem(id: "tg.edit", title: { $0.Conversation_MessageDialogEdit }),
        PGMessageMenuCatalogItem(id: "tg.pin", title: { _ in PGStrings.MessageMenu.Menu.pin }, texts: { strings, _ in
            return [strings.Conversation_Pin, strings.Conversation_Unpin]
        }, visibility: PGMessagesSettings.menuShowPin),
        PGMessageMenuCatalogItem(id: "tg.copyLink", title: { $0.Conversation_ContextMenuCopyLink }),
        PGMessageMenuCatalogItem(id: "tg.saveGif", title: { $0.Conversation_SaveGif }),
        PGMessageMenuCatalogItem(id: "tg.forward", title: { $0.Conversation_ContextMenuForward }),
        PGMessageMenuCatalogItem(id: "tg.report", title: { _ in PGStrings.MessageMenu.Menu.report }, texts: { strings, _ in
            return [strings.Conversation_ContextMenuReport]
        }, visibility: PGMessagesSettings.menuShowReport),
        PGMessageMenuCatalogItem(id: "tg.stats", title: { $0.Conversation_ContextViewStats }),
        PGMessageMenuCatalogItem(id: "tg.delete", title: { $0.Conversation_ContextMenuDelete }),
        PGMessageMenuCatalogItem(id: "tg.select", title: { $0.Conversation_ContextMenuSelect }, texts: { strings, messages in
            return [strings.Conversation_ContextMenuSelect, strings.Conversation_ContextMenuSelectAll(Int32(messages.count))]
        }),
        PGMessageMenuCatalogItem(id: "pg.localEdit", title: { _ in PGStrings.AntiDelete.MessageMenu.localEdit }, texts: { _, _ in
            return [PGStrings.AntiDelete.MessageMenu.localEdit, PGStrings.AntiDelete.MessageMenu.resetLocalEdit]
        }),
        PGMessageMenuCatalogItem(id: "pg.bookmark", title: { _ in PGStrings.Bookmarks.MessageMenu.add }, texts: { _, _ in
            return [PGStrings.Bookmarks.MessageMenu.add, PGStrings.Bookmarks.MessageMenu.remove]
        }),
        PGMessageMenuCatalogItem(id: "pg.deleteForMe", title: { _ in PGStrings.AntiDelete.MessageMenu.deleteForMe }),
        PGMessageMenuCatalogItem(id: "pg.saveToCloud", title: { _ in PGStrings.MessageMenu.Menu.saveToCloud }, visibility: PGMessagesSettings.menuSaveToCloud),
        PGMessageMenuCatalogItem(id: "pg.forwardWithoutAuthor", title: { _ in PGStrings.MessageMenu.Menu.forwardWithoutAuthor }, visibility: PGMessagesSettings.menuForwardWithoutAuthor),
        PGMessageMenuCatalogItem(id: "pg.restrict", title: { _ in PGStrings.MessageMenu.Menu.restrict }, visibility: PGMessagesSettings.menuShowRestrict)
    ]

    static func item(_ id: String) -> PGMessageMenuCatalogItem? {
        return PGMessageMenuOrder.catalog.first(where: { $0.id == id })
    }

    /// The stored order with the ids it does not know yet (new items of a later version) where the
    /// catalog has them: after the known item that precedes them there.
    static func effectiveOrder(_ stored: [String]) -> [String] {
        let known = Set(PGMessageMenuOrder.catalog.map { $0.id })
        var result: [String] = []
        for id in stored where known.contains(id) && !result.contains(id) {
            result.append(id)
        }
        var previous: String?
        for item in PGMessageMenuOrder.catalog {
            if !result.contains(item.id) {
                if let previous, let index = result.firstIndex(of: previous) {
                    result.insert(item.id, at: index + 1)
                } else {
                    result.insert(item.id, at: 0)
                }
            }
            previous = item.id
        }
        return result
    }

    static func register() {
        // After the hiding (PGMessages, order 300) and every feature's items.
        PGMessageMenuHooks.filter.register({ items, context in
            return PGMessageMenuOrder.apply(items, context: context)
        }, order: 400)

        PGMenuRegistry.register(PGMenuRow(id: "messageMenu.items", section: PGMenuSectionID.main(of: .messagesMenuGestures), order: 150, title: { PGStrings.MessageMenu.Menu.items }, subtitle: { PGStrings.MessageMenu.Menu.itemsInfo }, kind: .action({ menu in
            menu.push(PGMessageMenuOrder.makeScreen(context: menu.context))
        }), isVisible: { _ in PGMessagesSettings.customMessageMenu.value }, label: { _ in
            return PGMessageMenuOrder.isChanged ? PGStrings.Interface.Menu.changedLabel : nil
        }))
    }

    static var isChanged: Bool {
        if !PGMessagesSettings.menuOrder.isDefault {
            return true
        }
        return PGMessageMenuOrder.catalog.contains(where: { item in
            return !(item.visibility?.isDefault ?? true)
        })
    }

    // MARK: The menu

    /// The menu with its known items in the user's order, as one block where the first of them stood:
    /// what comes before it (Telegram's read-receipt header, an item no id is known for) stays before it,
    /// unknown items after it follow the block in their own order, past one separator. No stored order or
    /// the custom menu off = the menu as it is.
    static func apply(_ items: [ContextMenuItem], context: PGMessageMenuContext) -> [ContextMenuItem] {
        guard PGMessagesSettings.customMessageMenu.value else {
            return items
        }
        let stored = PGMessagesSettings.menuOrder.value
        if stored.isEmpty {
            return items
        }
        var rank: [String: Int] = [:]
        for (index, id) in PGMessageMenuOrder.effectiveOrder(stored).enumerated() {
            rank[id] = index
        }
        let strings = context.presentationData.strings
        var idByText: [String: String] = [:]
        for item in PGMessageMenuOrder.catalog {
            for text in item.texts(strings, context.messages) where idByText[text] == nil {
                idByText[text] = item.id
            }
        }
        var ids: [String?] = []
        for item in items {
            guard case let .action(action) = item else {
                ids.append(nil)
                continue
            }
            // PureGram's own items carry their id; Telegram's are known by their text.
            if let ownId = action.id?.base as? String, rank[ownId] != nil {
                ids.append(ownId)
            } else {
                ids.append(idByText[action.text])
            }
        }
        let slots = ids.indices.filter { ids[$0] != nil }
        guard slots.count >= 2, let firstSlot = slots.first else {
            return items
        }
        let ordered = slots.sorted(by: { lhs, rhs in
            let lhsRank = rank[ids[lhs] ?? ""] ?? Int.max
            let rhsRank = rank[ids[rhs] ?? ""] ?? Int.max
            if lhsRank != rhsRank {
                return lhsRank < rhsRank
            }
            return lhs < rhs
        })
        var assembled: [ContextMenuItem] = Array(items[..<firstSlot])
        assembled.append(contentsOf: ordered.map { items[$0] })
        assembled.append(.separator)
        for index in items.indices where index > firstSlot && ids[index] == nil {
            assembled.append(items[index])
        }
        var result: [ContextMenuItem] = []
        for item in assembled {
            if case .separator = item {
                if result.isEmpty {
                    continue
                }
                if case .separator? = result.last {
                    continue
                }
            }
            result.append(item)
        }
        while case .separator? = result.last {
            result.removeLast()
        }
        return result
    }

    // MARK: The screen

    static func makeScreen(context: AccountContext) -> ViewController {
        weak var controllerRef: ViewController?
        let actions = PGListActions(select: { id in
            if id == "reset" {
                pgConfirmDestructive(context: context, from: controllerRef, title: PGStrings.Interface.Common.resetTitle, text: PGStrings.MessageMenu.Items.resetText, confirm: PGStrings.Interface.Common.reset, action: {
                    PGMessagesSettings.menuOrder.reset()
                    for item in PGMessageMenuOrder.catalog {
                        item.visibility?.reset()
                    }
                })
                return
            }
            guard let item = PGMessageMenuOrder.item(id), let visibility = item.visibility else {
                return
            }
            let strings = context.sharedContext.currentPresentationData.with { $0 }.strings
            let isShown = visibility.value
            var buttons: [(title: String, isDestructive: Bool, action: () -> Void)] = []
            buttons.append((isShown ? PGStrings.Interface.Common.hide : PGStrings.Interface.Common.show, isShown, {
                visibility.set(!isShown)
            }))
            pgPresentActionSheet(context: context, from: controllerRef, title: item.title(strings), buttons: buttons)
        }, reorder: { ids in
            PGMessagesSettings.menuOrder.set(ids)
        })
        let controller = pgMakeInterfaceList(context: context, title: { PGStrings.MessageMenu.Menu.items }, sections: { presentationData in
            var rows: [PGListRow] = [.header(PGStrings.MessageMenu.Items.header)]
            for id in PGMessageMenuOrder.effectiveOrder(PGMessagesSettings.menuOrder.value) {
                guard let item = PGMessageMenuOrder.item(id) else {
                    continue
                }
                let isHidden = item.visibility.map { !$0.value } ?? false
                rows.append(.reorderable(id: id, title: item.title(presentationData.strings), label: isHidden ? PGStrings.Interface.Common.hiddenLabel : ""))
            }
            rows.append(.footer(PGStrings.MessageMenu.Items.footer))
            var sections = [PGListSection(rows)]
            if PGMessageMenuOrder.isChanged {
                sections.append(PGListSection([.action(id: "reset", title: PGStrings.Interface.Common.reset, isDestructive: true)]))
            }
            return sections
        }, actions: actions)
        controllerRef = controller
        return controller
    }
}
