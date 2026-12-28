// Compiled into TelegramCore (filegroup //PureGram/PGHooks:TelegramCoreHookSources).
// The point where a new version of a person is stored over the old one: `updatePeersCustom`, which every
// update goes through.

import Foundation
import Postbox
import PGCore

public struct PGUserUpdate {
    /// The stored version, about to be replaced.
    public let previous: TelegramUser
    /// The version that will be stored.
    public let updated: TelegramUser
    public let transaction: Transaction

    public var accountPeerId: PeerId? {
        return pgAccountPeerId(transaction: self.transaction)
    }
}

public enum PGPeerUpdateHooks {
    /// Observer, INSIDE a Postbox transaction and for every person of every update: compare and return at
    /// once unless something the feature keeps has changed. May read and write through the transaction;
    /// files and network go to the feature's own queue.
    public static let userWillBeUpdated = PGHookPoint<(PGUserUpdate) -> Void>("peers.userWillBeUpdated")
}

/// PURE hook target: `updatePeersCustom`. Returns `updated` unchanged.
func pgUserWillBeUpdated(previous: Peer?, updated: Peer?, transaction: Transaction) -> Peer? {
    if PGPeerUpdateHooks.userWillBeUpdated.isEmpty {
        return updated
    }
    guard let previous = previous as? TelegramUser, let updatedUser = updated as? TelegramUser else {
        return updated
    }
    let update = PGUserUpdate(previous: previous, updated: updatedUser, transaction: transaction)
    for handler in PGPeerUpdateHooks.userWillBeUpdated.handlers {
        handler(update)
    }
    return updated
}
