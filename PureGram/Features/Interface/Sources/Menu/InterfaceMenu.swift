import Foundation
import UIKit
import Display
import TelegramPresentationData
import AccountContext
import SettingsUI
import PGCore
import PGSettingsUI
import PGFeaturesShared

/// The zone's part of the menu: «Оформление › Список чатов / Панели / Иконки» and the Settings
/// half of «Профиль и Настройки». Every setting has one row; every row applies at once except the
/// app icon (iOS asks itself) — nothing here restarts the app.
enum InterfaceMenu {
    private static let chatListStories = PGMenuSectionID("appearance.chatList.stories")
    private static let chatListPreviews = PGMenuSectionID("appearance.chatList.previews")
    private static let chatListAvatars = PGMenuSectionID("appearance.chatList.avatars")
    private static let chatListFolders = PGMenuSectionID("appearance.chatList.folders")
    private static let folderIconsTab = PGMenuTabID("appearance.chatList.folderIcons")
    private static let panelsTabBarPreview = PGMenuSectionID("appearance.panels.tabBarPreview")
    private static let panelsTabBar = PGMenuSectionID("appearance.panels.tabBar")
    private static let panelsInput = PGMenuSectionID("appearance.panels.input")
    private static let panelsInputPreview = PGMenuSectionID("appearance.panels.inputPreview")
    private static let panelsTyping = PGMenuSectionID("appearance.panels.typing")
    private static let panelsButtons = PGMenuSectionID("appearance.panels.buttons")
    private static let panelsReactions = PGMenuSectionID("appearance.panels.reactions")
    private static let iconsBadge = PGMenuSectionID("appearance.icons.badge")
    private static let settingsTab = PGMenuSectionID("appearance.profileSettings.settingsTab")

    static func register() {
        InterfaceMenu.registerChatList()
        InterfaceMenu.registerPanels()
        InterfaceMenu.registerIcons()
        InterfaceMenu.registerSettingsTab()
    }

    private static func percent(_ value: Double) -> String {
        return PGStrings.Interface.Menu.percent(value: "\(Int(value.rounded()))")
    }

    private static func points(_ value: Double) -> String {
        return PGStrings.Interface.Menu.points(value: "\(Int(value.rounded()))")
    }

    private static func options(_ values: [String], title: @escaping (String) -> String) -> [PGMenuChoiceOption] {
        return values.map { value in
            return PGMenuChoiceOption(value: value, title: { title(value) })
        }
    }

    // MARK: Список чатов

