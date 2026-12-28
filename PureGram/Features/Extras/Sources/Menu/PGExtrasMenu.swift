import Foundation
import SwiftSignalKit
import PGCore
import PGHooks
import PGSettingsUI
import PGFeaturesShared

/// Where the Swiftgram-parity features live in the PureGram menu (W5-SG): next to the similar rows
/// of each tab, in a few sections of their own. No new tab: every feature found its place.
enum PGExtrasMenu {
    // Own sections.
    static let linksSection = PGMenuSectionID("extras.links")
    static let messageToolsSection = PGMenuSectionID("extras.messageTools")
    static let groupsSection = PGMenuSectionID("extras.groups")
    static let chatListMenuSection = PGMenuSectionID("extras.chatListMenu")
    static let languageSection = PGMenuSectionID("extras.language")
    static let premiumSection = PGMenuSectionID("extras.premium")
    static let cacheSection = PGMenuSectionID("extras.cache")
    static let sessionsSection = PGMenuSectionID("extras.sessions")
    /// Right under «Уведомления» (no header of its own: the zone's footer speaks of chat exceptions).
    static let notificationsSection = PGMenuSectionID("extras.notifications")
    static let videoSection = PGMenuSectionID("extras.video")

    // Sections of other zones the rows join (at the end, after their own rows).
    static let sendingInputSection = PGMenuSectionID("sending.input")
    static let passcodeOptionsSection = PGMenuSectionID("security.passcode.options")
    /// W2-5's «Таббар» section of «Панели».
    static let panelsTabBarSection = PGMenuSectionID("appearance.panels.tabBar")

    static func register() {
        PGExtrasMenu.registerSections()
        PGExtrasMenu.registerMessages()
        PGExtrasMenu.registerGroups()
        PGExtrasMenu.registerAppearance()
        PGExtrasMenu.registerMedia()
        PGExtrasMenu.registerSecurity()
    }

