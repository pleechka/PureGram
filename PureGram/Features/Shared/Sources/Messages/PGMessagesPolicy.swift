import Foundation
import Postbox
import SwiftSignalKit
import TelegramCore
import PGCore

/// Ready answers for upstream modules that sit below the feature layer (the chat nodes,
/// ChatPresentationInterfaceState, TranslateUI, TelegramUI's own files). Every answer is a snapshot
/// read (PGCore), safe on any thread and in layout; the call sites are one-line `// PURE:` forks.
public enum PGMessagesPolicy {
    // MARK: Chats

    /// Empty private chats show the plain «no messages here» placeholder (and nothing is preloaded).
    public static var hidesGreetingSticker: Bool {
        return PGMessagesSettings.hideGreetingSticker.value
    }

    /// The Mute / Unmute button at the bottom of a broadcast channel the user is subscribed to.
    public static var hidesChannelBottomButton: Bool {
        return PGMessagesSettings.hideChannelBottomButton.value
    }

    /// «Pull up for the next unread channel». One switch with the topics since 2026-10-27; the two
    /// answers stay apart because their call sites in the chat are apart.
    public static var allowsScrollToNextChannel: Bool {
        return !PGMessagesSettings.disableScrollToNext.value
    }

    /// «Pull up for the next topic» in forums (the same switch as the channels).
    public static var allowsScrollToNextTopic: Bool {
        return !PGMessagesSettings.disableScrollToNext.value
    }

    /// The «Send as» avatar button in the composer.
    public static var hidesSendAsButton: Bool {
        return PGMessagesSettings.hideSendAsButton.value
    }

    public static var hidesAIButton: Bool {
        return PGMessagesSettings.hideAIButton.value
    }

    /// The channel is in the local creator mode on this account: the composer opens, messages stay
    /// on this device (see PGLocalCreatorMode in PGMessages).
    public static func isLocalCreatorMode(accountId: AccountRecordId, peerId: PeerId) -> Bool {
        let channels = PGMessagesSettings.localCreatorChannels.value(for: accountId.pg)
        if channels.isEmpty {
            return false
        }
        return channels.contains(peerId.pgKey)
    }

    /// The message filter leaves messages out of groups and channels (PGMessageFilters in PGMessages),
    /// so a chat may end with messages nobody sees.
    public static func filtersHideMessages(account: PGAccountID) -> Bool {
        if !PGMessagesSettings.keywordFilter.value {
            return false
        }
        return PGMessagesSettings.keywordHide.value || !PGMessagesSettings.hiddenAuthors.value(for: account).isEmpty
    }

    // MARK: Restrictions

    /// «Анти-спойлер» for places that are not message cells (input panels, notifications, shared
    /// media); cells get it from the message decoration.
    public static var revealsSpoilers: Bool {
        return PGMessagesSettings.revealSpoilers.value
    }

    /// `entities` without spoilers when the anti-spoiler is on.
    public static func visibleEntities(_ entities: [MessageTextEntity]) -> [MessageTextEntity] {
        if !PGMessagesSettings.revealSpoilers.value {
            return entities
        }
        return entities.filter { entity in
            if case .Spoiler = entity.type {
                return false
            }
            return true
        }
    }

    // MARK: Translation

    public static var translationService: PGTranslationServiceKind {
        let kind = PGTranslationServiceKind(rawValue: PGMessagesSettings.translationService.value) ?? .telegram
        switch kind {
        case .telegram:
            return .telegram
        case .google:
            // A third-party service is used only after the user accepted the notice.
            return PGMessagesSettings.translationThirdPartyAccepted.value ? .google : .telegram
        case .system:
            if #available(iOS 18.0, *) {
                return .system
            } else {
                return .telegram
            }
        }
    }

    /// Chat translation (the bar, «Translate entire chat», the Translate button) works without
    /// Telegram Premium. Always, as in Swiftgram (W6-SGD, owner's decision 2026-10-29): with Google /
    /// the system service the providers of PGMessages translate; with Telegram's server a chat of an
    /// account without Premium goes through Telegram's text translation
    /// (`translateChatWithoutPremium`), never through a third party.
    public static var translatesChatsWithoutPremium: Bool {
        return true
    }

    /// The chat translation bar's request (`translateMessageIds`, TranslateUI) for an account without
    /// Premium when Telegram's server is the service: Telegram translates whole chats (by message ids)
    /// for Premium only, so the messages are sent as texts (`messages.translateText` with `text`, which
    /// Telegram serves without Premium), up to 20 per request, one request after another — what
    /// Swiftgram does (`translateMessagesViaText`). nil: upstream's request (Premium, or Google / the
    /// system service, which `PGTranslationHooks.translateMessages` answers).
    public static func translateChatWithoutPremium(account: Account, isPremium: Bool, messageIds: [MessageId], toLang: String) -> Signal<Never, NoError>? {
        // PureGram: the server does not know the local Premium, so its account translates by texts too.
        if (isPremium && !PGExtrasSettings.localPremium.value) || messageIds.isEmpty || PGMessagesPolicy.translationService != .telegram {
            return nil
        }
        let messages = TelegramEngine(account: account).messages
        return PGStoredMessagesTranslation.translate(postbox: account.postbox, messageIds: messageIds, toLang: toLang, maxTextsPerCall: 20, translateTexts: { texts in
            return messages.translate(texts: texts, toLang: toLang)
        })
        |> ignoreValues
        |> `catch` { _ -> Signal<Never, NoError> in
            return .complete()
        }
    }

    /// The language outgoing messages of this chat are translated to, if the user set one.
    public static func outgoingLanguage(accountId: AccountRecordId, peerId: PeerId) -> String? {
        let values = PGMessagesSettings.outgoingLanguages.value(for: accountId.pg)
        if values.isEmpty {
            return nil
        }
        return values[peerId.pgKey.stringValue]
    }

    public static func setOutgoingLanguage(_ language: String?, accountId: AccountRecordId, peerId: PeerId) {
        var values = PGMessagesSettings.outgoingLanguages.value(for: accountId.pg)
        values[peerId.pgKey.stringValue] = language
        PGMessagesSettings.outgoingLanguages.set(values, for: accountId.pg)
    }
}
