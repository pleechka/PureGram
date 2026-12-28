import Foundation
import UIKit
import Display
import SwiftSignalKit
import Postbox
import TelegramCore
import TelegramPresentationData
import AccountContext
import ChatListUI
import LocalizedPeerData
import PGCore
import PGFeaturesShared

// «Исключения»: kinds of chats (groups, bots, channels), chats picked by hand, folders of THIS
// account. Folder membership is computed by the app (category folders included) and kept in an
// account setting the notification service reads too; it follows folder changes while the
// account runs and is refreshed when the app comes back.

enum PGAntiDeleteFolderSync {
    private static var started: [AccountRecordId: Disposable] = [:]
    private static var activeAccountsDisposable: Disposable?

    /// Recomputes the chats of the excluded folders of one account.
    static func sync(context: AccountContext) -> Signal<Never, NoError> {
        let account = context.account.id.pg
        let folderIds = PGAntiDeleteSettings.excludedFolders.value(for: account)
        if folderIds.isEmpty {
            return Signal { subscriber in
                if !PGAntiDeleteSettings.excludedFolderPeers.value(for: account).isEmpty {
                    PGAntiDeleteSettings.excludedFolderPeers.set([], for: account)
                }
                subscriber.putCompletion()
                return EmptyDisposable
            }
        }
        let accountPeerId = context.account.peerId
        let postbox = context.account.postbox
        return context.engine.peers.currentChatListFilters()
        |> take(1)
        |> mapToSignal { filters -> Signal<Set<PGPeerKey>, NoError> in
            var selected: [ChatListFilterData] = []
            for filter in filters {
                if case let .filter(id, _, _, data) = filter, folderIds.contains(id) {
                    selected.append(data)
                }
            }
            return postbox.transaction { transaction -> Set<PGPeerKey> in
                var result = Set<PGPeerKey>()
                for var data in selected {
                    // Membership must not change on every read or mute.
                    data.excludeRead = false
                    data.excludeMuted = false
                    let predicate = chatListFilterPredicate(filter: data, accountPeerId: accountPeerId)
                    for peer in transaction.getChatListPeers(groupId: .root, filterPredicate: predicate, additionalFilter: nil) {
                        result.insert(peer.id.pgKey)
                    }
                    if !data.excludeArchived {
                        for peer in transaction.getChatListPeers(groupId: Namespaces.PeerGroup.archive, filterPredicate: predicate, additionalFilter: nil) {
                            result.insert(peer.id.pgKey)
                        }
                    }
                    for peerId in data.includePeers.peers + data.includePeers.pinnedPeers {
                        result.insert(peerId.pgKey)
                    }
                }
                return result
            }
        }
        |> deliverOn(PGAntiDeleteAccounts.shared.queue)
        |> map { peers -> Void in
            if PGAntiDeleteSettings.excludedFolderPeers.value(for: account) != peers {
                PGAntiDeleteSettings.excludedFolderPeers.set(peers, for: account)
            }
            return Void()
        }
        |> ignoreValues
    }

    /// Follows the folders and the excluded-folder setting of every running account (main thread).
    static func start(sharedContext: SharedAccountContext) {
        if PGAntiDeleteFolderSync.activeAccountsDisposable != nil {
            return
        }
        PGAntiDeleteFolderSync.activeAccountsDisposable = (sharedContext.activeAccountContexts
        |> deliverOnMainQueue).start(next: { accounts in
            var alive = Set<AccountRecordId>()
            for (id, context, _) in accounts.accounts {
                alive.insert(id)
                if PGAntiDeleteFolderSync.started[id] != nil {
                    continue
                }
                let trigger = combineLatest(context.engine.peers.updatedChatListFilters(), PGAntiDeleteSettings.excludedFolders.signal(for: id.pg))
                // A burst of folder updates becomes one recomputation (the previous wait is dropped).
                PGAntiDeleteFolderSync.started[id] = (trigger
                |> mapToSignal { _ -> Signal<Never, NoError> in
                    return Signal<Void, NoError>.single(Void())
                    |> delay(1.0, queue: PGAntiDeleteAccounts.shared.queue)
                    |> mapToSignal { _ -> Signal<Never, NoError> in
                        return PGAntiDeleteFolderSync.sync(context: context)
                    }
                }).start()
            }
            for (id, disposable) in PGAntiDeleteFolderSync.started where !alive.contains(id) {
                disposable.dispose()
                PGAntiDeleteFolderSync.started.removeValue(forKey: id)
            }
        })
    }

    /// Foreground refresh: chats move between category folders without a folder change.
    static func refreshAll(sharedContext: SharedAccountContext) -> Signal<Never, NoError> {
        return sharedContext.activeAccountContexts
        |> take(1)
        |> mapToSignal { accounts -> Signal<Never, NoError> in
            var signal: Signal<Never, NoError> = .complete()
            for (_, context, _) in accounts.accounts {
                signal = signal |> then(PGAntiDeleteFolderSync.sync(context: context))
            }
            return signal
        }
    }
}

