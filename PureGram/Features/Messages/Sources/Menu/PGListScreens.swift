import Foundation
import UIKit
import Display
import Postbox
import SwiftSignalKit
import TelegramCore
import AccountContext
import PresentationDataUtils
import PromptUI
import PGCore
import PGSettingsUI
import PGFeaturesShared

// MARK: - Replacement rules

/// One rule set (the old visible and hidden systems are merged). A rule is added or edited with
/// two prompts; the setting is written once per completed edit, never per keystroke.
func pgMakeReplacementRulesScreen(menuContext: PGMenuContext) -> ViewController {
    let context = menuContext.context
    func edit(index: Int?) {
        let rules = PGOutgoingPipeline.replacementRules.value
        let current = index.flatMap { $0 < rules.count ? rules[$0] : nil }
        menuContext.present(promptController(context: context, text: PGStrings.Sending.Rules.sourcePrompt, value: current?.source, characterLimit: 128, apply: { source in
            guard let source = source?.trimmingCharacters(in: .whitespacesAndNewlines), !source.isEmpty else {
                return
            }
            menuContext.present(promptController(context: context, text: PGStrings.Sending.Rules.replacementPrompt, value: current?.replacement, characterLimit: 512, apply: { replacement in
                guard let replacement else {
                    return
                }
                var updated = PGOutgoingPipeline.replacementRules.value
                let rule = PGTextReplacementRule(source: source, replacement: replacement)
                if let index, index < updated.count {
                    updated[index] = rule
                } else {
                    updated.removeAll(where: { $0.source.lowercased() == source.lowercased() })
                    updated.append(rule)
                }
                PGOutgoingPipeline.replacementRules.set(updated)
            }))
        }))
    }
    return pgMakeEditableListScreen(context: context, content: {
        let items = PGOutgoingPipeline.replacementRules.value.enumerated().map { index, rule in
            return PGEditableListItem(id: "\(index)", title: rule.source + " → " + rule.replacement)
        }
        return PGEditableListContent(title: PGStrings.Sending.Rules.title, addTitle: PGStrings.Sending.Rules.add, emptyText: PGStrings.Sending.Rules.empty, footer: PGStrings.Sending.Rules.footer, items: items)
    }, add: {
        edit(index: nil)
    }, select: { id in
        guard let index = Int(id) else {
            return
        }
        pgPresentActionSheet(context: context, title: nil, actions: [
            (PGStrings.Sending.Rules.edit, false, {
                edit(index: index)
            }),
            (PGStrings.Sending.Rules.delete, true, {
                var updated = PGOutgoingPipeline.replacementRules.value
                if index < updated.count {
                    updated.remove(at: index)
                    PGOutgoingPipeline.replacementRules.set(updated)
                }
            })
        ], present: { menuContext.present($0) })
    })
}

// MARK: - Keyword filter

func pgMakeKeywordsScreen(menuContext: PGMenuContext) -> ViewController {
    let context = menuContext.context
    return pgMakeEditableListScreen(context: context, content: {
        let items = PGMessagesSettings.keywords.value.enumerated().map { index, word in
            return PGEditableListItem(id: "\(index)", title: word)
        }
        return PGEditableListContent(title: PGStrings.Chats.Keywords.title, addTitle: PGStrings.Chats.Keywords.add, emptyText: PGStrings.Chats.Keywords.empty, footer: PGStrings.Chats.Keywords.footer, items: items)
    }, add: {
        menuContext.present(promptController(context: context, text: PGStrings.Chats.Keywords.prompt, value: nil, characterLimit: 256, apply: { value in
            guard let word = value?.trimmingCharacters(in: .whitespacesAndNewlines), !word.isEmpty else {
                return
            }
            if PGFilterPattern(word) == nil {
                menuContext.presentToast(PGStrings.Chats.Keywords.invalid)
                return
            }
            var words = PGMessagesSettings.keywords.value
            if !words.contains(where: { $0.caseInsensitiveCompare(word) == .orderedSame }) {
                words.append(word)
                PGMessagesSettings.keywords.set(words)
            }
        }))
    }, select: { id in
        guard let index = Int(id) else {
            return
        }
        pgPresentActionSheet(context: context, title: nil, actions: [
            (PGStrings.Chats.Keywords.delete, true, {
                var words = PGMessagesSettings.keywords.value
                if index < words.count {
                    words.remove(at: index)
                    PGMessagesSettings.keywords.set(words)
                }
            })
        ], present: { menuContext.present($0) })
    })
}

// MARK: - Peers of the account (local creator mode, notification exceptions)

/// Peers for a list screen: loaded once per set of keys, the list rebuilds when they arrive.
private final class PGPeerTitles {
    private(set) var peers: [PGPeerKey: EnginePeer] = [:]
    private let updated = ValuePromise<Int>(0, ignoreRepeated: false)
    private var counter = 0
    private var requested = Set<PGPeerKey>()

