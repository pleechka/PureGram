import Foundation
import PGCore

// The fixed part of the menu (PLAN §2, FOUNDATION_SPEC §5.1): six categories, every tab with its
// «кнопка с подписью», and the sections features register their rows into. Each tab gets two
// sections: `<tab>.preview` (order 100) and `<tab>.main` (order 200); features add more as needed.

extension PGMenuCategory {
    public var title: String {
        switch self {
        case .privacy:
            return PGStrings.Menu.Category.privacy
        case .messages:
            return PGStrings.Menu.Category.messages
        case .media:
            return PGStrings.Menu.Category.media
        case .appearance:
            return PGStrings.Menu.Category.appearance
        case .security:
            return PGStrings.Menu.Category.security
        case .more:
            return PGStrings.Menu.Category.more
        }
    }

    public var subtitle: String {
        switch self {
        case .privacy:
            return PGStrings.Menu.Category.privacyInfo
        case .messages:
            return PGStrings.Menu.Category.messagesInfo
        case .media:
            return PGStrings.Menu.Category.mediaInfo
        case .appearance:
            return PGStrings.Menu.Category.appearanceInfo
        case .security:
            return PGStrings.Menu.Category.securityInfo
        case .more:
            return PGStrings.Menu.Category.moreInfo
        }
    }

    public var icon: PGMenuIcon {
        switch self {
        case .privacy:
            return .bundle("Chat/Context Menu/EyeLocked")
        case .messages:
            return .bundle("Chat/Context Menu/Message")
        case .media:
            return .bundle("Chat/Context Menu/Image")
        case .appearance:
            return .bundle("Chat/Context Menu/Customize")
        case .security:
            return .bundle("Chat/Context Menu/Lock")
        case .more:
            return .bundle("Chat/Context Menu/More")
        }
    }
}

extension PGMenuTabID {
    // Privacy
    public static let privacyGhostExceptions = PGMenuTabID("privacy.ghostExceptions")
    public static let privacySendDelay = PGMenuTabID("privacy.sendDelay")
    public static let privacySpoofing = PGMenuTabID("privacy.spoofing")
    public static let privacyAnonymousMode = PGMenuTabID("privacy.anonymousMode")
    // Messages
    public static let messagesAntiDelete = PGMenuTabID("messages.antiDelete")
    public static let messagesRestrictions = PGMenuTabID("messages.restrictions")
    public static let messagesSending = PGMenuTabID("messages.sending")
    public static let messagesTranslation = PGMenuTabID("messages.translation")
    public static let messagesMenuGestures = PGMenuTabID("messages.menuGestures")
    public static let messagesExport = PGMenuTabID("messages.export")
    // Media and calls
    public static let mediaVoice = PGMenuTabID("media.voice")
    public static let mediaCameraVideoMessages = PGMenuTabID("media.cameraVideoMessages")
    public static let mediaCalls = PGMenuTabID("media.calls")
    public static let mediaDownloads = PGMenuTabID("media.downloads")
    // Appearance
    public static let appearanceMessages = PGMenuTabID("appearance.messages")
    public static let appearanceChatList = PGMenuTabID("appearance.chatList")
    public static let appearancePanels = PGMenuTabID("appearance.panels")
    public static let appearanceThemeBackground = PGMenuTabID("appearance.themeBackground")
    public static let appearanceIcons = PGMenuTabID("appearance.icons")
    public static let appearanceProfileSettings = PGMenuTabID("appearance.profileSettings")
    // Security
    public static let securityChatProtection = PGMenuTabID("security.chatProtection")
    public static let securityPasscode = PGMenuTabID("security.passcode")
    public static let securityAccounts = PGMenuTabID("security.accounts")
    // More
    public static let moreVpn = PGMenuTabID("more.vpn")
    public static let moreFakeGifts = PGMenuTabID("more.fakeGifts")
    public static let morePureGramSettings = PGMenuTabID("more.puregramSettings")
    public static let moreAbout = PGMenuTabID("more.about")
}

