import Foundation
import UIKit
import Display
import Postbox
import SwiftSignalKit
import TelegramCore
import TelegramPresentationData
import AccountContext
import PresentationDataUtils
import ItemListUI
import TranslateUI
import PGCore
import PGSettingsUI
import PGFeaturesShared

/// Menu rows of the zone (PLAN §2.2): «Сообщения» › «Реклама и спойлеры», «Отправка», «Перевод»,
/// «Меню и жесты» and the «Чаты» / «Уведомления» sections of the category screen.
/// Order is sparse (step 100); titles are evaluated at display time.
enum PGMessagesMenu {
    static let rulesTab = PGMenuTabID("sending.rules")
    static let keywordsTab = PGMenuTabID("chats.keywords")
    static let hiddenAuthorsTab = PGMenuTabID("chats.hiddenAuthors")
    static let localCreatorTab = PGMenuTabID("chats.localCreator")
    static let exceptionsTab = PGMenuTabID("notifications.exceptions")

    static let sendingTextSection = PGMenuSectionID("sending.text")
    static let sendingRepliesSection = PGMenuSectionID("sending.replies")
    static let sendingInputSection = PGMenuSectionID("sending.input")
    static let translationServiceSection = PGMenuSectionID("translation.service")
    static let gesturesSection = PGMenuSectionID("gestures.main")
    static let notificationsSection = PGMenuSectionID("notifications.main")

    static func register() {
        PGMessagesMenu.registerRestrictions()
        PGMessagesMenu.registerSending()
        PGMessagesMenu.registerTranslation()
        PGMessagesMenu.registerMenuAndGestures()
        PGMessagesMenu.registerChats()
        PGMessagesMenu.registerNotifications()
    }

    private static func toggle(_ id: String, section: PGMenuSectionID, order: Int, setting: PGSetting<Bool>, title: @escaping () -> String, subtitle: (() -> String)? = nil, isVisible: ((PGMenuContext) -> Bool)? = nil, keywords: @escaping () -> [String] = { [] }) -> PGMenuRow {
        return PGMenuRow(id: id, section: section, order: order, title: title, subtitle: subtitle, kind: .toggle(.global(setting)), isVisible: isVisible, searchKeywords: keywords)
    }

    // MARK: Restrictions

    private static func registerRestrictions() {
        let section = PGMenuSectionID.main(of: .messagesRestrictions)
        PGMenuRegistry.register(toggle("ads.remove", section: section, order: 500, setting: PGMessagesSettings.removeAds, title: { PGStrings.Restrictions.Menu.removeAds }, subtitle: { PGStrings.Restrictions.Menu.removeAdsInfo }, keywords: { [PGStrings.Restrictions.Menu.removeAdsKeywords] }))
        PGMenuRegistry.register(toggle("restrictions.revealSpoilers", section: section, order: 700, setting: PGMessagesSettings.revealSpoilers, title: { PGStrings.Restrictions.Menu.revealSpoilers }, subtitle: { PGStrings.Restrictions.Menu.revealSpoilersInfo }))
    }

    // MARK: Sending

