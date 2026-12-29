import Foundation
import PGCore

// Settings of the «Сообщения» zone (W2-3). Declared here, in the light shared module, because
// upstream modules below the feature layer (TranslateUI, ChatPresentationInterfaceState, the chat
// nodes, TelegramUI) and the notification service read some of them. Each is declared once.
// Toggles default to off; `messageMenu.*` children only matter while their master is on.

public enum PGTranslationServiceKind: String {
    case telegram
    case google
    case system
}

public enum PGNotificationDeliveryMode: String {
    case standard = "default"
    case silent
    case disabled
}

public enum PGMessagesSettings {
    // MARK: Restrictions («Реклама и спойлеры»)
    /// «Убрать рекламу»: on from the start. A key of its own: the old one (`restrictions.blockAds`) was off by default.
    public static let removeAds = PGSetting<Bool>("ads.remove", default: true)
    public static let revealSpoilers = PGSetting<Bool>("restrictions.revealSpoilers", default: false)

    // MARK: Sending («Отправка»)
    public static let wordReplacement = PGSetting<Bool>("sending.wordReplacement", default: false)
    public static let antiCaps = PGSetting<Bool>("sending.antiCaps", default: false)
    public static let hyperlinkSpoof = PGSetting<Bool>("sending.hyperlinkSpoof", default: false)
    /// The profile every outgoing text links to; per account (a peer of that account).
    public static let hyperlinkTarget = PGAccountSetting<PGPeerKey?>("sending.hyperlinkTarget", default: nil)
    public static let autoQuoteReply = PGSetting<Bool>("sending.autoQuoteReply", default: false)
    /// Sub-option of the quote: comments under channel posts are answered without a quote.
    public static let autoQuoteSkipComments = PGSetting<Bool>("sending.autoQuoteSkipComments", default: true)
    public static let anonymousStickers = PGSetting<Bool>("sending.anonymousStickers", default: false)
    public static let sendWithoutViaBot = PGSetting<Bool>("sending.sendWithoutViaBot", default: false)
    /// Sub-option: keep the bot's caption when the result is re-sent as a normal message.
    public static let keepInlineBotCaption = PGSetting<Bool>("sending.keepInlineBotCaption", default: true)
    public static let sendOnReturn = PGSetting<Bool>("sending.sendOnReturn", default: false)
    public static let hideSendAsButton = PGSetting<Bool>("sending.hideSendAsButton", default: false)
    /// PureGram: `PGSilentSendingMode`.
    public static let silentSending = PGSetting<String>("sending.silent", default: PGSilentSendingMode.never.rawValue)
    public static let hideAIButton = PGSetting<Bool>("sending.hideAIButton", default: false)
    public static let renameFiles = PGSetting<Bool>("sending.renameFiles", default: true)
    public static let rememberForwardOptions = PGSetting<Bool>("sending.rememberForwardOptions", default: true)
    static let forwardHideNames = PGSetting<Bool>("sending.forwardHideNames", default: false, flags: [.noExport])
    static let forwardHideCaptions = PGSetting<Bool>("sending.forwardHideCaptions", default: false, flags: [.noExport])

    // MARK: Translation («Перевод»)
    public static let translationService = PGSetting<String>("translation.service", default: PGTranslationServiceKind.telegram.rawValue)
    /// The user saw and accepted the notice that texts go to a third-party service.
    public static let translationThirdPartyAccepted = PGSetting<Bool>("translation.thirdPartyAccepted", default: false, flags: [.noExport])
    public static let quickTranslateButton = PGSetting<Bool>("translation.quickButton", default: false)
    public static let translateBeforeSending = PGSetting<Bool>("translation.beforeSending", default: false)
    public static let translateBeforeSendingLanguage = PGSetting<String>("translation.beforeSendingLanguage", default: "en")
    /// Outgoing language per chat (peer key → language code); per account.
    public static let outgoingLanguages = PGAccountSetting<[String: String]>("translation.outgoingLanguages", default: [:])
    public static let photoTranslation = PGSetting<Bool>("translation.photo", default: false)

