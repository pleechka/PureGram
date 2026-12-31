// Compiled into TelegramCore (filegroup //PureGram/PGHooks:TelegramCoreHookSources).
// What the server shows other people about the account's own "last seen" (OWN1108-B item 8: the «when?»
// badge of Settings in ghost mode, and the check that ghost mode really keeps the account offline). The
// client never stores its own presence (`updatePeerPresences` drops the account's peer), so it is asked for:
// one `users.getUsers([self])`, which changes nothing on the server. The requests live here because the API
// layer is TelegramCore's own.

import Foundation
import Postbox
import SwiftSignalKit
internal import TelegramApi

/// The account's status as the server keeps it. "Online" is the server's own word: comparing its time with
/// the device's clock calls an account online that has just gone offline, when that clock is a little behind.
public struct PGOwnPresence {
    public let presence: EnginePeer.Presence
    public let isOnline: Bool
    /// An "online" was found and answered with "offline"; `isOnline` is what the server said after that.
    public var wasOnline: Bool = false
}

public enum PGOwnPresenceRequest {
    /// `was_online` of `userStatusOffline`, or online; nil when the server did not answer.
    public static func lastSeen(account: Account) -> Signal<PGOwnPresence?, NoError> {
        return account.network.request(Api.functions.users.getUsers(id: [Api.InputUser.inputUserSelf]))
        |> map { users -> PGOwnPresence? in
            guard let user = users.first, let presence = TelegramUserPresence(apiUser: user) else {
                return nil
            }
            var isOnline = false
            if case let .user(userData) = user, let status = userData.status, case .userStatusOnline = status {
                isOnline = true
            }
            return PGOwnPresence(presence: EnginePeer.Presence(presence), isOnline: isOnline)
        }
        |> `catch` { _ -> Signal<PGOwnPresence?, NoError> in
            return .single(nil)
        }
    }

    /// Asks for the status and, when the server shows the account online while `shouldHide` says it must not,
    /// sends one "offline" and asks again. The last answer. "Offline" goes out only against a wrong "online":
    /// a needless one could move "last seen" to this moment.
    public static func hideIfOnline(account: Account, shouldHide: @escaping () -> Bool) -> Signal<PGOwnPresence?, NoError> {
        return PGOwnPresenceRequest.lastSeen(account: account)
        |> mapToSignal { presence -> Signal<PGOwnPresence?, NoError> in
            guard let presence, presence.isOnline, shouldHide() else {
                return .single(presence)
            }
            return PGExplicitReadRequests.sendOffline(account: account)
            |> mapToSignal { _ -> Signal<PGOwnPresence?, NoError> in
            }
            |> then(PGOwnPresenceRequest.lastSeen(account: account)
            |> map { updated -> PGOwnPresence? in
                var result = updated ?? presence
                result.wasOnline = true
                return result
            })
        }
    }
}