    private static func registerChatList() {
        let tab = PGMenuTabID.appearanceChatList
        let main = PGMenuSectionID.main(of: tab)

        PGMenuRegistry.register(PGMenuRow(
            id: "interface.chatList.preview",
            section: .preview(of: tab),
            order: 100,
            title: { "" },
            kind: .preview(.miniChatList(PGMiniChatListConfiguration(scope: "interface.chatList", height: 228.0, rows: { _ in
                return PGPreviewChatListRow.samples()
            })))
        ))
        // Hidden previews show in the mini list the way they do in the real one.
        PGPreviewModifiers.registerChatListModifier(id: "interface.hidePreview", order: 100, { rows, context in
            guard context.previewScope == "interface.chatList", InterfaceSettings.hidePreview.value, InterfaceSettings.hidePreviewScope.value == "all" else {
                return
            }
            for index in rows.indices {
                rows[index].text = ""
                rows[index].authorName = nil
            }
        })

        let toggles: [(String, Int, () -> String, (() -> String)?, PGSetting<Bool>, () -> [String])] = [
            ("interface.chatList.compact", 200, { PGStrings.Interface.Menu.compactList }, { PGStrings.Interface.Menu.compactListInfo }, InterfaceSettings.compactList, { [] }),
            ("interface.chatList.senderAvatars", 600, { PGStrings.Interface.Menu.senderAvatars }, { PGStrings.Interface.Menu.senderAvatarsInfo }, InterfaceSettings.senderAvatars, { [] }),
            ("interface.chatList.hideEmojiStatus", 700, { PGStrings.Interface.Menu.hideEmojiStatus }, nil, InterfaceSettings.hideEmojiStatus, { [] }),
            ("interface.chatList.hideSearchField", 800, { PGStrings.Interface.Menu.hideSearchField }, { PGStrings.Interface.Menu.hideSearchFieldInfo }, InterfaceSettings.hideSearchField, { [] }),
            ("interface.chatList.searchById", 900, { PGStrings.Interface.Menu.searchById }, { PGStrings.Interface.Menu.searchByIdInfo }, InterfaceSettings.searchById, { [] }),
            ("interface.chatList.hideConnectionText", 1000, { PGStrings.Interface.Menu.hideConnectionText }, { PGStrings.Interface.Menu.hideConnectionTextInfo }, InterfaceSettings.hideConnectionText, { [] }),
            ("interface.chatList.hideProxySponsor", 1200, { PGStrings.Interface.Menu.hideProxySponsor }, { PGStrings.Interface.Menu.hideProxySponsorInfo }, InterfaceSettings.hideProxySponsor, { [] })
        ]
        for (id, order, title, subtitle, setting, keywords) in toggles {
            PGMenuRegistry.register(PGMenuRow(id: id, section: main, order: order, title: title, subtitle: subtitle, kind: .toggle(.global(setting)), searchKeywords: keywords))
        }
        PGMenuRegistry.register(PGMenuRow(id: "interface.chatList.previewLines", section: main, order: 300, title: { PGStrings.Interface.Menu.previewLines }, kind: .discreteChoice(.global(InterfaceSettings.previewLines), options: InterfaceMenu.options(["1", "2", "3"], title: { PGStrings.Interface.Menu.number(value: $0) }))))
        PGMenuRegistry.register(PGMenuRow(id: "interface.chatList.rowScale", section: main, order: 400, title: { PGStrings.Interface.Menu.rowScale }, kind: .choice(.global(InterfaceSettings.rowScale), options: InterfaceMenu.options(PGChatListFeature.rowScaleOptions, title: { InterfaceMenu.percent(Double($0) ?? 100.0) }))))
        PGMenuRegistry.register(PGMenuRow(id: "interface.chatList.avatarScale", section: main, order: 500, title: { PGStrings.Interface.Menu.avatarScale }, kind: .choice(.global(InterfaceSettings.avatarScale), options: InterfaceMenu.options(PGChatListFeature.avatarScaleOptions, title: { InterfaceMenu.percent(Double($0) ?? 100.0) }))))
        PGMenuRegistry.register(PGMenuRow(id: "interface.chatList.swipeActions", section: main, order: 1100, title: { PGStrings.Interface.Menu.swipeActions }, kind: .choice(.global(InterfaceSettings.swipeActions), options: [
            PGMenuChoiceOption(value: "all", title: { PGStrings.Interface.Menu.swipeAll }),
            PGMenuChoiceOption(value: "noDelete", title: { PGStrings.Interface.Menu.swipeNoDelete }),
            PGMenuChoiceOption(value: "none", title: { PGStrings.Interface.Menu.swipeNone })
        ])))

        // Stories
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: InterfaceMenu.chatListStories, screen: .tab(tab), order: 300, header: { PGStrings.Interface.Menu.storiesHeader }))
        PGMenuRegistry.register(PGMenuRow(id: "interface.chatList.hideStories", section: InterfaceMenu.chatListStories, order: 100, title: { PGStrings.Interface.Menu.hideStories }, kind: .toggle(.global(InterfaceSettings.hideStories))))
        PGMenuRegistry.register(PGMenuRow(id: "interface.chatList.hideStoryRings", section: InterfaceMenu.chatListStories, order: 200, title: { PGStrings.Interface.Menu.hideStoryRings }, kind: .toggle(.global(InterfaceSettings.hideStoryRings))))
        PGMenuRegistry.register(PGMenuRow(id: "interface.chatList.disableStoryCameraSwipe", section: InterfaceMenu.chatListStories, order: 300, title: { PGStrings.Interface.Menu.disableStoryCameraSwipe }, subtitle: { PGStrings.Interface.Menu.disableStoryCameraSwipeInfo }, kind: .toggle(.global(InterfaceSettings.disableStoryCameraSwipe))))
        let ringColors: [(String, () -> String)] = [
            ("", { PGStrings.Interface.Menu.colorTheme }),
            ("3390EC", { PGStrings.Interface.Menu.colorBlue }),
            ("34C759", { PGStrings.Interface.Menu.colorGreen }),
            ("FF9500", { PGStrings.Interface.Menu.colorOrange }),
            ("FF2D55", { PGStrings.Interface.Menu.colorPink }),
            ("AF52DE", { PGStrings.Interface.Menu.colorPurple }),
            ("FFFFFF", { PGStrings.Interface.Menu.colorWhite }),
            ("8E8E93", { PGStrings.Interface.Menu.colorGray })
        ]
        PGMenuRegistry.register(PGMenuRow(id: "interface.avatars.storyRingColor", section: InterfaceMenu.chatListStories, order: 400, title: { PGStrings.Interface.Menu.storyRingColor }, kind: .choice(.global(InterfaceSettings.storyRingColor), options: ringColors.map { PGMenuChoiceOption(value: $0.0, title: $0.1) }), isVisible: { _ in !InterfaceSettings.hideStoryRings.value }))

        // Message previews
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: InterfaceMenu.chatListPreviews, screen: .tab(tab), order: 400, header: { PGStrings.Interface.Menu.previewsHeader }))
        PGMenuRegistry.register(PGMenuRow(id: "interface.chatList.hidePreview", section: InterfaceMenu.chatListPreviews, order: 100, title: { PGStrings.Interface.Menu.hidePreview }, subtitle: { PGStrings.Interface.Menu.hidePreviewInfo }, kind: .toggle(.global(InterfaceSettings.hidePreview))))
        PGMenuRegistry.register(PGMenuRow(id: "interface.chatList.hidePreviewScope", section: InterfaceMenu.chatListPreviews, order: 200, title: { PGStrings.Interface.Menu.hidePreviewScope }, kind: .choice(.global(InterfaceSettings.hidePreviewScope), options: [
            PGMenuChoiceOption(value: "all", title: { PGStrings.Interface.Menu.scopeAll }),
            PGMenuChoiceOption(value: "selected", title: { PGStrings.Interface.Menu.scopeSelected })
        ]), isVisible: { _ in InterfaceSettings.hidePreview.value }))
        PGMenuRegistry.register(PGMenuRow(id: "interface.chatList.hidePreviewPeers", section: InterfaceMenu.chatListPreviews, order: 300, title: { PGStrings.Interface.ChatList.hiddenPreviewChats }, kind: .action({ menu in
            menu.push(PGHiddenPreviewScreens.makeScreen(context: menu.context))
        }), isVisible: { _ in InterfaceSettings.hidePreview.value && InterfaceSettings.hidePreviewScope.value == "selected" }, label: { menu in
            let count = InterfaceSettings.hidePreviewPeers.value(for: menu.accountID).count
            return count == 0 ? nil : "\(count)"
        }))

        // Avatars
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: InterfaceMenu.chatListAvatars, screen: .tab(tab), order: 500, header: { PGStrings.Interface.Menu.avatarsHeader }, footer: { _ in PGStrings.Interface.Menu.avatarsFooter }))
        // One row since 2026-10-27: the circle is the first stop, the square the last.
        PGMenuRegistry.register(PGMenuRow(id: "interface.avatars.corners", section: InterfaceMenu.chatListAvatars, order: 100, title: { PGStrings.Interface.Menu.squareness }, kind: .discreteChoice(.global(InterfaceSettings.avatarCorners), options: [
            PGMenuChoiceOption(value: PGAvatarCorners.round, title: { PGStrings.Interface.Menu.squarenessNone }),
            PGMenuChoiceOption(value: "25", title: { PGStrings.Interface.Menu.squarenessSlight }),
            PGMenuChoiceOption(value: "50", title: { PGStrings.Interface.Menu.squarenessMedium }),
            PGMenuChoiceOption(value: "75", title: { PGStrings.Interface.Menu.squarenessStrong }),
            PGMenuChoiceOption(value: "100", title: { PGStrings.Interface.Menu.squarenessFull })
        ]), searchKeywords: { [PGStrings.Interface.Menu.squarenessKeywords] }))
        // Forums are drawn as circles with any corner setting, so the switch is always shown.
        PGMenuRegistry.register(PGMenuRow(id: "interface.avatars.roundInForums", section: InterfaceMenu.chatListAvatars, order: 200, title: { PGStrings.Interface.Menu.roundInForums }, kind: .toggle(.global(InterfaceSettings.roundAvatarsInForums))))

        // Folders
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: InterfaceMenu.chatListFolders, screen: .tab(tab), order: 600, header: { PGStrings.Interface.Menu.foldersHeader }))
        PGMenuRegistry.register(PGMenuRow(id: "interface.folders.hideAllChats", section: InterfaceMenu.chatListFolders, order: 100, title: { PGStrings.Interface.Menu.hideAllChats }, subtitle: { PGStrings.Interface.Menu.hideAllChatsInfo }, kind: .toggle(.global(InterfaceSettings.hideAllChats))))
        PGMenuRegistry.register(PGMenuRow(id: "interface.folders.allChatsTitle", section: InterfaceMenu.chatListFolders, order: 200, title: { PGStrings.Interface.Menu.allChatsTitle }, kind: .choice(.global(InterfaceSettings.allChatsTitle), options: [
            PGMenuChoiceOption(value: "default", title: { PGStrings.Interface.Menu.allChatsTitleDefault }),
            PGMenuChoiceOption(value: "long", title: { PGStrings.Interface.Menu.allChatsTitleLong })
        ]), isVisible: { _ in !InterfaceSettings.hideAllChats.value }))
        PGMenuRegistry.register(PGMenuRow(id: "interface.folders.compactTabs", section: InterfaceMenu.chatListFolders, order: 300, title: { PGStrings.Interface.Menu.compactFolderTabs }, kind: .toggle(.global(InterfaceSettings.compactFolderTabs))))
        PGMenuRegistry.register(tab: PGMenuTabDescriptor(id: InterfaceMenu.folderIconsTab, parent: .tab(tab), title: { PGStrings.Interface.FolderIcons.title }, makeScreen: { context in
            return PGFolderIconScreens.makeScreen(context: context.context)
        }))
        PGMenuRegistry.register(PGMenuRow(id: "interface.folders.icons", section: InterfaceMenu.chatListFolders, order: 350, title: { PGStrings.Interface.FolderIcons.title }, subtitle: { PGStrings.Interface.FolderIcons.info }, kind: .tab(InterfaceMenu.folderIconsTab)))
        PGMenuRegistry.register(PGMenuRow(id: "interface.folders.atBottom", section: InterfaceMenu.chatListFolders, order: 400, title: { PGStrings.Interface.Menu.foldersAtBottom }, subtitle: { PGStrings.Interface.Menu.foldersAtBottomInfo }, kind: .toggle(.global(InterfaceSettings.foldersAtBottom))))
        PGMenuRegistry.register(PGMenuRow(id: "interface.folders.barHeightOffset", section: InterfaceMenu.chatListFolders, order: 500, title: { PGStrings.Interface.Menu.folderBarHeight }, kind: .slider(.global(InterfaceSettings.folderBarHeightOffset), range: 0.0 ... 24.0, step: 1.0, format: InterfaceMenu.points)))
        PGMenuRegistry.register(PGMenuRow(id: "interface.folders.rememberLast", section: InterfaceMenu.chatListFolders, order: 600, title: { PGStrings.Interface.Menu.rememberLastFolder }, subtitle: { PGStrings.Interface.Menu.rememberLastFolderInfo }, kind: .toggle(.global(InterfaceSettings.rememberLastFolder))))
    }

    // MARK: Панели

    private static func registerPanels() {
        let tab = PGMenuTabID.appearancePanels

        // Two previews, each under its section's header and over its rows (owner, builds 188–189): the
        // tab bar, the input field.
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: InterfaceMenu.panelsTabBarPreview, screen: .tab(tab), order: 240, header: { PGStrings.Interface.Menu.tabBarHeader }))
        PGMenuRegistry.register(PGMenuRow(id: "interface.panels.preview", section: InterfaceMenu.panelsTabBarPreview, order: 100, title: { "" }, kind: .preview(.custom(height: PGTabBarPreviewView.height, make: { _ in
            return PGTabBarPreviewView(frame: CGRect())
        }))))

        let main = InterfaceMenu.panelsTabBar
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: main, screen: .tab(tab), order: 250))
        PGMenuRegistry.register(PGMenuRow(id: "interface.tabBar.organizer", section: main, order: 100, title: { PGStrings.Interface.TabBar.organizerTitle }, subtitle: { PGStrings.Interface.Menu.tabOrganizerInfo }, kind: .action({ menu in
            menu.push(PGTabBarScreens.makeOrganizer(context: menu.context))
        }), searchKeywords: { [PGStrings.Interface.Menu.tabKeywords] }, label: { _ in
            let changed = !InterfaceSettings.tabOrder.isDefault || !InterfaceSettings.tabTitles.isDefault || !InterfaceSettings.hiddenTabs.isDefault
            return changed ? PGStrings.Interface.Menu.changedLabel : nil
        }))
        PGMenuRegistry.register(PGMenuRow(id: "interface.tabBar.hideTitles", section: main, order: 200, title: { PGStrings.Interface.Menu.hideTabTitles }, subtitle: { PGStrings.Interface.Menu.hideTabTitlesInfo }, kind: .toggle(.global(InterfaceSettings.hideTabTitles))))
        PGMenuRegistry.register(PGMenuRow(id: "interface.tabBar.wide", section: main, order: 300, title: { PGStrings.Interface.Menu.wideTabBar }, kind: .toggle(.global(InterfaceSettings.wideTabBar))))
        PGMenuRegistry.register(PGMenuRow(id: "interface.tabBar.search", section: main, order: 350, title: { PGStrings.Interface.Menu.tabBarSearch }, subtitle: { PGStrings.Interface.Menu.tabBarSearchInfo }, kind: .toggle(.global(InterfaceSettings.tabBarSearch)), searchKeywords: { [PGStrings.Interface.Menu.tabKeywords] }))
        PGMenuRegistry.register(PGMenuRow(id: "interface.tabBar.hide", section: main, order: 400, title: { PGStrings.Interface.Menu.hideTabBar }, subtitle: { PGStrings.Interface.Menu.hideTabBarInfo }, kind: .toggle(.global(InterfaceSettings.hideTabBar))))
        PGMenuRegistry.register(PGMenuRow(id: "interface.tabBar.heightOffset", section: main, order: 500, title: { PGStrings.Interface.Menu.tabBarHeight }, kind: .slider(.global(InterfaceSettings.tabBarHeightOffset), range: PGTabBarLayout.heightOffsetRange, step: 1.0, format: InterfaceMenu.points), isVisible: { _ in !InterfaceSettings.hideTabBar.value }))
        PGMenuRegistry.register(PGMenuRow(id: "interface.tabBar.bottomOffset", section: main, order: 600, title: { PGStrings.Interface.Menu.tabBarLift }, kind: .slider(.global(InterfaceSettings.tabBarBottomOffset), range: PGTabBarLayout.bottomOffsetRange, step: 1.0, format: InterfaceMenu.points), isVisible: { _ in !InterfaceSettings.hideTabBar.value }))

        // Input field
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: InterfaceMenu.panelsInputPreview, screen: .tab(tab), order: 290, header: { PGStrings.Interface.Menu.inputHeader }))
        PGMenuRegistry.register(PGMenuRow(id: "interface.panels.inputPreview", section: InterfaceMenu.panelsInputPreview, order: 100, title: { "" }, kind: .preview(.custom(height: PGInputBarPreviewView.height, make: { _ in
            return PGInputBarPreviewView(frame: CGRect())
        }))))
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: InterfaceMenu.panelsInput, screen: .tab(tab), order: 300))
        PGMenuRegistry.register(PGMenuRow(id: "interface.inputBar.editor", section: InterfaceMenu.panelsInput, order: 100, title: { PGStrings.Interface.Menu.inputEditor }, subtitle: { PGStrings.Interface.Menu.inputEditorInfo }, kind: .action({ menu in
            PGInputBarEditor.start(context: menu.context, navigationController: menu.navigationController)
        }), label: { _ in
            return InterfaceSettings.inputBarGeometry.isDefault ? nil : PGStrings.Interface.Menu.changedLabel
        }))
        PGMenuRegistry.register(PGMenuRow(id: "interface.inputBar.characterCounter", section: InterfaceMenu.panelsInput, order: 200, title: { PGStrings.Interface.Menu.characterCounter }, subtitle: { PGStrings.Interface.Menu.characterCounterInfo }, kind: .toggle(.global(InterfaceSettings.characterCounter))))
        PGMenuRegistry.register(PGMenuRow(id: "interface.inputBar.formattingToolbar", section: InterfaceMenu.panelsInput, order: 300, title: { PGStrings.Interface.Menu.formattingToolbar }, subtitle: { PGStrings.Interface.Menu.formattingToolbarInfo }, kind: .toggle(.global(InterfaceSettings.formattingToolbar))))
        PGMenuRegistry.register(PGMenuRow(id: "interface.inputBar.autoFormatting", section: InterfaceMenu.panelsInput, order: 400, title: { PGStrings.Interface.Menu.autoFormatting }, subtitle: { PGStrings.Interface.Menu.autoFormattingInfo }, kind: .toggle(.global(InterfaceSettings.autoFormatting))))
        PGMenuRegistry.register(PGMenuRow(id: "interface.inputBar.autoFormattingStyle", section: InterfaceMenu.panelsInput, order: 500, title: { PGStrings.Interface.Menu.autoFormattingStyle }, kind: .choice(.global(InterfaceSettings.autoFormattingStyle), options: InterfaceMenu.options(PGAutoFormatting.styles, title: PGAutoFormatting.title)), isVisible: { _ in InterfaceSettings.autoFormatting.value }))
        PGMenuRegistry.register(PGMenuRow(id: "interface.inputBar.emojiTabFirst", section: InterfaceMenu.panelsInput, order: 600, title: { PGStrings.Interface.Menu.emojiTabFirst }, kind: .toggle(.global(InterfaceSettings.emojiTabFirst))))
        PGMenuRegistry.register(PGMenuRow(id: "interface.inputBar.standardEmojiFirst", section: InterfaceMenu.panelsInput, order: 700, title: { PGStrings.Interface.Menu.standardEmojiFirst }, kind: .toggle(.global(InterfaceSettings.standardEmojiFirst))))

        // Typing animation
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: InterfaceMenu.panelsTyping, screen: .tab(tab), order: 400, header: { PGStrings.Interface.Menu.typingHeader }, footer: { _ in PGStrings.Interface.Menu.typingFooter }))
        PGMenuRegistry.register(PGMenuRow(id: "interface.typingAnimation.enabled", section: InterfaceMenu.panelsTyping, order: 100, title: { PGStrings.Interface.Menu.typingAnimation }, kind: .toggle(.global(InterfaceSettings.typingAnimation))))
        PGMenuRegistry.register(PGMenuRow(id: "interface.typingAnimation.preset", section: InterfaceMenu.panelsTyping, order: 200, title: { PGStrings.Interface.Menu.typingPreset }, kind: .choice(.global(InterfaceSettings.typingAnimationPreset), options: InterfaceMenu.options(PGTypingAnimationParameters.presets, title: InterfaceMenu.presetTitle)), isVisible: { _ in InterfaceSettings.typingAnimation.value }))
        let isCustom: (PGMenuContext) -> Bool = { _ in InterfaceSettings.typingAnimation.value && InterfaceSettings.typingAnimationPreset.value == "custom" }
        let sliders: [(String, Int, () -> String, PGSetting<Double>)] = [
            ("interface.typingAnimation.intensity", 300, { PGStrings.Interface.Menu.typingIntensity }, InterfaceSettings.typingAnimationIntensity),
            ("interface.typingAnimation.speed", 400, { PGStrings.Interface.Menu.typingSpeed }, InterfaceSettings.typingAnimationSpeed),
            ("interface.typingAnimation.scale", 500, { PGStrings.Interface.Menu.typingScale }, InterfaceSettings.typingAnimationScale),
            ("interface.typingAnimation.offset", 600, { PGStrings.Interface.Menu.typingOffset }, InterfaceSettings.typingAnimationOffset),
            ("interface.typingAnimation.glow", 700, { PGStrings.Interface.Menu.typingGlow }, InterfaceSettings.typingAnimationGlow)
        ]
        for (id, order, title, setting) in sliders {
            PGMenuRegistry.register(PGMenuRow(id: id, section: InterfaceMenu.panelsTyping, order: order, title: title, kind: .slider(.global(setting), range: 0.0 ... 100.0, step: 5.0, format: InterfaceMenu.percent), isVisible: isCustom))
        }

        // Quick buttons
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: InterfaceMenu.panelsButtons, screen: .tab(tab), order: 500, header: { PGStrings.Interface.Menu.buttonsHeader }, footer: { _ in PGStrings.Interface.Menu.buttonsFooter }))
        PGMenuRegistry.register(PGMenuRow(id: "interface.bindButtons.enabled", section: InterfaceMenu.panelsButtons, order: 100, title: { PGStrings.Interface.Menu.bindButtons }, kind: .toggle(.global(InterfaceSettings.bindButtons))))
        // The buttons on a full chat preview: dragged into place, width and height by sliders.
        PGMenuRegistry.register(PGMenuRow(id: "interface.bindButtons.layout", section: InterfaceMenu.panelsButtons, order: 150, title: { PGStrings.Interface.Binds.editorTitle }, kind: .action({ menu in
            menu.push(PGQuickButtonsEditorController(context: menu.context))
        }), isVisible: { _ in InterfaceSettings.bindButtons.value }, label: { _ in
            let size = PGQuickButtonsLayout.size()
            let defaultSide = CGFloat(PGQuickButtonsLayout.defaultSide)
            if size.width != defaultSide || size.height != defaultSide {
                return "\(Int(size.width))×\(Int(size.height))"
            }
            return InterfaceSettings.bindButtonsPositions.value.isEmpty ? nil : PGStrings.Interface.Binds.customLayout
        }))
        PGMenuRegistry.register(PGMenuRow(id: "interface.bindButtons.hidden", section: InterfaceMenu.panelsButtons, order: 200, title: { PGStrings.Interface.Binds.buttonsTitle }, kind: .action({ menu in
            menu.push(PGQuickButtonScreens.makeScreen(context: menu.context))
        }), isVisible: { _ in InterfaceSettings.bindButtons.value }, label: { _ in
            let all = PGQuickActions.all.map { $0.id }
            let hidden = Set(InterfaceSettings.bindButtonsHidden.value)
            return "\(all.filter { !hidden.contains($0) }.count)/\(all.count)"
        }))

        // Reactions
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: InterfaceMenu.panelsReactions, screen: .tab(tab), order: 600, header: { PGStrings.Interface.Menu.reactionsHeader }, footer: { _ in PGStrings.Interface.Menu.reactionsFooter }))
        PGMenuRegistry.register(PGMenuRow(id: "interface.customReactions.enabled", section: InterfaceMenu.panelsReactions, order: 100, title: { PGStrings.Interface.Menu.customReactions }, kind: .toggle(.global(InterfaceSettings.customReactions))))
        PGMenuRegistry.register(PGMenuRow(id: "interface.customReactions.list", section: InterfaceMenu.panelsReactions, order: 200, title: { PGStrings.Interface.Reactions.editorTitle }, kind: .action({ menu in
            menu.push(PGReactionScreens.makeEditor(context: menu.context))
        }), isVisible: { _ in InterfaceSettings.customReactions.value }, label: { _ in
            return "\(InterfaceSettings.customReactionsList.value.count)"
        }))
        PGMenuRegistry.register(PGMenuRow(id: "interface.customReactions.appendStandard", section: InterfaceMenu.panelsReactions, order: 300, title: { PGStrings.Interface.Menu.appendStandardReactions }, kind: .toggle(.global(InterfaceSettings.customReactionsAppendStandard)), isVisible: { _ in InterfaceSettings.customReactions.value }))
    }

    private static func presetTitle(_ preset: String) -> String {
        switch preset {
        case "pulse":
            return PGStrings.Interface.Menu.presetPulse
        case "wave":
            return PGStrings.Interface.Menu.presetWave
        case "panelWave":
            return PGStrings.Interface.Menu.presetPanelWave
        case "neon":
            return PGStrings.Interface.Menu.presetNeon
        case "shake":
            return PGStrings.Interface.Menu.presetShake
        default:
            return PGStrings.Interface.Menu.presetCustom
        }
    }

    // MARK: Иконки

    private static func registerIcons() {
        let tab = PGMenuTabID.appearanceIcons
        let main = PGMenuSectionID.main(of: tab)

        PGMenuRegistry.register(PGMenuRow(id: "interface.icons.preview", section: .preview(of: tab), order: 100, title: { "" }, kind: .preview(.custom(height: 176.0, make: { _ in
            return PGIconsPreviewView(frame: CGRect())
        }))))

        // No «Иконка приложения» row: the picker is in Telegram's own «Оформление» (PGAppIcons).
        PGMenuRegistry.register(PGMenuRow(id: "interface.iconPacks", section: main, order: 200, title: { PGStrings.Interface.IconPacks.title }, subtitle: { PGStrings.Interface.Menu.iconPacksInfo }, icon: .bundle("Chat/Context Menu/Apps"), kind: .action({ menu in
            menu.push(PGIconPackScreens.makeListScreen(context: menu.context))
        }), searchKeywords: { [PGStrings.Interface.Menu.iconPacksKeywords] }, label: { _ in
            let count = InterfaceSettings.iconPacks.value.count
            return count == 0 ? PGStrings.Interface.Menu.offLabel : "\(count)"
        }))

        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: InterfaceMenu.iconsBadge, screen: .tab(tab), order: 300, header: { PGStrings.Interface.Menu.badgeHeader }, footer: { _ in
            return PGIslandBadgeGeometry.isSupported ? PGStrings.Interface.Menu.badgeFooter : PGStrings.Interface.Menu.badgeUnsupported
        }))
        PGMenuRegistry.register(PGMenuRow(id: "interface.islandBadge.enabled", section: InterfaceMenu.iconsBadge, order: 100, title: { PGStrings.Interface.Menu.islandBadge }, kind: .toggle(.global(InterfaceSettings.islandBadge)), searchKeywords: { [PGStrings.Interface.Menu.badgeKeywords] }))
        PGMenuRegistry.register(PGMenuRow(id: "interface.islandBadge.selection", section: InterfaceMenu.iconsBadge, order: 200, title: { PGStrings.Interface.Badge.galleryTitle }, kind: .action({ menu in
            menu.push(PGBadgeGallery.makeScreen(context: menu.context))
        }), label: { _ in
            let selection = InterfaceSettings.islandBadgeSelection.value
            return PGBadgeStore.isValidId(selection) ? PGStrings.Interface.Menu.ownBadgeLabel : PGStrings.Interface.Badge.bundledName
        }))
    }

    // MARK: Вкладка «Настройки»

    private static func registerSettingsTab() {
        let tab = PGMenuTabID.appearanceProfileSettings
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: InterfaceMenu.settingsTab, screen: .tab(tab), order: 500, header: { PGStrings.Interface.Menu.settingsTabHeader }, footer: { _ in PGStrings.Interface.Menu.settingsTabFooter }))
        PGMenuRegistry.register(PGMenuRow(id: "interface.settingsTab.items", section: InterfaceMenu.settingsTab, order: 100, title: { PGStrings.Interface.SettingsTab.itemsTitle }, subtitle: { PGStrings.Interface.Menu.settingsItemsInfo }, kind: .action({ menu in
            menu.push(PGSettingsTabScreens.makeScreen(context: menu.context))
        }), searchKeywords: { [PGStrings.Interface.Menu.settingsItemsKeywords] }, label: { _ in
            let count = InterfaceSettings.hiddenSettingsItems.value.count
            return count == 0 ? nil : PGStrings.Interface.Menu.hiddenCount(count: count)
        }))
        PGMenuRegistry.register(PGMenuRow(id: "interface.settingsTab.shortcuts", section: InterfaceMenu.settingsTab, order: 200, title: { PGStrings.Interface.Shortcuts.title }, subtitle: { PGStrings.Interface.Menu.shortcutsInfo }, kind: .action({ menu in
            menu.push(PGShortcutScreens.makeScreen(context: menu.context))
        }), searchKeywords: { [PGStrings.Interface.Menu.shortcutsKeywords] }, label: { menu in
            let count = InterfaceSettings.settingsShortcuts.value(for: menu.accountID).count
            return count == 0 ? nil : "\(count)"
        }))
    }
}