    var signal: Signal<Void, NoError> {
        return self.updated.get() |> map { _ in Void() }
    }

    func load(_ keys: [PGPeerKey], context: AccountContext) {
        let missing = keys.filter { !self.requested.contains($0) }
        if missing.isEmpty {
            return
        }
        for key in missing {
            self.requested.insert(key)
        }
        let _ = (context.engine.data.get(EngineDataMap(missing.map { TelegramEngine.EngineData.Item.Peer.Peer(id: PeerId(pgKey: $0)) }))
        |> deliverOnMainQueue).start(next: { [weak self] result in
            guard let self else {
                return
            }
            for (peerId, peer) in result {
                if let peer {
                    self.peers[peerId.pgKey] = peer
                }
            }
            self.counter += 1
            self.updated.set(self.counter)
        })
    }
}

/// «Скрытые авторы» of the message filter; added here or from the menu of a message.
func pgMakeHiddenAuthorsScreen(menuContext: PGMenuContext) -> ViewController {
    let context = menuContext.context
    let accountId = menuContext.accountID
    let titles = PGPeerTitles()
    return pgMakeEditableListScreen(context: context, extra: titles.signal, content: {
        let keys = PGMessagesSettings.hiddenAuthors.value(for: accountId).sorted()
        titles.load(keys, context: context)
        let items = keys.map { key -> PGEditableListItem in
            let peer = titles.peers[key]
            return PGEditableListItem(id: key.stringValue, title: peer?.debugDisplayTitle ?? key.stringValue, peer: peer)
        }
        return PGEditableListContent(title: PGStrings.Chats.HiddenAuthors.title, addTitle: PGStrings.Chats.HiddenAuthors.add, emptyText: PGStrings.Chats.HiddenAuthors.empty, footer: PGStrings.Chats.HiddenAuthors.footer, items: items)
    }, add: {
        guard let navigationController = menuContext.navigationController else {
            return
        }
        let controller = context.sharedContext.makePeerSelectionController(PeerSelectionControllerParams(context: context, filter: [.excludeSecretChats, .doNotSearchMessages], hasFilters: true, hasContactSelector: false))
        controller.peerSelected = { [weak controller] peer, _ in
            controller?.dismiss()
            PGMessageFilters.setAuthorHidden(true, author: peer.id.pgKey, account: accountId)
        }
        navigationController.pushViewController(controller)
    }, select: { id in
        guard let key = PGPeerKey(string: id) else {
            return
        }
        pgPresentActionSheet(context: context, title: nil, actions: [
            (PGStrings.Chats.HiddenAuthors.show, false, {
                PGMessageFilters.setAuthorHidden(false, author: key, account: accountId)
            })
        ], present: { menuContext.present($0) })
    })
}

func pgMakeLocalCreatorScreen(menuContext: PGMenuContext) -> ViewController {
    let context = menuContext.context
    let accountId = menuContext.accountID
    let titles = PGPeerTitles()
    return pgMakeEditableListScreen(context: context, extra: titles.signal, content: {
        let keys = PGMessagesSettings.localCreatorChannels.value(for: accountId).sorted()
        titles.load(keys, context: context)
        let items = keys.map { key -> PGEditableListItem in
            let peer = titles.peers[key]
            return PGEditableListItem(id: key.stringValue, title: peer?.debugDisplayTitle ?? key.stringValue, peer: peer)
        }
        return PGEditableListContent(title: PGStrings.Chats.LocalCreator.title, addTitle: nil, emptyText: PGStrings.Chats.LocalCreator.empty, footer: PGStrings.Chats.LocalCreator.footer, items: items)
    }, add: nil, select: { id in
        guard let key = PGPeerKey(string: id) else {
            return
        }
        pgPresentActionSheet(context: context, title: nil, actions: [
            (PGStrings.Chats.LocalCreator.disable, true, {
                PGLocalCreatorMode.setLocalMode(false, peerId: PeerId(pgKey: key), accountId: accountId)
            })
        ], present: { menuContext.present($0) })
    })
}

/// Per-chat exceptions of SG-H1; the extension reads them.
enum PGNotificationExceptions {
    static func peerKeys(accountId: PGAccountID) -> [PGPeerKey] {
        let pinned = PGMessagesSettings.pinnedNotificationExceptions.value(for: accountId)
        let mentions = PGMessagesSettings.mentionNotificationExceptions.value(for: accountId)
        var keys = Set<PGPeerKey>()
        for key in pinned.keys {
            if let value = PGPeerKey(string: key) {
                keys.insert(value)
            }
        }
        for key in mentions.keys {
            if let value = PGPeerKey(string: key) {
                keys.insert(value)
            }
        }
        return keys.sorted()
    }

