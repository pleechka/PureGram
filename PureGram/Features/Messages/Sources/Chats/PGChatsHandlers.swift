import Foundation
import TelegramCore
import PGCore
import PGFeaturesShared

/// The «Чаты» section. Most of it is read directly by upstream forks through `PGMessagesPolicy`
/// (greeting sticker, channel button, pull to the next channel / topic, «Send as»); here are the
/// parts that go through hook points. «Безлимитные закрепы» — `PGPinnedChats`.
enum PGChatsHandlers {
    /// «История поиска без лимита» keeps up to this many recent chats (upstream: 20). Every entry is
    /// observed when the search opens, so the list is long but never unbounded.
    static let recentSearchCeiling = 200

    static func register() {
        PGLimitHooks.recentSearchLimit.register({ limit in
            if PGMessagesSettings.unlimitedSearchHistory.value {
                return max(limit, PGChatsHandlers.recentSearchCeiling)
            }
            return nil
        })
    }
}