    // MARK: Message menu and gestures («Меню и жесты»)
    // Defaults follow Swiftgram (W6-SGD, owner's decision 2026-10-29): its menu always has «В Избранное»,
    // «Без автора» and «Ограничить» (`contextShow…` = true), so the custom menu and these items are on;
    // Telegram's own items stay shown. Turned-off items are hidden — no «PureGram» submenu, and no
    // «Выбрать от автора» (both removed by the owner, 2026-10-29).
    public static let customMessageMenu = PGSetting<Bool>("messageMenu.custom", default: true)
    public static let menuShowReply = PGSetting<Bool>("messageMenu.reply", default: true)
    public static let menuShowPin = PGSetting<Bool>("messageMenu.pin", default: true)
    public static let menuShowReport = PGSetting<Bool>("messageMenu.report", default: true)
    public static let menuShowRestrict = PGSetting<Bool>("messageMenu.restrict", default: true)
    public static let menuShowSaveMedia = PGSetting<Bool>("messageMenu.saveMedia", default: true)
    public static let menuShowReplies = PGSetting<Bool>("messageMenu.replies", default: true)
    public static let menuSaveToCloud = PGSetting<Bool>("messageMenu.saveToCloud", default: true)
    public static let menuForwardWithoutAuthor = PGSetting<Bool>("messageMenu.forwardWithoutAuthor", default: true)
    /// Order of the menu's items by their stable ids («tg.reply», «pg.saveToCloud»…); [] = Telegram's
    /// order. Applied with the custom menu on (OWN1108-B item 12).
    public static let menuOrder = PGSetting<[String]>("messageMenu.order", default: [])
    public static let doubleTapToEdit = PGSetting<Bool>("gestures.doubleTapToEdit", default: false)
    public static let disableVideoPipSwipe = PGSetting<Bool>("gestures.disableVideoPipSwipe", default: false)

    // MARK: Chats («Чаты»)
    // «Безлимитные закрепы» have no setting: always on (owner's decision 2026-10-22); their per-account
    // state lives in the account's Postbox (PGMessages, `PGPinnedTailStore`).
    public static let unlimitedSearchHistory = PGSetting<Bool>("chats.unlimitedSearchHistory", default: false)
    public static let hideGreetingSticker = PGSetting<Bool>("chats.hideGreetingSticker", default: false)
    public static let hideJoinedContacts = PGSetting<Bool>("chats.hideJoinedContacts", default: true)
    /// The state of `hideJoinedContacts` this account's chat list was last brought to.
    public static let hideJoinedContactsApplied = PGAccountSetting<Bool>("chats.hideJoinedContactsApplied", default: false, flags: [.noExport])
    public static let keywordFilter = PGSetting<Bool>("chats.keywordFilter", default: false)
    public static let keywords = PGSetting<[String]>("chats.keywords", default: [])
    /// PureGram: what the filter matches is left out of groups and channels instead of being dimmed.
    public static let keywordHide = PGSetting<Bool>("chats.keywordHide", default: false)
    /// PureGram: authors whose messages are left out of groups and channels while the filter is on; per account.
    public static let hiddenAuthors = PGAccountSetting<Set<PGPeerKey>>("chats.hiddenAuthors", default: [])
    public static let hideChannelBottomButton = PGSetting<Bool>("chats.hideChannelBottomButton", default: false)
    /// «Без перехода к следующему каналу и теме»: one switch since 2026-10-27 (was one per channel / topic).
    public static let disableScrollToNext = PGSetting<Bool>("chats.disableScrollToNext", default: false)
    public static let disableDeleteEffect = PGSetting<Bool>("chats.disableDeleteEffect", default: false)
    public static let hideRecordButton = PGSetting<Bool>("chats.hideRecordButton", default: false)
    /// Channels shown as if the user created them («локальный режим»); per account.
    public static let localCreatorChannels = PGAccountSetting<Set<PGPeerKey>>("chats.localCreatorChannels", default: [])