extension PGMenuSectionID {
    // Category screens
    public static let privacyPreview = PGMenuSectionID("privacy.preview")
    public static let privacyGhostMode = PGMenuSectionID("privacy.ghostMode")
    public static let privacyTabs = PGMenuSectionID("privacy.tabs")
    public static let privacyTraces = PGMenuSectionID("privacy.traces")
    public static let messagesPreview = PGMenuSectionID("messages.preview")
    public static let messagesTabs = PGMenuSectionID("messages.tabs")
    public static let messagesChats = PGMenuSectionID("messages.chats")
    public static let mediaTabs = PGMenuSectionID("media.tabs")
    public static let appearanceTabs = PGMenuSectionID("appearance.tabs")
    public static let securityTabs = PGMenuSectionID("security.tabs")
    public static let moreTabs = PGMenuSectionID("more.tabs")
    // «Настройки PureGram» and «О приложении»
    public static let puregramSettingsLanguage = PGMenuSectionID("more.puregramSettings.language")
    public static let puregramSettingsData = PGMenuSectionID("more.puregramSettings.data")
    public static let aboutInfo = PGMenuSectionID("more.about.info")
    public static let aboutLinks = PGMenuSectionID("more.about.links")
    public static let aboutLicense = PGMenuSectionID("more.about.license")

    /// `<tab>.preview`, order 100 on the tab screen.
    public static func preview(of tab: PGMenuTabID) -> PGMenuSectionID {
        return PGMenuSectionID(tab.rawValue + ".preview")
    }

    /// `<tab>.main`, order 200 on the tab screen.
    public static func main(of tab: PGMenuTabID) -> PGMenuSectionID {
        return PGMenuSectionID(tab.rawValue + ".main")
    }
}

private struct PGSkeletonTab {
    let id: PGMenuTabID
    let section: PGMenuSectionID
    let order: Int
    let title: () -> String
    let info: () -> String
    let icon: PGMenuIcon
    let emoji: String
}

