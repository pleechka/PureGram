import Foundation
import SwiftSignalKit
import Postbox
import TelegramCore
import AccountContext
import PGCore
import PGFeaturesShared

/// Per-account machinery of the zone, started the first time the UI meets an account (its root
/// screens, a chat, a menu) and kept while the account lives. Each piece runs only while its
/// setting asks for it:
///
/// - folder exceptions → the folder definitions and contacts follow `updatedChatListFilters` and
///   the contact list (no stored peer snapshots that go stale);
/// - «Скрыть сообщения заблокированных» → the blocked list of this account, all pages;
/// - an unfinished «Подглядеть онлайн» is undone; old exception ids are resolved once;
/// - the offline guard checks that the server really shows the account offline while ghost mode hides it.
///
/// Main thread only.
final class PGGhostAccounts {
    static let shared = PGGhostAccounts()

    private final class Services {
        weak var context: AccountContext?
        var offlineGuard: PGGhostOfflineGuard
        let settingsDisposable = DisposableSet()
        let foldersDisposable = MetaDisposable()
        let recoveryDisposable = MetaDisposable()
        let offlineDisposable = MetaDisposable()

        init(context: AccountContext) {
            self.context = context
            self.offlineGuard = PGGhostOfflineGuard(account: context.account)
        }

        deinit {
            self.settingsDisposable.dispose()
            self.foldersDisposable.dispose()
            self.recoveryDisposable.dispose()
            self.offlineDisposable.dispose()
        }
    }

    private var services: [PGAccountID: Services] = [:]

    private init() {
    }

    func accountWillBeRemoved(_ account: PGAccountID) {
        self.services.removeValue(forKey: account)
    }

    func context(for account: PGAccountID) -> AccountContext? {
        return self.services[account]?.context
    }

    var contexts: [AccountContext] {
        return self.services.values.compactMap { $0.context }
    }

    /// Main thread.
    func note(_ context: AccountContext) {
        let account = context.account.id.pg
        if let existing = self.services[account] {
            if existing.context == nil {
                existing.context = context
                existing.offlineGuard = PGGhostOfflineGuard(account: context.account)
            }
            return
        }
        let services = Services(context: context)
        self.services[account] = services

        services.settingsDisposable.add((PGGhostSettings.exceptFolders.signal(for: account)
        |> map { !$0.isEmpty }
        |> distinctUntilChanged
        |> deliverOnMainQueue).start(next: { [weak services] needed in
            guard let services = services else {
                return
            }
            if needed, let context = services.context {
                services.foldersDisposable.set(combineLatest(
                    context.engine.peers.updatedChatListFilters(),
                    context.engine.data.subscribe(TelegramEngine.EngineData.Item.Contacts.List(includePresences: false))
                ).start(next: { filters, contacts in
                    var folders: [Int32: ChatListFilterData] = [:]
                    for filter in filters {
                        if case let .filter(id, _, _, data) = filter {
                            folders[id] = data
                        }
                    }
                    PGGhostPeerTraits.shared.updateFolders(folders, account: account)
                    PGGhostPeerTraits.shared.updateContacts(Set(contacts.peers.map { $0.id }), account: account)
                    PGGhostPresence.shared.exceptionsDidChange()
                }))
            } else {
                services.foldersDisposable.set(nil)
                PGGhostPeerTraits.shared.updateFolders([:], account: account)
                PGGhostPeerTraits.shared.updateContacts([], account: account)
            }
        }))

        services.settingsDisposable.add((PGGhostSettings.hideBlockedMessages.signal(for: account)
        |> distinctUntilChanged
        |> deliverOnMainQueue).start(next: { [weak services] enabled in
            if enabled, let context = services?.context {
                PGGhostBlockedPeers.shared.reload(context: context)
            } else if !enabled {
                PGGhostBlockedPeers.shared.clear(account: account)
            }
        }))

        services.recoveryDisposable.set(PGGhostPeekOnline.recoverIfNeeded(context: context).start())
    }

    /// The account did something the server may count as being online: the guard looks at once.
    func checkOfflineSoon(account: PGAccountID) {
        self.services[account]?.offlineGuard.checkSoon()
    }

    /// One "offline" a few seconds after a send that ghost mode lets out while it hides online:
    /// the server counts the send as activity. Re-armed by every send, so a burst ends with one request.
    func scheduleOfflineAfterSend(context: AccountContext) {
        let account = context.account.id.pg
        guard let services = self.services[account] else {
            return
        }
        let accountObject = context.account
        services.offlineDisposable.set((Signal<Never, NoError>.complete()
        |> delay(3.0, queue: Queue.mainQueue())
        |> then(Signal<Never, NoError> { subscriber in
            // Only if "online" is still kept off when the time comes.
            if PGGhostPresence.shared.resolvedOnline(true, account: account) {
                subscriber.putCompletion()
                return EmptyDisposable
            }
            return PGGhostExplicitReads.sendOffline(account: accountObject).start(completed: {
                subscriber.putCompletion()
            })
        })).start())
    }

    /// Re-applies «Прочитать локально» after the server reset a chat's read state (holes, state
    /// reset), so a chat read locally does not come back unread. Runs from the foreground scheduler.
    static func reapplyLocalReads(context: AccountContext) -> Signal<Never, NoError> {
        let account = context.account.id.pg
        let local = PGGhostReadLedger.shared.pendingKeys(account: account).local
        if local.isEmpty {
            return .complete()
        }
        return context.account.postbox.transaction { transaction -> [MessageIndex] in
            var result: [MessageIndex] = []
            for (key, maxId) in local {
                guard let peerKey = PGPeerKey(string: key) else {
                    continue
                }
                let peerId = PeerId(pgKey: peerKey)
                guard let state = transaction.getCombinedPeerReadState(peerId), state.count > 0 else {
                    continue
                }
                if let message = transaction.getMessage(MessageId(peerId: peerId, namespace: Namespaces.Message.Cloud, id: maxId)) {
                    result.append(message.index)
                }
            }
            return result
        }
        |> mapToSignal { indices -> Signal<Never, NoError> in
            var signal: Signal<Never, NoError> = .complete()
            for index in indices {
                signal = signal |> then(context.engine.messages.applyMaxReadIndexInteractively(index: index) |> ignoreValues)
            }
            return signal
        }
    }
}