    private static func registerSections() {
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGExtrasMenu.linksSection, screen: .tab(.messagesMenuGestures), order: 400, header: { PGStrings.Extras.Menu.linksHeader }))
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGExtrasMenu.messageToolsSection, screen: .tab(.messagesMenuGestures), order: 500, header: { PGStrings.Extras.Menu.messageToolsHeader }))
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGExtrasMenu.groupsSection, screen: .category(.messages), order: 350, header: { PGStrings.Extras.Menu.groupsHeader }))
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGExtrasMenu.chatListMenuSection, screen: .tab(.appearanceChatList), order: 700, header: { PGStrings.Extras.Menu.chatListMenuHeader }))
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGExtrasMenu.languageSection, screen: .tab(.appearanceProfileSettings), order: 600, header: { PGStrings.Extras.Menu.languageHeader }, footer: { _ in PGStrings.Extras.Menu.languageFooter }))
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGExtrasMenu.premiumSection, screen: .tab(.appearanceProfileSettings), order: 550, footer: { _ in PGStrings.Extras.Menu.localPremiumFooter }))
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGExtrasMenu.cacheSection, screen: .tab(.mediaDownloads), order: 700, header: { PGStrings.Extras.Menu.cacheHeader }, footer: { _ in PGStrings.Extras.Menu.cacheFooter }))
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGExtrasMenu.sessionsSection, screen: .tab(.securityAccounts), order: 400, header: { PGStrings.Extras.Menu.sessionsHeader }, footer: { _ in PGStrings.Extras.Menu.sessionsFooter }))
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGExtrasMenu.notificationsSection, screen: .category(.messages), order: 410))
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGExtrasMenu.videoSection, screen: .tab(.mediaDownloads), order: 650, header: { PGStrings.Extras.Menu.videoHeader }))
    }

    // MARK: Сообщения

    private static func registerMessages() {
        // Under «Уведомления» (category screen).
        PGMenuRegistry.register(toggle("extras.extraMuteDurations", section: PGExtrasMenu.notificationsSection, order: 100, setting: PGExtrasSettings.extraMuteDurations, title: { PGStrings.Extras.Menu.extraMuteDurations }, subtitle: { PGStrings.Extras.Menu.extraMuteDurationsInfo }))
        PGMenuRegistry.register(toggle("extras.hideAccountInNotifications", section: PGExtrasMenu.notificationsSection, order: 200, setting: PGExtrasSettings.hideAccountInNotifications, title: { PGStrings.Extras.Menu.hideAccountInNotifications }, subtitle: { PGStrings.Extras.Menu.hideAccountInNotificationsInfo }))

        // «Чаты» (category screen).
        PGMenuRegistry.register(toggle("extras.searchPartialWords", section: .messagesChats, order: 1200, setting: PGExtrasSettings.searchPartialWords, title: { PGStrings.Extras.Menu.searchPartialWords }, subtitle: { PGStrings.Extras.Menu.searchPartialWordsInfo }))

        // «Отправка» › «Ввод».
        PGMenuRegistry.register(toggle("extras.mentionChain", section: PGExtrasMenu.sendingInputSection, order: 9000, setting: PGExtrasSettings.mentionChain, title: { PGStrings.Extras.Menu.mentionChain }, subtitle: { PGStrings.Extras.Menu.mentionChainInfo }))
        PGMenuRegistry.register(toggle("extras.noRecordTooltip", section: PGExtrasMenu.sendingInputSection, order: 9100, setting: PGExtrasSettings.noRecordTooltip, title: { PGStrings.Extras.Menu.noRecordTooltip }, subtitle: { PGStrings.Extras.Menu.noRecordTooltipInfo }))

        // «Меню и жесты» › «Ссылки и «Поделиться»».
        let links = PGExtrasMenu.linksSection
        PGMenuRegistry.register(toggle("extras.linkPreviewOpensMedia", section: links, order: 100, setting: PGExtrasSettings.linkPreviewOpensMedia, title: { PGStrings.Extras.Menu.linkPreviewOpensMedia }, subtitle: { PGStrings.Extras.Menu.linkPreviewOpensMediaInfo }))
        PGMenuRegistry.register(toggle("extras.linkMenuShare", section: links, order: 200, setting: PGExtrasSettings.linkMenuShare, title: { PGStrings.Extras.Menu.linkMenuShare }, subtitle: { PGStrings.Extras.Menu.linkMenuShareInfo }))
        PGMenuRegistry.register(toggle("extras.bioLinks", section: links, order: 300, setting: PGExtrasSettings.bioLinks, title: { PGStrings.Extras.Menu.bioLinks }, subtitle: { PGStrings.Extras.Menu.bioLinksInfo }))
        PGMenuRegistry.register(toggle("extras.moreBrowsers", section: links, order: 400, setting: PGExtrasSettings.moreBrowsers, title: { PGStrings.Extras.Menu.moreBrowsers }, subtitle: { PGStrings.Extras.Menu.moreBrowsersInfo }))
        PGMenuRegistry.register(toggle("extras.systemShareSheet", section: links, order: 500, setting: PGExtrasSettings.systemShareSheet, title: { PGStrings.Extras.Menu.systemShareSheet }, subtitle: { PGStrings.Extras.Menu.systemShareSheetInfo }))
        PGMenuRegistry.register(toggle("extras.hideRepostToStory", section: links, order: 600, setting: PGExtrasSettings.hideRepostToStory, title: { PGStrings.Extras.Menu.hideRepostToStory }, subtitle: { PGStrings.Extras.Menu.hideRepostToStoryInfo }))

        // «Меню и жесты» › «Меню и выделение».
        let tools = PGExtrasMenu.messageToolsSection
        PGMenuRegistry.register(toggle("extras.selectionPanelButtons", section: tools, order: 200, setting: PGExtrasSettings.selectionPanelButtons, title: { PGStrings.Extras.Menu.selectionPanelButtons }, subtitle: { PGStrings.Extras.Menu.selectionPanelButtonsInfo }))
    }

    // MARK: Сообщения › Группы и каналы

    private static func registerGroups() {
        let section = PGExtrasMenu.groupsSection
        PGMenuRegistry.register(toggle("extras.adminListsForAllAdmins", section: section, order: 100, setting: PGExtrasSettings.adminListsForAllAdmins, title: { PGStrings.Extras.Menu.adminListsForAllAdmins }, subtitle: { PGStrings.Extras.Menu.adminListsForAllAdminsInfo }))
        PGMenuRegistry.register(toggle("extras.recentActionsShortcut", section: section, order: 200, setting: PGExtrasSettings.recentActionsShortcut, title: { PGStrings.Extras.Menu.recentActionsShortcut }, subtitle: { PGStrings.Extras.Menu.recentActionsShortcutInfo }))
        PGMenuRegistry.register(toggle("extras.administratorsMenuItem", section: section, order: 300, setting: PGExtrasSettings.administratorsMenuItem, title: { PGStrings.Extras.Menu.administratorsMenuItem }, subtitle: { PGStrings.Extras.Menu.administratorsMenuItemInfo }))
        PGMenuRegistry.register(toggle("extras.hiddenPinnedMenuItem", section: section, order: 400, setting: PGExtrasSettings.hiddenPinnedMenuItem, title: { PGStrings.Extras.Menu.hiddenPinnedMenuItem }, subtitle: { PGStrings.Extras.Menu.hiddenPinnedMenuItemInfo }))
        PGMenuRegistry.register(toggle("extras.restrictUntilTime", section: section, order: 500, setting: PGExtrasSettings.restrictUntilTime, title: { PGStrings.Extras.Menu.restrictUntilTime }, subtitle: { PGStrings.Extras.Menu.restrictUntilTimeInfo }))
        PGMenuRegistry.register(toggle("extras.restrictionReasonCode", section: section, order: 600, setting: PGExtrasSettings.restrictionReasonCode, title: { PGStrings.Extras.Menu.restrictionReasonCode }, subtitle: { PGStrings.Extras.Menu.restrictionReasonCodeInfo }))
        PGMenuRegistry.register(toggle("extras.discussionButton", section: section, order: 700, setting: PGExtrasSettings.discussionButton, title: { PGStrings.Extras.Menu.discussionButton }, subtitle: { PGStrings.Extras.Menu.discussionButtonInfo }))
    }

    // MARK: Оформление

    private static func registerAppearance() {
        let chatList = PGExtrasMenu.chatListMenuSection
        PGMenuRegistry.register(toggle("extras.archiveInChatMenu", section: chatList, order: 100, setting: PGExtrasSettings.archiveInChatMenu, title: { PGStrings.Extras.Menu.archiveInChatMenu }, subtitle: { PGStrings.Extras.Menu.archiveInChatMenuInfo }))
        PGMenuRegistry.register(toggle("extras.hidePremiumOffers", section: chatList, order: 200, setting: PGExtrasSettings.hidePremiumOffers, title: { PGStrings.Extras.Menu.hidePremiumOffers }, subtitle: { PGStrings.Extras.Menu.hidePremiumOffersInfo }))

        PGMenuRegistry.register(toggle("extras.localPremium", section: PGExtrasMenu.premiumSection, order: 100, setting: PGExtrasSettings.localPremium, title: { PGStrings.Extras.Menu.localPremium }, subtitle: { PGStrings.Extras.Menu.localPremiumInfo }))

        // «Панели» › tab bar (W2-5's section).

        PGMenuRegistry.register(toggle("extras.extraLanguages", section: PGExtrasMenu.languageSection, order: 100, setting: PGExtrasSettings.extraLanguages, title: { PGStrings.Extras.Menu.extraLanguages }, subtitle: { PGStrings.Extras.Menu.extraLanguagesInfo }))
    }

    // MARK: Медиа › Загрузки и качество

    private static func registerMedia() {
        PGMenuRegistry.register(toggle("extras.youTubePictureInPicture", section: PGExtrasMenu.videoSection, order: 100, setting: PGExtrasSettings.youTubePictureInPicture, title: { PGStrings.Extras.Menu.youTubePictureInPicture }, subtitle: { PGStrings.Extras.Menu.youTubePictureInPictureInfo }))
        PGMenuRegistry.register(toggle("extras.extraCacheOptions", section: PGExtrasMenu.cacheSection, order: 100, setting: PGExtrasSettings.extraCacheOptions, title: { PGStrings.Extras.Menu.extraCacheOptions }, subtitle: { PGStrings.Extras.Menu.extraCacheOptionsInfo }))
    }

    // MARK: Безопасность

    private static func registerSecurity() {
        PGMenuRegistry.register(toggle("extras.autolockFiveSeconds", section: PGExtrasMenu.passcodeOptionsSection, order: 9000, setting: PGExtrasSettings.autolockFiveSeconds, title: { PGStrings.Extras.Menu.autolockFiveSeconds }, subtitle: { PGStrings.Extras.Menu.autolockFiveSecondsInfo }))
        let sessions = PGExtrasMenu.sessionsSection
        PGMenuRegistry.register(toggle("extras.sessionDetails", section: sessions, order: 100, setting: PGExtrasSettings.sessionDetails, title: { PGStrings.Extras.Menu.sessionDetails }, subtitle: { PGStrings.Extras.Menu.sessionDetailsInfo }))
        PGMenuRegistry.register(toggle("extras.qrLoginAlways", section: sessions, order: 200, setting: PGExtrasSettings.qrLoginAlways, title: { PGStrings.Extras.Menu.qrLoginAlways }, subtitle: { PGStrings.Extras.Menu.qrLoginAlwaysInfo }))
        PGMenuRegistry.register(toggle("extras.logoutReason", section: sessions, order: 300, setting: PGExtrasSettings.logoutReason, title: { PGStrings.Extras.Menu.logoutReason }, subtitle: { PGStrings.Extras.Menu.logoutReasonInfo }))
        // «Аккаунты» (W3-4's tab), after its own rows.
        PGMenuRegistry.register(toggle("extras.addAccountRow", section: PGMenuSectionID.main(of: PGMenuTabID.securityAccounts), order: 9000, setting: PGExtrasSettings.addAccountRow, title: { PGStrings.Extras.Menu.addAccountRow }, subtitle: { PGStrings.Extras.Menu.addAccountRowInfo }))
        // The row is built with the Settings tab, which Telegram rebuilds only when its own data
        // changes: the switch rebuilds it at once.
        PGExtrasMenu.addAccountRowDisposable = (PGExtrasSettings.addAccountRow.signal
        |> deliverOnMainQueue).start(next: { _ in
            PGSettingsTabHooks.invalidate()
        })
    }

    private static var addAccountRowDisposable: Disposable?

    private static func toggle(_ id: String, section: PGMenuSectionID, order: Int, setting: PGSetting<Bool>, title: @escaping () -> String, subtitle: (() -> String)? = nil) -> PGMenuRow {
        return PGMenuRow(id: id, section: section, order: order, title: title, subtitle: subtitle, kind: .toggle(.global(setting)))
    }
}