private func pgSkeletonTabs() -> [PGSkeletonTab] {
    return [
        PGSkeletonTab(id: .privacyGhostExceptions, section: .privacyTabs, order: 100, title: { PGStrings.Menu.Tab.Privacy.ghostExceptions }, info: { PGStrings.Menu.Tab.Privacy.ghostExceptionsInfo }, icon: .bundle("Chat/Context Menu/Eye"), emoji: "👥"),
        PGSkeletonTab(id: .privacySendDelay, section: .privacyTabs, order: 200, title: { PGStrings.Menu.Tab.Privacy.sendDelay }, info: { PGStrings.Menu.Tab.Privacy.sendDelayInfo }, icon: .bundle("Chat/Context Menu/Schedule"), emoji: "⏳"),
        PGSkeletonTab(id: .privacySpoofing, section: .privacyTabs, order: 300, title: { PGStrings.Menu.Tab.Privacy.spoofing }, info: { PGStrings.Menu.Tab.Privacy.spoofingInfo }, icon: .bundle("Chat/Context Menu/Replace"), emoji: "🎭"),
        PGSkeletonTab(id: .privacyAnonymousMode, section: .privacyTabs, order: 400, title: { PGStrings.Menu.Tab.Privacy.anonymousMode }, info: { PGStrings.Menu.Tab.Privacy.anonymousModeInfo }, icon: .bundle("Chat/Context Menu/EyeLocked"), emoji: "🕶"),

        PGSkeletonTab(id: .messagesAntiDelete, section: .messagesTabs, order: 100, title: { PGStrings.Menu.Tab.Messages.antiDelete }, info: { PGStrings.Menu.Tab.Messages.antiDeleteInfo }, icon: .bundle("Chat/Context Menu/Delete"), emoji: "🗑"),
        PGSkeletonTab(id: .messagesRestrictions, section: .messagesTabs, order: 200, title: { PGStrings.Menu.Tab.Messages.restrictions }, info: { PGStrings.Menu.Tab.Messages.restrictionsInfo }, icon: .bundle("Chat/Context Menu/Copy"), emoji: "🔓"),
        PGSkeletonTab(id: .messagesSending, section: .messagesTabs, order: 300, title: { PGStrings.Menu.Tab.Messages.sending }, info: { PGStrings.Menu.Tab.Messages.sendingInfo }, icon: .bundle("Chat/Context Menu/FormatText"), emoji: "✉️"),
        PGSkeletonTab(id: .messagesTranslation, section: .messagesTabs, order: 400, title: { PGStrings.Menu.Tab.Messages.translation }, info: { PGStrings.Menu.Tab.Messages.translationInfo }, icon: .bundle("Chat/Context Menu/Translate"), emoji: "🌐"),
        PGSkeletonTab(id: .messagesMenuGestures, section: .messagesTabs, order: 500, title: { PGStrings.Menu.Tab.Messages.menuGestures }, info: { PGStrings.Menu.Tab.Messages.menuGesturesInfo }, icon: .bundle("Chat/Context Menu/List"), emoji: "👆"),
        PGSkeletonTab(id: .messagesExport, section: .messagesTabs, order: 600, title: { PGStrings.Menu.Tab.Messages.export }, info: { PGStrings.Menu.Tab.Messages.exportInfo }, icon: .bundle("Chat/Context Menu/Share"), emoji: "📦"),

        PGSkeletonTab(id: .mediaVoice, section: .mediaTabs, order: 100, title: { PGStrings.Menu.Tab.Media.voice }, info: { PGStrings.Menu.Tab.Media.voiceInfo }, icon: .bundle("Chat/Context Menu/VoiceChat"), emoji: "🎙"),
        PGSkeletonTab(id: .mediaCameraVideoMessages, section: .mediaTabs, order: 200, title: { PGStrings.Menu.Tab.Media.cameraVideoMessages }, info: { PGStrings.Menu.Tab.Media.cameraVideoMessagesInfo }, icon: .bundle("Chat/Context Menu/Camera"), emoji: "📹"),
        PGSkeletonTab(id: .mediaCalls, section: .mediaTabs, order: 300, title: { PGStrings.Menu.Tab.Media.calls }, info: { PGStrings.Menu.Tab.Media.callsInfo }, icon: .bundle("Chat/Context Menu/PhoneCall"), emoji: "📞"),
        PGSkeletonTab(id: .mediaDownloads, section: .mediaTabs, order: 400, title: { PGStrings.Menu.Tab.Media.downloads }, info: { PGStrings.Menu.Tab.Media.downloadsInfo }, icon: .bundle("Chat/Context Menu/Download"), emoji: "⚡️"),

        PGSkeletonTab(id: .appearanceMessages, section: .appearanceTabs, order: 100, title: { PGStrings.Menu.Tab.Appearance.messages }, info: { PGStrings.Menu.Tab.Appearance.messagesInfo }, icon: .bundle("Chat/Context Menu/MessageBubble"), emoji: "💬"),
        PGSkeletonTab(id: .appearanceChatList, section: .appearanceTabs, order: 200, title: { PGStrings.Menu.Tab.Appearance.chatList }, info: { PGStrings.Menu.Tab.Appearance.chatListInfo }, icon: .bundle("Chat/Context Menu/Chats"), emoji: "📋"),
        PGSkeletonTab(id: .appearancePanels, section: .appearanceTabs, order: 300, title: { PGStrings.Menu.Tab.Appearance.panels }, info: { PGStrings.Menu.Tab.Appearance.panelsInfo }, icon: .bundle("Chat/Context Menu/AlignBottom"), emoji: "🧩"),
        PGSkeletonTab(id: .appearanceThemeBackground, section: .appearanceTabs, order: 400, title: { PGStrings.Menu.Tab.Appearance.themeBackground }, info: { PGStrings.Menu.Tab.Appearance.themeBackgroundInfo }, icon: .bundle("Chat/Context Menu/ApplyTheme"), emoji: "🎨"),
        PGSkeletonTab(id: .appearanceIcons, section: .appearanceTabs, order: 500, title: { PGStrings.Menu.Tab.Appearance.icons }, info: { PGStrings.Menu.Tab.Appearance.iconsInfo }, icon: .bundle("Chat/Context Menu/Apps"), emoji: "🖼"),
        PGSkeletonTab(id: .appearanceProfileSettings, section: .appearanceTabs, order: 600, title: { PGStrings.Menu.Tab.Appearance.profileSettings }, info: { PGStrings.Menu.Tab.Appearance.profileSettingsInfo }, icon: .bundle("Chat/Context Menu/User"), emoji: "🪪"),

        PGSkeletonTab(id: .securityChatProtection, section: .securityTabs, order: 100, title: { PGStrings.Menu.Tab.Security.chatProtection }, info: { PGStrings.Menu.Tab.Security.chatProtectionInfo }, icon: .bundle("Chat/Context Menu/Lock"), emoji: "🔐"),
        PGSkeletonTab(id: .securityPasscode, section: .securityTabs, order: 300, title: { PGStrings.Menu.Tab.Security.passcode }, info: { PGStrings.Menu.Tab.Security.passcodeInfo }, icon: .bundle("Chat/Context Menu/FaceId"), emoji: "🔢"),
        PGSkeletonTab(id: .securityAccounts, section: .securityTabs, order: 400, title: { PGStrings.Menu.Tab.Security.accounts }, info: { PGStrings.Menu.Tab.Security.accountsInfo }, icon: .bundle("Chat/Context Menu/AddUser"), emoji: "👤"),

        PGSkeletonTab(id: .moreVpn, section: .moreTabs, order: 100, title: { PGStrings.Menu.Tab.More.vpn }, info: { PGStrings.Menu.Tab.More.vpnInfo }, icon: .bundle("Chat/Context Menu/Globe"), emoji: "🛡"),
        PGSkeletonTab(id: .moreFakeGifts, section: .moreTabs, order: 300, title: { PGStrings.Menu.Tab.More.fakeGifts }, info: { PGStrings.Menu.Tab.More.fakeGiftsInfo }, icon: .bundle("Chat/Context Menu/Gift"), emoji: "🎁"),
        PGSkeletonTab(id: .morePureGramSettings, section: .moreTabs, order: 400, title: { PGStrings.Menu.Tab.More.puregramSettings }, info: { PGStrings.Menu.Tab.More.puregramSettingsInfo }, icon: .bundle("Chat/Context Menu/Settings"), emoji: "⚙️"),
        PGSkeletonTab(id: .moreAbout, section: .moreTabs, order: 500, title: { PGStrings.Menu.Tab.More.about }, info: { PGStrings.Menu.Tab.More.aboutInfo }, icon: .bundle("Chat/Context Menu/Info"), emoji: "ℹ️")
    ]
}