    static func modeTitle(_ value: String?) -> String {
        guard let value, let mode = PGNotificationDeliveryMode(rawValue: value) else {
            return PGStrings.Notifications.Exceptions.general
        }
        switch mode {
        case .standard:
            return PGStrings.Notifications.Menu.modeStandard
        case .silent:
            return PGStrings.Notifications.Menu.modeSilent
        case .disabled:
            return PGStrings.Notifications.Menu.modeDisabled
        }
    }

    static func set(_ mode: PGNotificationDeliveryMode?, kind: PGNotificationFilter.Kind, peer: PGPeerKey, accountId: PGAccountID) {
        let setting: PGAccountSetting<[String: String]>
        switch kind {
        case .pinnedMessage:
            setting = PGMessagesSettings.pinnedNotificationExceptions
        case .mentionOrReply:
            setting = PGMessagesSettings.mentionNotificationExceptions
        }
        var values = setting.value(for: accountId)
        values[peer.stringValue] = mode?.rawValue
        setting.set(values, for: accountId)
    }

    static func chooseMode(kind: PGNotificationFilter.Kind, peer: PGPeerKey, accountId: PGAccountID, menuContext: PGMenuContext) {
        let title = kind == .pinnedMessage ? PGStrings.Notifications.Menu.pinned : PGStrings.Notifications.Menu.mentions
        pgPresentActionSheet(context: menuContext.context, title: title, actions: [
            (PGStrings.Notifications.Exceptions.general, false, {
                PGNotificationExceptions.set(nil, kind: kind, peer: peer, accountId: accountId)
            }),
            (PGStrings.Notifications.Menu.modeStandard, false, {
                PGNotificationExceptions.set(.standard, kind: kind, peer: peer, accountId: accountId)
            }),
            (PGStrings.Notifications.Menu.modeSilent, false, {
                PGNotificationExceptions.set(.silent, kind: kind, peer: peer, accountId: accountId)
            }),
            (PGStrings.Notifications.Menu.modeDisabled, false, {
                PGNotificationExceptions.set(.disabled, kind: kind, peer: peer, accountId: accountId)
            })
        ], present: { menuContext.present($0) })
    }
}

func pgMakeNotificationExceptionsScreen(menuContext: PGMenuContext) -> ViewController {
    let context = menuContext.context
    let accountId = menuContext.accountID
    let titles = PGPeerTitles()
    let edit: (PGPeerKey) -> Void = { key in
        pgPresentActionSheet(context: context, title: nil, actions: [
            (PGStrings.Notifications.Menu.pinned, false, {
                PGNotificationExceptions.chooseMode(kind: .pinnedMessage, peer: key, accountId: accountId, menuContext: menuContext)
            }),
            (PGStrings.Notifications.Menu.mentions, false, {
                PGNotificationExceptions.chooseMode(kind: .mentionOrReply, peer: key, accountId: accountId, menuContext: menuContext)
            }),
            (PGStrings.Notifications.Exceptions.remove, true, {
                PGNotificationExceptions.set(nil, kind: .pinnedMessage, peer: key, accountId: accountId)
                PGNotificationExceptions.set(nil, kind: .mentionOrReply, peer: key, accountId: accountId)
            })
        ], present: { menuContext.present($0) })
    }
    return pgMakeEditableListScreen(context: context, extra: titles.signal, content: {
        let keys = PGNotificationExceptions.peerKeys(accountId: accountId)
        titles.load(keys, context: context)
        let pinned = PGMessagesSettings.pinnedNotificationExceptions.value(for: accountId)
        let mentions = PGMessagesSettings.mentionNotificationExceptions.value(for: accountId)
        let items = keys.map { key -> PGEditableListItem in
            let peer = titles.peers[key]
            let label = PGStrings.Notifications.Exceptions.pinnedValue(mode: PGNotificationExceptions.modeTitle(pinned[key.stringValue])) + " · " + PGStrings.Notifications.Exceptions.mentionsValue(mode: PGNotificationExceptions.modeTitle(mentions[key.stringValue]))
            return PGEditableListItem(id: key.stringValue, title: peer?.debugDisplayTitle ?? key.stringValue, label: label, peer: peer)
        }
        return PGEditableListContent(title: PGStrings.Notifications.Exceptions.title, addTitle: PGStrings.Notifications.Exceptions.add, emptyText: PGStrings.Notifications.Exceptions.empty, footer: PGStrings.Notifications.Menu.footer, items: items)
    }, add: {
        guard let navigationController = menuContext.navigationController else {
            return
        }
        let controller = context.sharedContext.makePeerSelectionController(PeerSelectionControllerParams(context: context, filter: [.excludeSecretChats, .doNotSearchMessages], hasFilters: true, hasContactSelector: false))
        controller.peerSelected = { [weak controller] peer, _ in
            controller?.dismiss()
            edit(peer.id.pgKey)
        }
        navigationController.pushViewController(controller)
    }, select: { id in
        if let key = PGPeerKey(string: id) {
            edit(key)
        }
    })
}
