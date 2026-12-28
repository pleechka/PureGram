// Compiled into TelegramCore (filegroup //PureGram/PGHooks:TelegramCoreHookSources).
// «Убрать рекламу»: the ads are cut where Telegram asks the server for them, so no screen, present or
// future, has any to show and no request for them is made.

import Foundation
import SwiftSignalKit
import PGCore

public enum PGAdsHooks {
    /// Policy (any `true`): the app asks for no ads and shows none. Any thread: answer from memory.
    public static let removesAds = PGHookPoint<() -> Bool>("ads.removesAds")

    /// Providers of a signal that emits whenever `removesAds` would answer differently, its current
    /// state first.
    public static let changes = PGHookPoint<() -> Signal<Void, NoError>>("ads.changes")
}

/// PURE hook target: the ads of a chat, a bot chat and a video (`AdMessagesHistoryContextImpl`), of
/// the search (`_internal_searchAdPeers`) and of the News feeds (`FeedSponsoredMessagesContext`).
func pgRemovesAds() -> Bool {
    for handler in PGAdsHooks.removesAds.handlers {
        if handler() {
            return true
        }
    }
    return false
}

private func pgRemovesAdsSignal() -> Signal<Bool, NoError> {
    let changes = PGAdsHooks.changes.handlers.map { $0() }
    if changes.isEmpty {
        return .single(pgRemovesAds())
    }
    return combineLatest(changes)
    |> map { _ -> Bool in
        return pgRemovesAds()
    }
    |> distinctUntilChanged
}

/// PURE hook target: `FeedSponsoredMessagesContext.state` — News keeps its screen for the whole
/// session, so the ads it has already loaded leave when the setting is turned on.
func pgFeedAdsState(_ signal: Signal<FeedSponsoredMessagesContext.State, NoError>) -> Signal<FeedSponsoredMessagesContext.State, NoError> {
    if PGAdsHooks.removesAds.isEmpty {
        return signal
    }
    return combineLatest(signal, pgRemovesAdsSignal())
    |> map { state, removesAds -> FeedSponsoredMessagesContext.State in
        if !removesAds || state.messages.isEmpty {
            return state
        }
        return FeedSponsoredMessagesContext.State(firstAfterPosts: nil, postsBetween: nil, messages: [], generation: state.generation)
    }
    |> distinctUntilChanged
}

/// PURE hook target: `_internal_getServerProvidedSuggestions` — the banners above the chat list that
/// sell something: Premium offers and the links the server sends. The account's own notices (a new
/// login, the password, a failed payment, birthdays) stay.
func pgSuggestionsWithoutAds(_ signal: Signal<[ServerProvidedSuggestion], NoError>) -> Signal<[ServerProvidedSuggestion], NoError> {
    if PGAdsHooks.removesAds.isEmpty {
        return signal
    }
    return combineLatest(signal, pgRemovesAdsSignal())
    |> map { suggestions, removesAds -> [ServerProvidedSuggestion] in
        if !removesAds {
            return suggestions
        }
        return suggestions.filter { suggestion in
            switch suggestion {
            case .upgradePremium, .annualPremium, .restorePremium, .xmasPremiumGift, .link:
                return false
            default:
                return true
            }
        }
    }
    |> distinctUntilChanged
}