func pgRegisterMenuSkeleton() {
    // Category screens.
    PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: .privacyPreview, screen: .category(.privacy), order: 100))
    PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: .privacyGhostMode, screen: .category(.privacy), order: 200, header: { PGStrings.Menu.Section.Privacy.ghostMode }))
    PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: .privacyTabs, screen: .category(.privacy), order: 300))
    PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: .privacyTraces, screen: .category(.privacy), order: 400, header: { PGStrings.Menu.Section.Privacy.traces }))

    PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: .messagesPreview, screen: .category(.messages), order: 100))
    PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: .messagesTabs, screen: .category(.messages), order: 200))
    PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: .messagesChats, screen: .category(.messages), order: 300, header: { PGStrings.Menu.Section.Messages.chats }))

    PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: .mediaTabs, screen: .category(.media), order: 100))
    PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: .appearanceTabs, screen: .category(.appearance), order: 100))
    PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: .securityTabs, screen: .category(.security), order: 100))
    PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: .moreTabs, screen: .category(.more), order: 100))

    // Tabs, their links and their default sections.
    for tab in pgSkeletonTabs() {
        let emoji = tab.emoji
        let info = tab.info
        PGMenuRegistry.register(
            tab: PGMenuTabDescriptor(
                id: tab.id,
                parent: PGMenuStorage.shared.sectionsById[tab.section]?.screen ?? .root,
                title: tab.title,
                topView: PGMenuTopView(content: .emoji(emoji), text: info),
                searchKeywords: { [info()] }
            ),
            linkIn: tab.section,
            order: tab.order,
            subtitle: info,
            icon: tab.icon
        )
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: .preview(of: tab.id), screen: .tab(tab.id), order: 100))
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: .main(of: tab.id), screen: .tab(tab.id), order: 200))
    }

    // «Настройки PureGram» and «О приложении» carry W1-3's own rows (see PGSettingsDataScreens.swift).
    PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: .puregramSettingsLanguage, screen: .tab(.morePureGramSettings), order: 300, header: { PGStrings.Menu.Settings.languageHeader }, footer: { _ in PGStrings.Menu.Settings.languageFooter }))
    PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: .puregramSettingsData, screen: .tab(.morePureGramSettings), order: 400, header: { PGStrings.Menu.Settings.dataHeader }, footer: { _ in PGStrings.Menu.Settings.dataFooter }))
    PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: .aboutInfo, screen: .tab(.moreAbout), order: 300))
    PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: .aboutLinks, screen: .tab(.moreAbout), order: 400, header: { PGStrings.Menu.Root.links }))
    PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: .aboutLicense, screen: .tab(.moreAbout), order: 500, header: { PGStrings.Menu.About.licenseHeader }, footer: { _ in PGStrings.Menu.About.licenseFooter }))
}