    // MARK: Notifications («Уведомления», read by the notification service)
    public static let pinnedNotifications = PGSetting<String>("notifications.pinned", default: PGNotificationDeliveryMode.standard.rawValue, scope: .appGroup, flags: [.extensions])
    public static let mentionNotifications = PGSetting<String>("notifications.mentions", default: PGNotificationDeliveryMode.standard.rawValue, scope: .appGroup, flags: [.extensions])
    /// Per chat (peer key → mode), per account.
    public static let pinnedNotificationExceptions = PGAccountSetting<[String: String]>("notifications.pinnedExceptions", default: [:], flags: [.extensions])
    public static let mentionNotificationExceptions = PGAccountSetting<[String: String]>("notifications.mentionExceptions", default: [:], flags: [.extensions])

    /// Touches every declaration so the registry knows them before export, search and migrations.
    static func declare() {
        let _ = PGMessagesSettings.removeAds
        let _ = PGMessagesSettings.revealSpoilers
        let _ = PGMessagesSettings.wordReplacement
        let _ = PGMessagesSettings.antiCaps
        let _ = PGMessagesSettings.hyperlinkSpoof
        let _ = PGMessagesSettings.hyperlinkTarget
        let _ = PGMessagesSettings.autoQuoteReply
        let _ = PGMessagesSettings.autoQuoteSkipComments
        let _ = PGMessagesSettings.anonymousStickers
        let _ = PGMessagesSettings.sendWithoutViaBot
        let _ = PGMessagesSettings.keepInlineBotCaption
        let _ = PGMessagesSettings.sendOnReturn
        let _ = PGMessagesSettings.hideSendAsButton
        let _ = PGMessagesSettings.silentSending
        let _ = PGMessagesSettings.hideAIButton
        let _ = PGMessagesSettings.renameFiles
        let _ = PGMessagesSettings.rememberForwardOptions
        let _ = PGMessagesSettings.forwardHideNames
        let _ = PGMessagesSettings.forwardHideCaptions
        let _ = PGMessagesSettings.hideJoinedContacts
        let _ = PGMessagesSettings.hideJoinedContactsApplied
        let _ = PGMessagesSettings.translationService
        let _ = PGMessagesSettings.translationThirdPartyAccepted
        let _ = PGMessagesSettings.quickTranslateButton
        let _ = PGMessagesSettings.translateBeforeSending
        let _ = PGMessagesSettings.translateBeforeSendingLanguage
        let _ = PGMessagesSettings.outgoingLanguages
        let _ = PGMessagesSettings.photoTranslation
        let _ = PGMessagesSettings.customMessageMenu
        let _ = PGMessagesSettings.menuShowReply
        let _ = PGMessagesSettings.menuShowPin
        let _ = PGMessagesSettings.menuShowReport
        let _ = PGMessagesSettings.menuShowRestrict
        let _ = PGMessagesSettings.menuShowSaveMedia
        let _ = PGMessagesSettings.menuShowReplies
        let _ = PGMessagesSettings.menuSaveToCloud
        let _ = PGMessagesSettings.menuForwardWithoutAuthor
        let _ = PGMessagesSettings.menuOrder
        let _ = PGMessagesSettings.doubleTapToEdit
        let _ = PGMessagesSettings.disableVideoPipSwipe
        let _ = PGMessagesSettings.unlimitedSearchHistory
        let _ = PGMessagesSettings.hideGreetingSticker
        let _ = PGMessagesSettings.keywordFilter
        let _ = PGMessagesSettings.keywords
        let _ = PGMessagesSettings.keywordHide
        let _ = PGMessagesSettings.hiddenAuthors
        let _ = PGMessagesSettings.hideChannelBottomButton
        let _ = PGMessagesSettings.disableScrollToNext
        let _ = PGMessagesSettings.disableDeleteEffect
        let _ = PGMessagesSettings.hideRecordButton
        let _ = PGMessagesSettings.localCreatorChannels
        let _ = PGMessagesSettings.pinnedNotifications
        let _ = PGMessagesSettings.mentionNotifications
        let _ = PGMessagesSettings.pinnedNotificationExceptions
        let _ = PGMessagesSettings.mentionNotificationExceptions
    }
}
