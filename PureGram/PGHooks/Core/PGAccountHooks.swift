// Compiled into TelegramCore (filegroup //PureGram/PGHooks:TelegramCoreHookSources).
// Account lifecycle points. Called from Account.swift / AccountManager.swift.

import Foundation
import Postbox
import SwiftSignalKit
import PGCore

/// What a feature learns when an account starts in this process (app or extension).
public struct PGAccountStartContext {
    public let id: AccountRecordId
    public let peerId: PeerId
    public let basePath: String
    /// True for accounts started only to finish a logout or for a short extension task.
    public let isSupplementary: Bool
    public let postbox: Postbox
    public let network: Network
}

public enum PGAccountHooks {
    /// Observer. An account's state machinery is about to start; its PureGram settings
    /// (`PGAccountSetting`) are already loaded. Runs on the thread that creates the account.
    public static let accountWillStart = PGHookPoint<(PGAccountStartContext) -> Void>("account.willStart")

    /// Observer. The account is being removed (logged out); its directory is deleted afterwards.
    public static let accountWillBeRemoved = PGHookPoint<(AccountRecordId) -> Void>("account.willBeRemoved")

    /// The record id of the account whose own peer is `accountPeerId`, once it started in this
    /// process. Lets handlers that only get an account peer id (Core points) reach
    /// account-scoped settings: `PGAccountSetting.value(for: id.pg)`.
    public static func accountId(forAccountPeerId accountPeerId: PeerId) -> AccountRecordId? {
        return pgAccountIdsByPeerId.with { $0[accountPeerId] }
    }
}

private let pgAccountIdsByPeerId = Atomic<[PeerId: AccountRecordId]>(value: [:])

/// PURE hook target: first statement of `Account.init`, before the account's managers start.
func pgAccountWillStart(id: AccountRecordId, basePath: String, peerId: PeerId, supplementary: Bool, postbox: Postbox, network: Network) {
    // PGCore bridge (W1-1): loads <basePath>/puregram/settings.json and runs account migrations.
    pgCoreAccountDidLoad(id: id, basePath: basePath)
    let _ = network.pgAccountId.swap(id)
    let _ = pgAccountIdsByPeerId.modify { current in
        var current = current
        current[peerId] = id
        return current
    }
    if PGAccountHooks.accountWillStart.isEmpty {
        return
    }
    let context = PGAccountStartContext(id: id, peerId: peerId, basePath: basePath, isSupplementary: supplementary, postbox: postbox, network: network)
    for handler in PGAccountHooks.accountWillStart.handlers {
        handler(context)
    }
}

/// PURE hook target: `standaloneStateManager` (notification service) — no `Account` object
/// exists there, so the account's settings are loaded here, before its network starts.
func pgStandaloneAccountWillStart(id: AccountRecordId, basePath: String, peerId: PeerId) {
    pgCoreAccountDidLoad(id: id, basePath: basePath)
    let _ = pgAccountIdsByPeerId.modify { current in
        var current = current
        current[peerId] = id
        return current
    }
}

/// PURE hook target: an account record is about to be removed for good (logout).
func pgAccountWillBeRemoved(id: AccountRecordId) {
    for handler in PGAccountHooks.accountWillBeRemoved.handlers {
        handler(id)
    }
    let _ = pgAccountIdsByPeerId.modify { current in
        return current.filter { $0.value != id }
    }
    pgCoreAccountWillBeRemoved(id: id)
}

/// The account peer id stored in the account's own Postbox state, for points that are called
/// without one (autoremove timers, interactive deletions without a state manager).
func pgAccountPeerId(transaction: Transaction) -> PeerId? {
    return (transaction.getState() as? AuthorizedAccountState)?.peerId
}