    private static func registerSending() {
        let screen = PGMenuScreenID.tab(.messagesSending)
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGMessagesMenu.sendingTextSection, screen: screen, order: 300, header: { PGStrings.Sending.Menu.textHeader }, footer: { _ in PGStrings.Sending.Menu.textFooter }))
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGMessagesMenu.sendingRepliesSection, screen: screen, order: 400, header: { PGStrings.Sending.Menu.repliesHeader }))
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGMessagesMenu.sendingInputSection, screen: screen, order: 500, header: { PGStrings.Sending.Menu.inputHeader }))

        PGMenuRegistry.register(PGMenuRow(id: "sending.preview", section: .preview(of: .messagesSending), order: 100, title: { "" }, kind: .preview(.miniChat(PGMiniChatConfiguration(scope: "sending", height: 150.0, content: { context in
            return PGSendingPreview.content(context)
        })))))

        let text = PGMessagesMenu.sendingTextSection
        PGMenuRegistry.register(toggle("sending.wordReplacement", section: text, order: 100, setting: PGMessagesSettings.wordReplacement, title: { PGStrings.Sending.Menu.wordReplacement }, subtitle: { PGStrings.Sending.Menu.wordReplacementInfo }, keywords: { [PGStrings.Sending.Menu.keywordText] }))
        PGMenuRegistry.register(tab: PGMenuTabDescriptor(id: PGMessagesMenu.rulesTab, parent: screen, title: { PGStrings.Sending.Rules.title }, makeScreen: { context in
            return pgMakeReplacementRulesScreen(menuContext: context)
        }))
        PGMenuRegistry.register(PGMenuRow(id: "sending.rules", section: text, order: 200, title: { PGStrings.Sending.Menu.rules }, kind: .tab(PGMessagesMenu.rulesTab), isVisible: { _ in PGMessagesSettings.wordReplacement.value }, label: { _ in
            return PGStrings.Sending.Menu.rulesCount(count: PGOutgoingPipeline.replacementRules.value.count)
        }))
        PGMenuRegistry.register(toggle("sending.antiCaps", section: text, order: 300, setting: PGMessagesSettings.antiCaps, title: { PGStrings.Sending.Menu.antiCaps }, subtitle: { PGStrings.Sending.Menu.antiCapsInfo }))
        PGMenuRegistry.register(toggle("sending.hyperlink", section: text, order: 600, setting: PGMessagesSettings.hyperlinkSpoof, title: { PGStrings.Sending.Menu.hyperlink }, subtitle: { PGStrings.Sending.Menu.hyperlinkInfo }))
        PGMenuRegistry.register(PGMenuRow(id: "sending.hyperlinkTarget", section: text, order: 700, title: { PGStrings.Sending.Menu.hyperlinkTarget }, kind: .action({ context in
            PGHyperlinkTarget.edit(menuContext: context)
        }), isVisible: { _ in PGMessagesSettings.hyperlinkSpoof.value }, label: { context in
            return PGHyperlinkTarget.label(menuContext: context)
        }))

        let replies = PGMessagesMenu.sendingRepliesSection
        PGMenuRegistry.register(toggle("sending.autoQuote", section: replies, order: 100, setting: PGMessagesSettings.autoQuoteReply, title: { PGStrings.Sending.Menu.autoQuote }, subtitle: { PGStrings.Sending.Menu.autoQuoteInfo }))
        PGMenuRegistry.register(toggle("sending.autoQuoteSkipComments", section: replies, order: 200, setting: PGMessagesSettings.autoQuoteSkipComments, title: { PGStrings.Sending.Menu.autoQuoteSkipComments }, isVisible: { _ in PGMessagesSettings.autoQuoteReply.value }))
        PGMenuRegistry.register(toggle("sending.anonymousStickers", section: replies, order: 300, setting: PGMessagesSettings.anonymousStickers, title: { PGStrings.Sending.Menu.anonymousStickers }, subtitle: { PGStrings.Sending.Menu.anonymousStickersInfo }))
        PGMenuRegistry.register(toggle("sending.withoutVia", section: replies, order: 400, setting: PGMessagesSettings.sendWithoutViaBot, title: { PGStrings.Sending.Menu.withoutVia }, subtitle: { PGStrings.Sending.Menu.withoutViaInfo }))
        PGMenuRegistry.register(toggle("sending.keepCaption", section: replies, order: 500, setting: PGMessagesSettings.keepInlineBotCaption, title: { PGStrings.Sending.Menu.keepCaption }, isVisible: { _ in PGMessagesSettings.sendWithoutViaBot.value }))

        let input = PGMessagesMenu.sendingInputSection
        PGMenuRegistry.register(toggle("sending.sendOnReturn", section: input, order: 100, setting: PGMessagesSettings.sendOnReturn, title: { PGStrings.Sending.Menu.sendOnReturn }, subtitle: { PGStrings.Sending.Menu.sendOnReturnInfo }))
        PGMenuRegistry.register(toggle("sending.hideSendAs", section: input, order: 200, setting: PGMessagesSettings.hideSendAsButton, title: { PGStrings.Sending.Menu.hideSendAs }))
        PGMenuRegistry.register(toggle("sending.hideAI", section: input, order: 220, setting: PGMessagesSettings.hideAIButton, title: { PGStrings.Sending.Menu.hideAI }, subtitle: { PGStrings.Sending.Menu.hideAIInfo }))
        PGMenuRegistry.register(toggle("sending.renameFiles", section: input, order: 240, setting: PGMessagesSettings.renameFiles, title: { PGStrings.Sending.Menu.renameFiles }, subtitle: { PGStrings.Sending.Menu.renameFilesInfo }))
        PGMenuRegistry.register(toggle("sending.rememberForward", section: input, order: 260, setting: PGMessagesSettings.rememberForwardOptions, title: { PGStrings.Sending.Menu.rememberForward }, subtitle: { PGStrings.Sending.Menu.rememberForwardInfo }))
        PGMenuRegistry.register(PGMenuRow(id: "sending.silent", section: input, order: 300, title: { PGStrings.Sending.Menu.silent }, kind: .choice(.global(PGMessagesSettings.silentSending), options: [
            PGMenuChoiceOption(value: PGSilentSendingMode.never.rawValue, title: { PGStrings.Sending.Menu.silentNever }),
            PGMenuChoiceOption(value: PGSilentSendingMode.ghostMode.rawValue, title: { PGStrings.Sending.Menu.silentGhostMode }),
            PGMenuChoiceOption(value: PGSilentSendingMode.always.rawValue, title: { PGStrings.Sending.Menu.silentAlways })
        ])))
    }

    // MARK: Translation

    private static func registerTranslation() {
        let screen = PGMenuScreenID.tab(.messagesTranslation)
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGMessagesMenu.translationServiceSection, screen: screen, order: 300, footer: { _ in PGStrings.Translation.Menu.serviceFooter }))

        // An incoming message in another language shows the quick translate button (when it is on),
        // the outgoing one the translation before sending.
        PGMenuRegistry.register(PGMenuRow(id: "translation.preview", section: .preview(of: .messagesTranslation), order: 100, title: { "" }, kind: .preview(.miniChat(PGMiniChatConfiguration(scope: "translation", height: 200.0, content: { _ in
            return PGMiniChatContent(header: nil, messages: [
                PGPreviewMessage(id: 1, isOutgoing: false, text: PGStrings.Translation.Preview.incoming, ageSeconds: 120),
                PGPreviewMessage(id: 2, isOutgoing: true, text: PGStrings.Translation.Preview.result, reply: PGPreviewReply(author: PGStrings.Translation.Preview.input, text: PGStrings.Translation.Preview.source), ageSeconds: 60)
            ])
        })))))

        PGMenuRegistry.register(PGMenuRow(id: "translation.service", section: PGMessagesMenu.translationServiceSection, order: 100, title: { PGStrings.Translation.Menu.service }, kind: .action({ context in
            PGTranslationMenu.chooseService(menuContext: context)
        }), searchKeywords: { [PGStrings.Translation.Menu.keyword] }, label: { _ in
            return PGTranslationMenu.serviceTitle(PGTranslationServiceKind(rawValue: PGMessagesSettings.translationService.value) ?? .telegram)
        }))

        let main = PGMenuSectionID.main(of: .messagesTranslation)
        PGMenuRegistry.register(toggle("translation.quickButton", section: main, order: 100, setting: PGMessagesSettings.quickTranslateButton, title: { PGStrings.Translation.Menu.quickButton }, subtitle: { PGStrings.Translation.Menu.quickButtonInfo }))
        PGMenuRegistry.register(toggle("translation.beforeSending", section: main, order: 200, setting: PGMessagesSettings.translateBeforeSending, title: { PGStrings.Translation.Menu.beforeSending }, subtitle: { PGStrings.Translation.Menu.beforeSendingInfo }))
        PGMenuRegistry.register(PGMenuRow(id: "translation.beforeSendingLanguage", section: main, order: 300, title: { PGStrings.Translation.Menu.beforeSendingLanguage }, kind: .choice(.global(PGMessagesSettings.translateBeforeSendingLanguage), options: PGTranslationMenu.languageOptions()), isVisible: { _ in PGMessagesSettings.translateBeforeSending.value }))
        PGMenuRegistry.register(toggle("translation.photo", section: main, order: 400, setting: PGMessagesSettings.photoTranslation, title: { PGStrings.Translation.Menu.photo }, subtitle: { PGStrings.Translation.Menu.photoInfo }))
        PGMenuRegistry.register(PGMenuRow(id: "translation.telegramSettings", section: main, order: 500, title: { PGStrings.Translation.Menu.telegramSettings }, subtitle: { PGStrings.Translation.Menu.telegramSettingsInfo }, kind: .action({ context in
            if let make = PGSettingsUIEnvironment.shared.makeTelegramLanguageController {
                context.push(make(context.context))
            }
        }), isVisible: { _ in PGSettingsUIEnvironment.shared.makeTelegramLanguageController != nil }))
    }

    // MARK: Menu and gestures

    private static func registerMenuAndGestures() {
        let main = PGMenuSectionID.main(of: .messagesMenuGestures)
        // The items themselves (show / hide, order by ≡) are a screen of their own since OWN1108-B item 12:
        // the row «Пункты меню» right below is PGInterface's (it owns the reorderable list).
        PGMenuRegistry.register(toggle("messageMenu.custom", section: main, order: 100, setting: PGMessagesSettings.customMessageMenu, title: { PGStrings.MessageMenu.Menu.custom }, subtitle: { PGStrings.MessageMenu.Menu.customInfo }))

        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGMessagesMenu.gesturesSection, screen: .tab(.messagesMenuGestures), order: 300, header: { PGStrings.Gestures.Menu.header }))
        PGMenuRegistry.register(toggle("gestures.doubleTapToEdit", section: PGMessagesMenu.gesturesSection, order: 100, setting: PGMessagesSettings.doubleTapToEdit, title: { PGStrings.Gestures.Menu.doubleTapToEdit }, subtitle: { PGStrings.Gestures.Menu.doubleTapToEditInfo }))
        PGMenuRegistry.register(toggle("gestures.disableVideoPipSwipe", section: PGMessagesMenu.gesturesSection, order: 200, setting: PGMessagesSettings.disableVideoPipSwipe, title: { PGStrings.Gestures.Menu.disableVideoPipSwipe }, subtitle: { PGStrings.Gestures.Menu.disableVideoPipSwipeInfo }))
    }

    // MARK: Chats

    private static func registerChats() {
        let section = PGMenuSectionID.messagesChats
        PGMenuRegistry.register(toggle("chats.unlimitedSearch", section: section, order: 200, setting: PGMessagesSettings.unlimitedSearchHistory, title: { PGStrings.Chats.Menu.unlimitedSearch }, subtitle: { PGStrings.Chats.Menu.unlimitedSearchInfo }))
        PGMenuRegistry.register(toggle("chats.hideGreeting", section: section, order: 300, setting: PGMessagesSettings.hideGreetingSticker, title: { PGStrings.Chats.Menu.hideGreeting }, subtitle: { PGStrings.Chats.Menu.hideGreetingInfo }))
        PGMenuRegistry.register(toggle("chats.hideJoinedContacts", section: section, order: 350, setting: PGMessagesSettings.hideJoinedContacts, title: { PGStrings.Chats.Menu.hideJoined }, subtitle: { PGStrings.Chats.Menu.hideJoinedInfo }))
        PGMenuRegistry.register(toggle("chats.keywordFilter", section: section, order: 400, setting: PGMessagesSettings.keywordFilter, title: { PGStrings.Chats.Menu.keywordFilter }, subtitle: { PGStrings.Chats.Menu.keywordFilterInfo }))
        PGMenuRegistry.register(tab: PGMenuTabDescriptor(id: PGMessagesMenu.keywordsTab, parent: .category(.messages), title: { PGStrings.Chats.Keywords.title }, makeScreen: { context in
            return pgMakeKeywordsScreen(menuContext: context)
        }))
        PGMenuRegistry.register(PGMenuRow(id: "chats.keywords", section: section, order: 500, title: { PGStrings.Chats.Menu.keywords }, kind: .tab(PGMessagesMenu.keywordsTab), isVisible: { _ in PGMessagesSettings.keywordFilter.value }, label: { _ in
            return PGStrings.Chats.Menu.keywordsCount(count: PGMessagesSettings.keywords.value.count)
        }))
        PGMenuRegistry.register(toggle("chats.keywordHide", section: section, order: 510, setting: PGMessagesSettings.keywordHide, title: { PGStrings.Chats.Menu.keywordHide }, subtitle: { PGStrings.Chats.Menu.keywordHideInfo }, isVisible: { _ in PGMessagesSettings.keywordFilter.value }))
        PGMenuRegistry.register(tab: PGMenuTabDescriptor(id: PGMessagesMenu.hiddenAuthorsTab, parent: .category(.messages), title: { PGStrings.Chats.HiddenAuthors.title }, makeScreen: { context in
            return pgMakeHiddenAuthorsScreen(menuContext: context)
        }))
        PGMenuRegistry.register(PGMenuRow(id: "chats.hiddenAuthors", section: section, order: 520, title: { PGStrings.Chats.HiddenAuthors.title }, kind: .tab(PGMessagesMenu.hiddenAuthorsTab), isVisible: { _ in PGMessagesSettings.keywordFilter.value }, label: { context in
            let count = PGMessagesSettings.hiddenAuthors.value(for: context.accountID).count
            return count > 0 ? "\(count)" : nil
        }))
        PGMenuRegistry.register(toggle("chats.hideChannelButton", section: section, order: 600, setting: PGMessagesSettings.hideChannelBottomButton, title: { PGStrings.Chats.Menu.hideChannelButton }, subtitle: { PGStrings.Chats.Menu.hideChannelButtonInfo }))
        // One switch for channels and forum topics (2026-10-27).
        PGMenuRegistry.register(toggle("chats.noNext", section: section, order: 700, setting: PGMessagesSettings.disableScrollToNext, title: { PGStrings.Chats.Menu.noNext }, subtitle: { PGStrings.Chats.Menu.noNextInfo }))
        PGMenuRegistry.register(toggle("chats.noDeleteEffect", section: section, order: 900, setting: PGMessagesSettings.disableDeleteEffect, title: { PGStrings.Chats.Menu.noDeleteEffect }, subtitle: { PGStrings.Chats.Menu.noDeleteEffectInfo }))
        PGMenuRegistry.register(toggle("chats.hideRecordButton", section: section, order: 1000, setting: PGMessagesSettings.hideRecordButton, title: { PGStrings.Chats.Menu.hideRecordButton }, subtitle: { PGStrings.Chats.Menu.hideRecordButtonInfo }))
        PGMenuRegistry.register(tab: PGMenuTabDescriptor(id: PGMessagesMenu.localCreatorTab, parent: .category(.messages), title: { PGStrings.Chats.LocalCreator.title }, makeScreen: { context in
            return pgMakeLocalCreatorScreen(menuContext: context)
        }))
        PGMenuRegistry.register(PGMenuRow(id: "chats.localCreator", section: section, order: 1100, title: { PGStrings.Chats.Menu.localCreator }, subtitle: { PGStrings.Chats.Menu.localCreatorInfo }, kind: .tab(PGMessagesMenu.localCreatorTab), label: { context in
            return PGStrings.Chats.Menu.localCreatorCount(count: PGMessagesSettings.localCreatorChannels.value(for: context.accountID).count)
        }))
        // «Безлимитные закрепы» have no switch (always on, owner's decision 2026-10-22). The section
        // ends with what the user has to know about them: where they work and that the pins beyond
        // Telegram's limit stay on this device. Found by search as «закрепы».
        PGMenuRegistry.register(PGMenuRow(id: "chats.unlimitedPins", section: section, order: 10000, title: { PGStrings.Chats.Menu.unlimitedPins }, subtitle: { PGStrings.Chats.Menu.unlimitedPinsInfo }, kind: .custom({ context in
            return ItemListTextItem(presentationData: context.itemListPresentationData, text: .plain(PGStrings.Chats.Menu.unlimitedPinsInfo), sectionId: context.sectionId)
        }), searchKeywords: { [PGStrings.Chats.Menu.keywordPins] }))
    }

    // MARK: Notifications

    private static func registerNotifications() {
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGMessagesMenu.notificationsSection, screen: .category(.messages), order: 400, header: { PGStrings.Notifications.Menu.header }, footer: { _ in PGStrings.Notifications.Menu.footer }))
        let options = [
            PGMenuChoiceOption(value: PGNotificationDeliveryMode.standard.rawValue, title: { PGStrings.Notifications.Menu.modeStandard }),
            PGMenuChoiceOption(value: PGNotificationDeliveryMode.silent.rawValue, title: { PGStrings.Notifications.Menu.modeSilent }),
            PGMenuChoiceOption(value: PGNotificationDeliveryMode.disabled.rawValue, title: { PGStrings.Notifications.Menu.modeDisabled })
        ]
        let section = PGMessagesMenu.notificationsSection
        PGMenuRegistry.register(PGMenuRow(id: "notifications.pinned", section: section, order: 100, title: { PGStrings.Notifications.Menu.pinned }, kind: .choice(.global(PGMessagesSettings.pinnedNotifications), options: options)))
        PGMenuRegistry.register(PGMenuRow(id: "notifications.mentions", section: section, order: 200, title: { PGStrings.Notifications.Menu.mentions }, kind: .choice(.global(PGMessagesSettings.mentionNotifications), options: options)))
        PGMenuRegistry.register(tab: PGMenuTabDescriptor(id: PGMessagesMenu.exceptionsTab, parent: .category(.messages), title: { PGStrings.Notifications.Exceptions.title }, makeScreen: { context in
            return pgMakeNotificationExceptionsScreen(menuContext: context)
        }))
        PGMenuRegistry.register(PGMenuRow(id: "notifications.exceptions", section: section, order: 300, title: { PGStrings.Notifications.Menu.exceptions }, kind: .tab(PGMessagesMenu.exceptionsTab), label: { context in
            return PGStrings.Notifications.Menu.exceptionsCount(count: PGNotificationExceptions.peerKeys(accountId: context.accountID).count)
        }))
    }
}

/// «было → станет» on a real bubble: the sample text run through the enabled stages.
enum PGSendingPreview {
    static func content(_ context: PGMenuContext) -> PGMiniChatContent {
        let sample = PGStrings.Sending.Preview.sample
        let configuration = PGOutgoingPipeline.configuration(accountId: context.accountID)
        let pipelineContext = PGTextPipelineContext(isBot: false, isSavedMessages: false, isVerbatim: false)
        let result = PGOutgoingPipeline.run(PGOutgoingText(text: sample, entities: []), configuration: configuration, context: pipelineContext, hyperlinkTarget: nil)
        return PGMiniChatContent(header: nil, messages: [
            PGPreviewMessage(id: 1, isOutgoing: true, text: result.text, reply: PGPreviewReply(author: PGStrings.Sending.Preview.before, text: sample), ageSeconds: 60)
        ])
    }
}
