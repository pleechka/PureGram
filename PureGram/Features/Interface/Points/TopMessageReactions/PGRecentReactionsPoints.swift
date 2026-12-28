// Compiled into TopMessageReactions (filegroup //PureGram/Features/Interface:TopMessageReactionsPointSources).
// Owner: W2-5 («Свои недавние реакции»).

import Foundation
import SwiftSignalKit
import TelegramCore
import AccountContext
import PGCore

public enum PGRecentReactionsHooks {
    /// Transformer of the "top" reactions a message's reaction panel starts with (Telegram's
    /// cloud list). Called once per panel: return signals, keep resolved files cached.
    public static let topReactions = PGHookPoint<(Signal<[RecentReactionItem], NoError>, AccountContext, EngineRawMessage) -> Signal<[RecentReactionItem], NoError>>("reactions.top")
}

func pgTopReactions(_ signal: Signal<[RecentReactionItem], NoError>, context: AccountContext, message: EngineRawMessage) -> Signal<[RecentReactionItem], NoError> {
    if PGRecentReactionsHooks.topReactions.isEmpty {
        return signal
    }
    var result = signal
    for handler in PGRecentReactionsHooks.topReactions.handlers {
        result = handler(result, context, message)
    }
    return result
}