func pgMakeAntiDeleteExclusionsController(context: AccountContext) -> ViewController {
    let account = context.account.id.pg
    weak var weakController: ViewController?

    let peers = PGAntiDeleteSettings.excludedPeers.signal(for: account)
    |> mapToSignal { keys -> Signal<[EnginePeer], NoError> in
        let ids = keys.sorted().map { PeerId(pgKey: $0) }
        return context.engine.data.get(EngineDataMap(ids.map(TelegramEngine.EngineData.Item.Peer.Peer.init)))
        |> map { result -> [EnginePeer] in
            return ids.compactMap { id in
                return result[id] ?? nil
            }
        }
    }

    // A folder hidden from the app (a locked secret folder) is not listed; an exclusion already set
    // on it stays in force (the folder sync reads every folder).
    let model = combineLatest(queue: .mainQueue(), PGSettingsStore.shared.revision, peers, pgChatListFolders(context.engine.peers.updatedChatListFilters(), context: context))
    |> map { _, peers, filters -> PGADScreenModel in
        var model = PGADScreenModel(title: .text(PGStrings.AntiDelete.Exclusions.title), sections: [])

        let kinds: [(id: String, title: String, setting: PGSetting<Bool>)] = [
            ("groups", PGStrings.AntiDelete.Exclusions.groups, PGAntiDeleteSettings.excludeGroups),
            ("bots", PGStrings.AntiDelete.Exclusions.bots, PGAntiDeleteSettings.excludeBots),
            ("channels", PGStrings.AntiDelete.Exclusions.channels, PGAntiDeleteSettings.excludeChannels)
        ]
        var kindRows: [PGADRow] = [PGADRow(id: "kinds.header", kind: .header(PGStrings.AntiDelete.Exclusions.kindsHeader))]
        for item in kinds {
            kindRows.append(PGADRow(id: "kind.\(item.id)", kind: .toggle(title: item.title, value: item.setting.value)))
            let setting = item.setting
            model.toggle["kind.\(item.id)"] = { value in
                setting.set(value)
            }
        }
        kindRows.append(PGADRow(id: "kind.edits", kind: .toggle(title: PGStrings.AntiDelete.Exclusions.editsInExclusions, value: PGAntiDeleteSettings.editsInExclusions.value)))
        model.toggle["kind.edits"] = { value in
            PGAntiDeleteSettings.editsInExclusions.set(value)
        }
        kindRows.append(PGADRow(id: "kinds.footer", kind: .footer(PGStrings.AntiDelete.Exclusions.kindsFooter)))
        model.sections.append(PGADSection(id: "kinds", rows: kindRows))

        var chatRows: [PGADRow] = [PGADRow(id: "chats.header", kind: .header(PGStrings.AntiDelete.Exclusions.chatsHeader))]
        chatRows.append(PGADRow(id: "chats.add", kind: .action(title: PGStrings.AntiDelete.Exclusions.addChat, destructive: false)))
        model.tap["chats.add"] = {
            let controller = context.sharedContext.makePeerSelectionController(PeerSelectionControllerParams(context: context, filter: [.excludeSavedMessages, .doNotSearchMessages], hasContactSelector: false, title: PGStrings.AntiDelete.Exclusions.addChat))
            controller.peerSelected = { [weak controller] peer, _ in
                var current = PGAntiDeleteSettings.excludedPeers.value(for: account)
                current.insert(peer.id.pgKey)
                PGAntiDeleteSettings.excludedPeers.set(current, for: account)
                controller?.dismiss()
            }
            (weakController?.navigationController as? NavigationController)?.pushViewController(controller)
        }
        for peer in peers {
            let rowId = "chat.\(peer.id.pgKey.stringValue)"
            chatRows.append(PGADRow(id: rowId, kind: .peer(peer: peer, text: "", label: "", removeTitle: PGStrings.AntiDelete.Exclusions.remove)))
            let key = peer.id.pgKey
            model.remove[rowId] = {
                var current = PGAntiDeleteSettings.excludedPeers.value(for: account)
                current.remove(key)
                PGAntiDeleteSettings.excludedPeers.set(current, for: account)
            }
        }
        chatRows.append(PGADRow(id: "chats.footer", kind: .footer(PGStrings.AntiDelete.Exclusions.chatsFooter)))
        model.sections.append(PGADSection(id: "chats", rows: chatRows))

        var folderRows: [PGADRow] = [PGADRow(id: "folders.header", kind: .header(PGStrings.AntiDelete.Exclusions.foldersHeader))]
        let excludedFolders = PGAntiDeleteSettings.excludedFolders.value(for: account)
        var hasFolders = false
        for filter in filters {
            guard case let .filter(id, title, emoticon, _) = filter else {
                continue
            }
            hasFolders = true
            let rowId = "folder.\(id)"
            folderRows.append(PGADRow(id: rowId, kind: .toggle(title: (emoticon.map { $0 + " " } ?? "") + title.text, value: excludedFolders.contains(id))))
            model.toggle[rowId] = { value in
                var current = PGAntiDeleteSettings.excludedFolders.value(for: account)
                if value {
                    current.insert(id)
                } else {
                    current.remove(id)
                }
                PGAntiDeleteSettings.excludedFolders.set(current, for: account)
                let _ = PGAntiDeleteFolderSync.sync(context: context).start()
            }
        }
        folderRows.append(PGADRow(id: "folders.footer", kind: .footer(hasFolders ? PGStrings.AntiDelete.Exclusions.foldersFooter : PGStrings.AntiDelete.Exclusions.foldersEmpty)))
        model.sections.append(PGADSection(id: "folders", rows: folderRows))
        return model
    }

    let controller = pgMakeADListController(context: context, model: model)
    weakController = controller
    return controller
}
