import Foundation
import UIKit
import Display
import ItemListUI
import TelegramPresentationData
import PGCore
import PGSettingsUI
import PGAppearanceSettings

/// The appearance rows of the PureGram menu (PLAN §2.4): tabs «Сообщения», «Тема и фон» and the
/// «Профиль» part of «Профиль и Настройки». Every setting has exactly one row; titles are computed
/// at display time; sliders write once, on release (the preview follows the finger).
enum PGAppearanceMenu {
    // «Свои пузыри» (OWN1108: its own screen, after the owner's reference; was a section of «Сообщения»).
    static let bubblesTab = PGMenuTabID("appearance.bubbles")
    static let bubblesCard = PGMenuSectionID("appearance.bubbles.card")
    static let bubblesShape = PGMenuSectionID("appearance.bubbles.shape")
    static let bubblesPaint = PGMenuSectionID("appearance.bubbles.paint")
    static let bubblesReset = PGMenuSectionID("appearance.bubbles.resetSection")
    // «Жидкое стекло» (OWN1108).
    static let glassTab = PGMenuTabID("appearance.liquidGlass")
    static let glassCard = PGMenuSectionID("appearance.liquidGlass.card")
    static let glassTransparency = PGMenuSectionID("appearance.liquidGlass.transparencySection")
    static let glassLook = PGMenuSectionID("appearance.liquidGlass.lookSection")
    static let glassColor = PGMenuSectionID("appearance.liquidGlass.colorSection")
    static let glassShape = PGMenuSectionID("appearance.liquidGlass.shapeSection")
    static let glassBlur = PGMenuSectionID("appearance.liquidGlass.blurSection")
    static let glassReset = PGMenuSectionID("appearance.liquidGlass.resetSection")
    // Sections of «Сообщения».
    static let messagesChecks = PGMenuSectionID("appearance.messages.checkmarks")
    static let messagesStickers = PGMenuSectionID("appearance.messages.stickers")
    static let messagesInterface = PGMenuSectionID("appearance.messages.interface")
    static let messagesTopBar = PGMenuSectionID("appearance.messages.topBar")
    // Sections of «Тема и фон».
    static let themeEdges = PGMenuSectionID("appearance.themeBackground.edges")
    static let themeBackground = PGMenuSectionID("appearance.themeBackground.chatBackground")
    static let themeSnow = PGMenuSectionID("appearance.themeBackground.snow")
    // Sections of «Профиль и Настройки» (the «Настройки» part belongs to the interface feature).
    static let profileInfo = PGMenuSectionID("appearance.profileSettings.profile")
    static let profileBackground = PGMenuSectionID("appearance.profileSettings.profileBackground")
    // The font tab.
    static let fontTab = PGMenuTabID("appearance.font")
    static let fontSystem = PGMenuSectionID("appearance.font.systemDesigns")
    static let fontFamilies = PGMenuSectionID("appearance.font.families")
    static let fontCustom = PGMenuSectionID("appearance.font.custom")

    static func register() {
        PGAppearanceMenu.registerMessages()
        PGAppearanceMenu.registerBubbles()
        PGAppearanceMenu.registerGlass()
        PGAppearanceMenu.registerFont()
        PGAppearanceMenu.registerTheme()
        PGAppearanceMenu.registerProfile()
    }

    // MARK: Formats

    static func percent(_ value: Double) -> String {
        return PGStrings.Appearance.Common.percent(value: "\(Int(value.rounded()))")
    }

    static func points(_ value: Double) -> String {
        return PGStrings.Appearance.Common.points(value: "\(Int(value.rounded()))")
    }

    static func colorLabel(_ setting: PGSetting<String>) -> String {
        if let rgb = pgAppearanceParseColor(setting.value) {
            return "#" + pgAppearanceColorString(rgb)
        }
        return PGStrings.Appearance.Common.automatic
    }

    // MARK: «Сообщения»

    private static func registerMessages() {
        let tab = PGMenuTabID.appearanceMessages

        PGMenuRegistry.register(PGMenuRow(
            id: "appearance.messages.preview",
            section: .preview(of: tab),
            order: 100,
            title: { "" },
            // Live: bubbles follow the sliders of the bubble editor while dragged (U6); the top bar
            // follows «Скрыть в шапке чата» (U7).
            kind: .preview(.miniChat(PGAppearancePreview.configuration(scope: "appearance.messages", overlays: false, content: { _ in
                var content = PGAppearancePreview.sampleContent()
                if content.messages.count > 1 {
                    // Shows the «edited» label, the time and the checkmarks the options change.
                    content.messages[1].isEdited = true
                }
                return content
            })))
        ))

        // Font: its own tab with samples.
        PGMenuRegistry.register(tab: PGMenuTabDescriptor(
            id: PGAppearanceMenu.fontTab,
            parent: .tab(tab),
            title: { PGStrings.Appearance.Font.title },
            topView: PGMenuTopView(content: .emoji("🔤"), text: { PGStrings.Appearance.Font.info }),
            searchKeywords: { [PGStrings.Appearance.Font.keywords] }
        ), linkIn: .main(of: tab), order: 100, subtitle: { PGStrings.Appearance.Font.subtitle }, icon: .bundle("Chat/Context Menu/FormatText"), label: { _ in
            return PGFonts.selectedDisplayName
        })

        // Bubbles: their own screen «Свои пузыри» (`registerBubbles`, OWN1108), linked from this tab.

        // Checkmarks.
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGAppearanceMenu.messagesChecks, screen: .tab(tab), order: 400, header: { PGStrings.Appearance.Checkmarks.header }))
        PGMenuRegistry.register(PGMenuRow(id: "appearance.checkmarks.readColor", section: PGAppearanceMenu.messagesChecks, order: 100, title: { PGStrings.Appearance.Checkmarks.readColor }, kind: .action({ context in
            PGColorPicker.present(context: context, setting: PGAppearanceSettings.readCheckColor, fallback: UIColor(rgb: 0x19c700))
        }), searchKeywords: { [PGStrings.Appearance.Checkmarks.keywords] }, label: { _ in PGAppearanceMenu.colorLabel(PGAppearanceSettings.readCheckColor) }))
        PGMenuRegistry.register(PGMenuRow(id: "appearance.checkmarks.unreadSameAsRead", section: PGAppearanceMenu.messagesChecks, order: 200, title: { PGStrings.Appearance.Checkmarks.unreadSameAsRead }, kind: .toggle(.global(PGAppearanceSettings.unreadCheckSameAsRead)), isVisible: { _ in !PGAppearanceSettings.readCheckColor.value.isEmpty }))
        PGMenuRegistry.register(PGMenuRow(id: "appearance.checkmarks.unreadColor", section: PGAppearanceMenu.messagesChecks, order: 300, title: { PGStrings.Appearance.Checkmarks.unreadColor }, kind: .action({ context in
            PGColorPicker.present(context: context, setting: PGAppearanceSettings.unreadCheckColor, fallback: UIColor(rgb: 0xa3a3a3))
        }), isVisible: { _ in !PGAppearanceSettings.unreadCheckSameAsRead.value || PGAppearanceSettings.readCheckColor.value.isEmpty }, label: { _ in PGAppearanceMenu.colorLabel(PGAppearanceSettings.unreadCheckColor) }))
        PGMenuRegistry.register(PGMenuRow(id: "appearance.checkmarks.inChatList", section: PGAppearanceMenu.messagesChecks, order: 400, title: { PGStrings.Appearance.Checkmarks.inChatList }, kind: .toggle(.global(PGAppearanceSettings.checkColorsInChatList)), isVisible: { _ in !PGAppearanceSettings.readCheckColor.value.isEmpty }))
        PGMenuRegistry.register(PGMenuRow(id: "appearance.checkmarks.reset", section: PGAppearanceMenu.messagesChecks, order: 500, title: { PGStrings.Appearance.Checkmarks.reset }, kind: .action({ _ in
            PGAppearanceSettings.readCheckColor.reset()
            PGAppearanceSettings.unreadCheckColor.reset()
        }), isVisible: { _ in !PGAppearanceSettings.readCheckColor.value.isEmpty || !PGAppearanceSettings.unreadCheckColor.value.isEmpty }, isDestructive: true))

        // Stickers.
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGAppearanceMenu.messagesStickers, screen: .tab(tab), order: 500, header: { PGStrings.Appearance.Stickers.header }))
        // Live: the emoji and the sticker follow the size slider while it is dragged (2026-11-02).
        PGMenuRegistry.register(PGMenuRow(id: "appearance.stickers.preview", section: PGAppearanceMenu.messagesStickers, order: 50, title: { "" }, kind: .preview(.custom(height: PGStickerSizePreviewView.height, make: { _ in
            return PGStickerSizePreviewView(frame: .zero)
        }))))
        PGMenuRegistry.register(PGMenuRow(id: "appearance.stickers.size", section: PGAppearanceMenu.messagesStickers, order: 100, title: { PGStrings.Appearance.Stickers.size }, kind: .slider(.global(PGAppearanceSettings.stickerSize), range: 50.0 ... 200.0, step: 5.0, format: PGAppearanceMenu.percent)))
        PGMenuRegistry.register(PGMenuRow(id: "appearance.stickers.hideTime", section: PGAppearanceMenu.messagesStickers, order: 200, title: { PGStrings.Appearance.Stickers.hideTime }, kind: .toggle(.global(PGAppearanceSettings.stickerHideTime))))

        // Message interface.
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGAppearanceMenu.messagesInterface, screen: .tab(tab), order: 600, header: { PGStrings.Appearance.Messages.header }))
        // «Скрыть в сообщениях» (2026-10-27): four switches in one row that opens in place.
        let hiddenInMessages: [(String, () -> String, PGSetting<Bool>)] = [
            ("appearance.messages.hideEdited", { PGStrings.Appearance.Messages.hiddenEdited }, PGAppearanceSettings.hideEdited),
            ("appearance.messages.hideTime", { PGStrings.Appearance.Messages.hiddenTime }, PGAppearanceSettings.hideTime),
            ("appearance.messages.hideViewCounts", { PGStrings.Appearance.Messages.hiddenViewCounts }, PGAppearanceSettings.hideViewCounts),
            ("appearance.messages.hideChannelComments", { PGStrings.Appearance.Messages.hiddenChannelComments }, PGAppearanceSettings.hideChannelComments)
        ]
        PGMenuRegistry.register(PGMenuRow(id: "appearance.messages.hidden", section: PGAppearanceMenu.messagesInterface, order: 100, title: { PGStrings.Appearance.Messages.hidden }, kind: .expandableList(children: PGAppearanceMenu.hiddenChildren(hiddenInMessages, section: PGAppearanceMenu.messagesInterface), summary: PGAppearanceMenu.hiddenSummary)))
        let toggles: [(String, Int, () -> String, (() -> String)?, PGSetting<Bool>)] = [
            ("appearance.messages.secondsInTime", 300, { PGStrings.Appearance.Messages.secondsInTime }, { PGStrings.Appearance.Messages.secondsInTimeInfo }, PGAppearanceSettings.secondsInTime),
            ("appearance.messages.exactLastSeen", 400, { PGStrings.Appearance.Messages.exactLastSeen }, { PGStrings.Appearance.Messages.exactLastSeenInfo }, PGAppearanceSettings.exactLastSeen),
            ("appearance.messages.wideChannelPosts", 900, { PGStrings.Appearance.Messages.wideChannelPosts }, nil, PGAppearanceSettings.wideChannelPosts),
            ("appearance.messages.authorOnline", 1000, { PGStrings.Appearance.Messages.authorOnline }, { PGStrings.Appearance.Messages.authorOnlineInfo }, PGAppearanceSettings.authorOnlineIndicator),
            ("appearance.messages.colorSwatches", 1100, { PGStrings.Appearance.Messages.colorSwatches }, { PGStrings.Appearance.Messages.colorSwatchesInfo }, PGAppearanceSettings.colorSwatches),
            ("appearance.messages.noSelectionBlur", 1200, { PGStrings.Appearance.Messages.noSelectionBlur }, nil, PGAppearanceSettings.noSelectionBlur)
        ]
        for (id, order, title, subtitle, setting) in toggles {
            PGMenuRegistry.register(PGMenuRow(id: id, section: PGAppearanceMenu.messagesInterface, order: order, title: title, subtitle: subtitle, kind: .toggle(.global(setting))))
        }
        // Two choices instead of four switches (2026-10-27): where reactions and formatting are hidden.
        PGMenuRegistry.register(PGMenuRow(id: "appearance.messages.hideReactions", section: PGAppearanceMenu.messagesInterface, order: 500, title: { PGStrings.Appearance.Messages.hideReactions }, kind: .choice(.global(PGAppearanceSettings.hideReactions), options: [
            PGMenuChoiceOption(value: PGHiddenReactions.off.rawValue, title: { PGStrings.Appearance.Messages.hiddenNowhere }),
            PGMenuChoiceOption(value: PGHiddenReactions.chats.rawValue, title: { PGStrings.Appearance.Messages.hideReactionsChats }),
            PGMenuChoiceOption(value: PGHiddenReactions.channels.rawValue, title: { PGStrings.Appearance.Messages.hideReactionsChannels }),
            PGMenuChoiceOption(value: PGHiddenReactions.all.rawValue, title: { PGStrings.Appearance.Messages.hiddenEverywhere })
        ])))
        PGMenuRegistry.register(PGMenuRow(id: "appearance.messages.hideFormatting", section: PGAppearanceMenu.messagesInterface, order: 800, title: { PGStrings.Appearance.Messages.hideFormatting }, subtitle: { PGStrings.Appearance.Messages.hideFormattingInfo }, kind: .choice(.global(PGAppearanceSettings.hideFormatting), options: [
            PGMenuChoiceOption(value: PGHiddenFormatting.off.rawValue, title: { PGStrings.Appearance.Messages.hiddenNowhere }),
            PGMenuChoiceOption(value: PGHiddenFormatting.incoming.rawValue, title: { PGStrings.Appearance.Messages.hideFormattingIncoming }),
            PGMenuChoiceOption(value: PGHiddenFormatting.outgoing.rawValue, title: { PGStrings.Appearance.Messages.hideFormattingOutgoing }),
            PGMenuChoiceOption(value: PGHiddenFormatting.all.rawValue, title: { PGStrings.Appearance.Messages.hiddenEverywhere })
        ])))
        PGMenuRegistry.register(PGMenuRow(id: "appearance.messages.tripleTapDelete", section: PGAppearanceMenu.messagesInterface, order: 1300, title: { PGStrings.Appearance.Messages.tripleTapDelete }, kind: .choice(.global(PGAppearanceSettings.tripleTapDelete), options: [
            PGMenuChoiceOption(value: PGTripleTapDelete.off.rawValue, title: { PGStrings.Appearance.Messages.tripleTapOff }),
            PGMenuChoiceOption(value: PGTripleTapDelete.local.rawValue, title: { PGStrings.Appearance.Messages.tripleTapLocal }),
            PGMenuChoiceOption(value: PGTripleTapDelete.everyone.rawValue, title: { PGStrings.Appearance.Messages.tripleTapEveryone })
        ])))

        // «Скрыть в шапке чата» (2026-10-27): the chat's top bar, four switches in one row. The
        // section keeps only its footer: the row's title says what it is.
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGAppearanceMenu.messagesTopBar, screen: .tab(tab), order: 700, footer: { _ in PGStrings.Appearance.TopBar.footer }))
        let hiddenInTopBar: [(String, () -> String, PGSetting<Bool>)] = [
            ("appearance.chatTopBar.hideBackButton", { PGStrings.Appearance.TopBar.backButton }, PGAppearanceSettings.hideBackButton),
            ("appearance.chatTopBar.hideTitle", { PGStrings.Appearance.TopBar.title }, PGAppearanceSettings.hideTitlePanel),
            ("appearance.chatTopBar.hideAvatar", { PGStrings.Appearance.TopBar.avatar }, PGAppearanceSettings.hideAvatar),
            ("appearance.chatTopBar.hidePinned", { PGStrings.Appearance.TopBar.pinned }, PGAppearanceSettings.hidePinnedMessages)
        ]
        PGMenuRegistry.register(PGMenuRow(id: "appearance.chatTopBar.hidden", section: PGAppearanceMenu.messagesTopBar, order: 100, title: { PGStrings.Appearance.TopBar.hidden }, kind: .expandableList(children: PGAppearanceMenu.hiddenChildren(hiddenInTopBar, section: PGAppearanceMenu.messagesTopBar), summary: PGAppearanceMenu.hiddenSummary), searchKeywords: { [PGStrings.Appearance.TopBar.keywords] }))
    }

    /// The switches of a «Скрыть в …» row, in the given order.
    private static func hiddenChildren(_ items: [(String, () -> String, PGSetting<Bool>)], section: PGMenuSectionID) -> [PGMenuRow] {
        var result: [PGMenuRow] = []
        var order = 100
        for (id, title, setting) in items {
            result.append(PGMenuRow(id: id, section: section, order: order, title: title, kind: .toggle(.global(setting))))
            order += 100
        }
        return result
    }

    /// «скрыто: 2 из 4» on the right of a «Скрыть в …» row (nothing while none is hidden).
    static func hiddenSummary(_ count: PGMenuGroupCount) -> String {
        return PGStrings.Appearance.Messages.hiddenCount(selected: "\(count.selected)", total: "\(count.total)")
    }

    // MARK: «Свои пузыри» (OWN1108)

    /// «0,5 pt», «1 pt»: the outline's width moves in halves.
    static func halfPoints(_ value: Double) -> String {
        let formatter = NumberFormatter()
        formatter.numberStyle = .decimal
        formatter.minimumFractionDigits = 0
        formatter.maximumFractionDigits = 1
        let rounded = (value * 2.0).rounded() / 2.0
        let text = formatter.string(from: NSNumber(value: rounded)) ?? "\(rounded)"
        return PGStrings.Appearance.Common.points(value: text)
    }

    private static func bubbleStyleTitle() -> String {
        switch PGBubbleStyle(rawValue: PGAppearanceSettings.bubbleStyle.value) ?? .solid {
        case .solid:
            return PGStrings.Appearance.Bubbles.styleSolid
        case .glass:
            return PGStrings.Appearance.Bubbles.styleGlass
        }
    }

    /// A slider drawn in its own capsule with an icon at each end (the owner's reference, OWN1108).
    private static func registerCapsuleSlider(id: String, section: PGMenuSectionID, order: Int, title: @escaping () -> String, setting: PGSetting<Double>, range: ClosedRange<Double>, step: Double, format: @escaping (Double) -> String, icons: (left: PGMenuIcon, right: PGMenuIcon), hidesTitle: Bool = false, isVisible: ((PGMenuContext) -> Bool)? = nil) {
        PGMenuRegistry.register(PGMenuRow(id: id, section: section, order: order, title: title, kind: .slider(.global(setting), range: range, step: step, format: format), isVisible: isVisible))
        PGMenuRowStyle.register(capsuleSlider: PGMenuRowStyle.CapsuleSlider(leftIcon: icons.left, rightIcon: icons.right, hidesTitle: hidesTitle), forRow: id)
    }

    /// One screen for the bubbles, after the owner's reference: a card with the switch, the kind of
    /// bubble and the bubbles themselves on the wallpaper between the rows; below it the sliders, each
    /// in its capsule. The bubbles follow every slider while it is dragged; a slider writes on release.
    private static func registerBubbles() {
        let tab = PGAppearanceMenu.bubblesTab
        let editorOn: (PGMenuContext) -> Bool = { _ in PGAppearanceSettings.bubbleEditor.value }

        PGMenuRegistry.register(tab: PGMenuTabDescriptor(
            id: tab,
            parent: .tab(.appearanceMessages),
            title: { PGStrings.Appearance.Bubbles.title },
            searchKeywords: { [PGStrings.Appearance.Bubbles.keywords] }
        ), linkIn: .main(of: .appearanceMessages), order: 200, subtitle: { PGStrings.Appearance.Bubbles.subtitle }, icon: .bundle("Chat/Context Menu/MessageBubble"), label: { _ in
            return PGAppearanceSettings.bubbleEditor.value ? PGAppearanceMenu.bubbleStyleTitle() : nil
        })

        // The card: the switch, the kind of bubble, the bubbles themselves, the tails.
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGAppearanceMenu.bubblesCard, screen: .tab(tab), order: 100, header: { PGStrings.Appearance.Bubbles.header }, footer: { _ in PGStrings.Appearance.Bubbles.footer }))
        PGMenuRegistry.register(PGMenuRow(id: "appearance.bubbles.editor", section: PGAppearanceMenu.bubblesCard, order: 100, title: { PGStrings.Appearance.Bubbles.editor }, subtitle: { PGStrings.Appearance.Bubbles.editorInfo }, kind: .toggle(.global(PGAppearanceSettings.bubbleEditor)), searchKeywords: { [PGStrings.Appearance.Bubbles.keywords] }))
        PGMenuRegistry.register(PGMenuRow(id: "appearance.bubbles.style", section: PGAppearanceMenu.bubblesCard, order: 200, title: { PGStrings.Appearance.Bubbles.style }, kind: .choice(.global(PGAppearanceSettings.bubbleStyle), options: [
            PGMenuChoiceOption(value: PGBubbleStyle.solid.rawValue, title: { PGStrings.Appearance.Bubbles.styleSolid }),
            PGMenuChoiceOption(value: PGBubbleStyle.glass.rawValue, title: { PGStrings.Appearance.Bubbles.styleGlass })
        ]), isVisible: editorOn, searchKeywords: { [PGStrings.Appearance.Bubbles.styleKeywords] }))
        PGMenuRowStyle.registerOptionArrows(forRow: "appearance.bubbles.style")
        // Live: the bubbles follow every slider of this screen while it is dragged (drafts → snapshot).
        PGMenuRegistry.register(PGMenuRow(id: "appearance.bubbles.preview", section: PGAppearanceMenu.bubblesCard, order: 300, title: { "" }, kind: .preview(.miniChat(PGAppearancePreview.configuration(scope: "appearance.bubbles", overlays: false, height: 132.0, content: { _ in
            return PGAppearancePreview.bubblesContent()
        })))))
        PGMenuRegistry.register(PGMenuRow(id: "appearance.bubbles.hideTails", section: PGAppearanceMenu.bubblesCard, order: 400, title: { PGStrings.Appearance.Bubbles.hideTails }, subtitle: { PGStrings.Appearance.Bubbles.hideTailsInfo }, kind: .toggle(.global(PGAppearanceSettings.bubbleHideTails))))

        // Shape.
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGAppearanceMenu.bubblesShape, screen: .tab(tab), order: 200, header: { PGStrings.Appearance.Bubbles.shapeHeader }, isVisible: editorOn))
        PGAppearanceMenu.registerCapsuleSlider(id: "appearance.bubbles.incomingRadius", section: PGAppearanceMenu.bubblesShape, order: 100, title: { PGStrings.Appearance.Bubbles.incomingRadius }, setting: PGAppearanceSettings.bubbleIncomingRadius, range: 0.0 ... 16.0, step: 1.0, format: PGAppearanceMenu.points, icons: (left: .system("square"), right: .system("circle")))
        PGAppearanceMenu.registerCapsuleSlider(id: "appearance.bubbles.outgoingRadius", section: PGAppearanceMenu.bubblesShape, order: 200, title: { PGStrings.Appearance.Bubbles.outgoingRadius }, setting: PGAppearanceSettings.bubbleOutgoingRadius, range: 0.0 ... 16.0, step: 1.0, format: PGAppearanceMenu.points, icons: (left: .system("square"), right: .system("circle")))
        PGAppearanceMenu.registerCapsuleSlider(id: "appearance.bubbles.padding", section: PGAppearanceMenu.bubblesShape, order: 300, title: { PGStrings.Appearance.Bubbles.padding }, setting: PGAppearanceSettings.bubblePadding, range: 0.0 ... 24.0, step: 1.0, format: PGAppearanceMenu.points, icons: (left: .system("arrow.down.right.and.arrow.up.left"), right: .system("arrow.up.left.and.arrow.down.right")))
        PGAppearanceMenu.registerCapsuleSlider(id: "appearance.bubbles.width", section: PGAppearanceMenu.bubblesShape, order: 400, title: { PGStrings.Appearance.Bubbles.width }, setting: PGAppearanceSettings.bubbleWidth, range: 40.0 ... 100.0, step: 5.0, format: PGAppearanceMenu.percent, icons: (left: .system("square"), right: .system("rectangle")))

        // Fill and outline.
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGAppearanceMenu.bubblesPaint, screen: .tab(tab), order: 300, header: { PGStrings.Appearance.Bubbles.paintHeader }, footer: { _ in PGStrings.Appearance.Bubbles.paintFooter }, isVisible: editorOn))
        let isGlass: (PGMenuContext) -> Bool = { _ in PGBubbleStyle(rawValue: PGAppearanceSettings.bubbleStyle.value) == .glass }
        PGAppearanceMenu.registerCapsuleSlider(id: "appearance.bubbles.backgroundOpacity", section: PGAppearanceMenu.bubblesPaint, order: 100, title: { PGStrings.Appearance.Bubbles.backgroundOpacity }, setting: PGAppearanceSettings.bubbleBackgroundOpacity, range: 0.0 ... 100.0, step: 5.0, format: PGAppearanceMenu.percent, icons: (left: .system("circle"), right: .system("circle.fill")), isVisible: { context in !isGlass(context) })
        // Glass bubbles: their own transparency instead of the fill's opacity (2026-11-09).
        PGAppearanceMenu.registerCapsuleSlider(id: "appearance.bubbles.glassTransparency", section: PGAppearanceMenu.bubblesPaint, order: 150, title: { PGStrings.Appearance.Bubbles.glassTransparency }, setting: PGAppearanceSettings.bubbleGlassTransparency, range: 0.0 ... 100.0, step: 5.0, format: PGAppearanceMenu.percent, icons: (left: .system("square.fill.on.square.fill"), right: .system("square.on.square")), isVisible: isGlass)
        PGAppearanceMenu.registerCapsuleSlider(id: "appearance.bubbles.outlineOpacity", section: PGAppearanceMenu.bubblesPaint, order: 200, title: { PGStrings.Appearance.Bubbles.outlineOpacity }, setting: PGAppearanceSettings.bubbleOutlineOpacity, range: 0.0 ... 100.0, step: 5.0, format: PGAppearanceMenu.percent, icons: (left: .system("eye.slash"), right: .system("eye")))
        PGAppearanceMenu.registerCapsuleSlider(id: "appearance.bubbles.outlineWidth", section: PGAppearanceMenu.bubblesPaint, order: 300, title: { PGStrings.Appearance.Bubbles.outlineWidth }, setting: PGAppearanceSettings.bubbleOutlineWidth, range: 0.5 ... 3.0, step: 0.5, format: PGAppearanceMenu.halfPoints, icons: (left: .system("minus"), right: .system("plus")))
        PGMenuRegistry.register(PGMenuRow(id: "appearance.bubbles.outlineColor", section: PGAppearanceMenu.bubblesPaint, order: 400, title: { PGStrings.Appearance.Bubbles.outlineColor }, kind: .action({ context in
            PGColorPicker.present(context: context, setting: PGAppearanceSettings.bubbleOutlineColor, fallback: context.presentationData.theme.chat.message.outgoing.primaryTextColor)
        }), label: { _ in
            if let rgb = pgAppearanceParseColor(PGAppearanceSettings.bubbleOutlineColor.value) {
                return "#" + pgAppearanceColorString(rgb)
            }
            return PGStrings.Appearance.Bubbles.outlineColorText
        }))
        PGMenuRegistry.register(PGMenuRow(id: "appearance.bubbles.resetOutlineColor", section: PGAppearanceMenu.bubblesPaint, order: 450, title: { PGStrings.Appearance.Bubbles.resetOutlineColor }, kind: .action({ _ in
            PGAppearanceSettings.bubbleOutlineColor.reset()
        }), isVisible: { _ in !PGAppearanceSettings.bubbleOutlineColor.value.isEmpty }, isDestructive: true))

        // Reset (the switch stays as it is).
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGAppearanceMenu.bubblesReset, screen: .tab(tab), order: 400, isVisible: editorOn))
        PGMenuRegistry.register(PGMenuRow(id: "appearance.bubbles.reset", section: PGAppearanceMenu.bubblesReset, order: 100, title: { PGStrings.Appearance.Bubbles.reset }, kind: .action({ _ in
            PGAppearanceSettings.bubbleStyle.reset()
            PGAppearanceSettings.bubbleIncomingRadius.reset()
            PGAppearanceSettings.bubbleOutgoingRadius.reset()
            PGAppearanceSettings.bubblePadding.reset()
            PGAppearanceSettings.bubbleWidth.reset()
            PGAppearanceSettings.bubbleBackgroundOpacity.reset()
            PGAppearanceSettings.bubbleGlassTransparency.reset()
            PGAppearanceSettings.bubbleOutlineOpacity.reset()
            PGAppearanceSettings.bubbleOutlineWidth.reset()
            PGAppearanceSettings.bubbleOutlineColor.reset()
        }), isDestructive: true))
    }

    // MARK: «Жидкое стекло» (OWN1108)

    /// The glass of Telegram's bars, buttons, tab bar and message field: Telegram's or the system's
    /// (iOS 26+), as the system shows it or at a transparency of one's own; a preview in the card.
    private static func registerGlass() {
        let tab = PGAppearanceMenu.glassTab
        let followsSystem: (PGMenuContext) -> Bool = { _ in PGAppearanceSettings.glassFollowSystem.value }

        PGMenuRegistry.register(tab: PGMenuTabDescriptor(
            id: tab,
            parent: .category(.appearance),
            title: { PGStrings.Appearance.LiquidGlass.title },
            searchKeywords: { [PGStrings.Appearance.LiquidGlass.keywords] }
        ), linkIn: .appearanceTabs, order: 450, subtitle: { PGStrings.Appearance.LiquidGlass.subtitle }, icon: .system("drop"))

        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGAppearanceMenu.glassCard, screen: .tab(tab), order: 100, header: { PGStrings.Appearance.LiquidGlass.title }, footer: { context in
            var parts: [String] = []
            if PGGlassRuntime.systemGlassIsAvailable {
                parts.append(PGStrings.Appearance.LiquidGlass.kindInfo)
            }
            if followsSystem(context) {
                // With the slider shown, this text goes under it (as on the reference).
                parts.append(PGStrings.Appearance.LiquidGlass.footer)
            }
            return parts.isEmpty ? nil : parts.joined(separator: "\n\n")
        }))
        PGMenuRegistry.register(PGMenuRow(id: "appearance.liquidGlass.kind", section: PGAppearanceMenu.glassCard, order: 100, title: { PGStrings.Appearance.LiquidGlass.kind }, icon: .system("drop"), kind: .choice(.global(PGAppearanceSettings.glassKind), options: [
            PGMenuChoiceOption(value: PGGlassKind.system.rawValue, title: { PGStrings.Appearance.LiquidGlass.kindSystem }),
            PGMenuChoiceOption(value: PGGlassKind.telegram.rawValue, title: { PGStrings.Appearance.LiquidGlass.kindTelegram })
        ]), isVisible: { _ in PGGlassRuntime.systemGlassIsAvailable }, searchKeywords: { [PGStrings.Appearance.LiquidGlass.keywords] }))
        PGMenuRowStyle.registerOptionArrows(forRow: "appearance.liquidGlass.kind")
        // Live: real glass views over the wallpaper; the transparency follows the slider while dragged.
        PGMenuRegistry.register(PGMenuRow(id: "appearance.liquidGlass.preview", section: PGAppearanceMenu.glassCard, order: 200, title: { "" }, kind: .preview(.custom(height: PGGlassPreviewView.height, make: { _ in
            return PGGlassPreviewView(frame: .zero)
        }))))
        PGMenuRegistry.register(PGMenuRow(id: "appearance.liquidGlass.followSystem", section: PGAppearanceMenu.glassCard, order: 300, title: { PGStrings.Appearance.LiquidGlass.followSystem }, kind: .toggle(.global(PGAppearanceSettings.glassFollowSystem))))

        let customizes: (PGMenuContext) -> Bool = { context in
            return !followsSystem(context)
        }

        // «Вид»: the material and the press (2026-11-09).
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGAppearanceMenu.glassLook, screen: .tab(tab), order: 150, header: { PGStrings.Appearance.LiquidGlass.lookHeader }, footer: { _ in PGStrings.Appearance.LiquidGlass.lookFooter }, isVisible: customizes))
        PGMenuRegistry.register(PGMenuRow(id: "appearance.liquidGlass.style", section: PGAppearanceMenu.glassLook, order: 100, title: { PGStrings.Appearance.LiquidGlass.style }, kind: .choice(.global(PGAppearanceSettings.glassStyle), options: [
            PGMenuChoiceOption(value: PGGlassStyle.regular.rawValue, title: { PGStrings.Appearance.LiquidGlass.styleRegular }),
            PGMenuChoiceOption(value: PGGlassStyle.clear.rawValue, title: { PGStrings.Appearance.LiquidGlass.styleClear })
        ]), searchKeywords: { [PGStrings.Appearance.LiquidGlass.keywords] }))
        PGMenuRowStyle.registerOptionArrows(forRow: "appearance.liquidGlass.style")
        PGMenuRegistry.register(PGMenuRow(id: "appearance.liquidGlass.interactive", section: PGAppearanceMenu.glassLook, order: 200, title: { PGStrings.Appearance.LiquidGlass.interactive }, subtitle: { PGStrings.Appearance.LiquidGlass.interactiveInfo }, kind: .toggle(.global(PGAppearanceSettings.glassInteractive))))

        // The transparency: a capsule of its own, as on the reference.
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGAppearanceMenu.glassTransparency, screen: .tab(tab), order: 200, header: { PGStrings.Appearance.LiquidGlass.transparency }, footer: { _ in PGStrings.Appearance.LiquidGlass.transparencyFooter }, isVisible: customizes))
        PGAppearanceMenu.registerCapsuleSlider(id: "appearance.liquidGlass.transparency", section: PGAppearanceMenu.glassTransparency, order: 100, title: { PGStrings.Appearance.LiquidGlass.transparency }, setting: PGAppearanceSettings.glassTransparency, range: 0.0 ... 100.0, step: 5.0, format: PGAppearanceMenu.percent, icons: (left: .system("square.fill.on.square.fill"), right: .system("square.on.square")), hidesTitle: true)

        // «Цвет»: a colour of one's own and how strongly it tints.
        let hasColor: (PGMenuContext) -> Bool = { _ in pgAppearanceParseColor(PGAppearanceSettings.glassTintColor.value) != nil }
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGAppearanceMenu.glassColor, screen: .tab(tab), order: 300, header: { PGStrings.Appearance.LiquidGlass.colorHeader }, footer: { _ in PGStrings.Appearance.LiquidGlass.colorFooter }, isVisible: customizes))
        PGMenuRegistry.register(PGMenuRow(id: "appearance.liquidGlass.tintColor", section: PGAppearanceMenu.glassColor, order: 100, title: { PGStrings.Appearance.LiquidGlass.color }, kind: .action({ context in
            PGColorPicker.present(context: context, setting: PGAppearanceSettings.glassTintColor, fallback: context.presentationData.theme.list.itemAccentColor)
        }), searchKeywords: { [PGStrings.Appearance.LiquidGlass.keywords] }, label: { _ in
            if let rgb = pgAppearanceParseColor(PGAppearanceSettings.glassTintColor.value) {
                return "#" + pgAppearanceColorString(rgb)
            }
            return PGStrings.Appearance.LiquidGlass.colorNone
        }))
        PGAppearanceMenu.registerCapsuleSlider(id: "appearance.liquidGlass.tintIntensity", section: PGAppearanceMenu.glassColor, order: 200, title: { PGStrings.Appearance.LiquidGlass.colorIntensity }, setting: PGAppearanceSettings.glassTintIntensity, range: 0.0 ... 100.0, step: 5.0, format: PGAppearanceMenu.percent, icons: (left: .system("drop"), right: .system("drop.fill")), isVisible: hasColor)
        PGMenuRegistry.register(PGMenuRow(id: "appearance.liquidGlass.resetColor", section: PGAppearanceMenu.glassColor, order: 300, title: { PGStrings.Appearance.LiquidGlass.colorReset }, kind: .action({ _ in
            PGAppearanceSettings.glassTintColor.reset()
        }), isVisible: hasColor, isDestructive: true))

        // «Форма»: the rounding of every glass view.
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGAppearanceMenu.glassShape, screen: .tab(tab), order: 400, header: { PGStrings.Appearance.LiquidGlass.cornerRadius }, footer: { _ in PGStrings.Appearance.LiquidGlass.cornerRadiusFooter }, isVisible: customizes))
        PGAppearanceMenu.registerCapsuleSlider(id: "appearance.liquidGlass.cornerRadius", section: PGAppearanceMenu.glassShape, order: 100, title: { PGStrings.Appearance.LiquidGlass.cornerRadius }, setting: PGAppearanceSettings.glassCornerRadius, range: 0.0 ... 100.0, step: 5.0, format: PGAppearanceMenu.percent, icons: (left: .system("square"), right: .system("capsule")), hidesTitle: true)

        // «Размытие»: only the system's glass has a blur radius to set.
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGAppearanceMenu.glassBlur, screen: .tab(tab), order: 500, header: { PGStrings.Appearance.LiquidGlass.blur }, footer: { _ in PGStrings.Appearance.LiquidGlass.blurFooter }, isVisible: { context in
            return customizes(context) && PGGlassRuntime.systemGlassIsAvailable && PGGlassKind(rawValue: PGAppearanceSettings.glassKind.value) != .telegram
        }))
        PGAppearanceMenu.registerCapsuleSlider(id: "appearance.liquidGlass.blur", section: PGAppearanceMenu.glassBlur, order: 100, title: { PGStrings.Appearance.LiquidGlass.blur }, setting: PGAppearanceSettings.glassBlur, range: 0.0 ... 20.0, step: 1.0, format: { value in
            if value < 0.5 {
                return PGStrings.Appearance.LiquidGlass.blurSystem
            }
            return PGAppearanceMenu.points(value)
        }, icons: (left: .system("circle.dotted"), right: .system("circle.fill")), hidesTitle: true)

        // Reset (the kind and «Как в системе» stay).
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGAppearanceMenu.glassReset, screen: .tab(tab), order: 600, isVisible: customizes))
        PGMenuRegistry.register(PGMenuRow(id: "appearance.liquidGlass.reset", section: PGAppearanceMenu.glassReset, order: 100, title: { PGStrings.Appearance.LiquidGlass.reset }, kind: .action({ _ in
            PGAppearanceSettings.glassTransparency.reset()
            PGAppearanceSettings.glassStyle.reset()
            PGAppearanceSettings.glassTintColor.reset()
            PGAppearanceSettings.glassTintIntensity.reset()
            PGAppearanceSettings.glassCornerRadius.reset()
            PGAppearanceSettings.glassBlur.reset()
            PGAppearanceSettings.glassInteractive.reset()
        }), isDestructive: true))
    }

    // MARK: Font tab

    /// The user's own fonts (owner 2026-10-27), then the system font and its designs, then the
    /// families preinstalled in iOS. Nothing bundled, no font licenses to list.
    private static func registerFont() {
        PGAppearanceMenu.registerCustomFonts()

        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGAppearanceMenu.fontSystem, screen: .tab(PGAppearanceMenu.fontTab), order: 300, header: { PGStrings.Appearance.Font.systemHeader }, footer: { _ in
            if PGFonts.needsRestart {
                return PGStrings.Core.requiresRestartFooter
            }
            return PGStrings.Appearance.Font.systemFooter
        }))
        var order = 100
        for family in [PGFontFamily.system] + PGFonts.designFamilies {
            PGAppearanceMenu.registerFontRow(family: family, section: PGAppearanceMenu.fontSystem, order: order)
            order += 100
        }

        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGAppearanceMenu.fontFamilies, screen: .tab(PGAppearanceMenu.fontTab), order: 400, header: { PGStrings.Appearance.Font.familiesHeader }, footer: { _ in PGStrings.Appearance.Font.familiesFooter }))
        order = 100
        for family in PGFonts.installedFamilies {
            PGAppearanceMenu.registerFontRow(family: family, section: PGAppearanceMenu.fontFamilies, order: order)
            order += 100
        }
    }

    private static func registerFontRow(family: PGFontFamily, section: PGMenuSectionID, order: Int) {
        // «SF Mono», «New York» find the rows of the system designs too.
        let properName = PGFonts.properName(family)
        PGMenuRegistry.register(PGMenuRow(id: "appearance.font.\(family.rawValue)", section: section, order: order, title: { PGFonts.displayName(family) }, kind: .custom({ context in
            return PGAppearanceMenu.fontItem(family: family, context: context)
        }), isVisible: { _ in PGFonts.isAvailable(family) }, searchKeywords: { properName.map { [$0] } ?? [] }))
    }

    /// «Свои шрифты»: a row per added font (fixed slots: the registry is static, the list is a
    /// setting), «Добавить шрифт…» and «Удалить шрифт…».
    private static func registerCustomFonts() {
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGAppearanceMenu.fontCustom, screen: .tab(PGAppearanceMenu.fontTab), order: 200, header: { PGStrings.Appearance.Font.customHeader }, footer: { _ in
            if PGFonts.needsRestart && PGFonts.selectedCustomFont != nil {
                return PGStrings.Core.requiresRestartFooter
            }
            return PGStrings.Appearance.Font.customFooter
        }))
        for index in 0 ..< PGCustomFonts.maximumCount {
            let font: () -> PGCustomFont? = {
                let fonts = PGCustomFonts.fonts
                return index < fonts.count ? fonts[index] : nil
            }
            PGMenuRegistry.register(PGMenuRow(id: "appearance.font.custom.\(index)", section: PGAppearanceMenu.fontCustom, order: 100 + index * 10, title: { font()?.familyName ?? "" }, kind: .custom({ context in
                guard let customFont = font() else {
                    return PGAppearanceMenu.fontItem(family: .system, context: context)
                }
                return PGAppearanceMenu.customFontItem(customFont, context: context)
            }), isVisible: { _ in font() != nil }))
        }
        PGMenuRegistry.register(PGMenuRow(id: "appearance.font.add", section: PGAppearanceMenu.fontCustom, order: 500, title: { PGStrings.Appearance.Font.add }, kind: .action({ context in
            PGPickers.pickFont(context: context)
        }), searchKeywords: { [PGStrings.Appearance.Font.keywords] }))
        PGMenuRegistry.register(PGMenuRow(id: "appearance.font.remove", section: PGAppearanceMenu.fontCustom, order: 600, title: { PGStrings.Appearance.Font.remove }, kind: .action({ context in
            PGAppearanceMenu.presentRemoveFont(context: context)
        }), isVisible: { _ in !PGCustomFonts.fonts.isEmpty }, isDestructive: true))
    }

    private static func customFontItem(_ customFont: PGCustomFont, context: PGMenuContext) -> ListViewItem {
        let presentationData = context.itemListPresentationData
        let sample = PGFonts.sampleImage(customFont: customFont, color: presentationData.theme.list.itemPrimaryTextColor)
        let detail: String? = PGFonts.hasCyrillic(customFont) ? nil : PGStrings.Appearance.Font.noCyrillic
        return ItemListCheckboxItem(presentationData: presentationData, systemStyle: .glass, icon: sample, iconSize: sample?.size, title: customFont.familyName, subtitle: detail, style: .right, checked: PGFonts.selectedCustomFont == customFont, zeroSeparatorInsets: false, sectionId: context.sectionId, action: {
            PGMenuBinding.global(PGAppearanceSettings.fontFamily).set(PGCustomFonts.settingValue(customFont), in: context)
        })
    }

    private static func presentRemoveFont(context: PGMenuContext) {
        let sheet = UIAlertController(title: PGStrings.Appearance.Font.removeTitle, message: nil, preferredStyle: .actionSheet)
        for customFont in PGCustomFonts.fonts {
            sheet.addAction(UIAlertAction(title: customFont.familyName, style: .destructive, handler: { _ in
                PGCustomFonts.remove(customFont)
            }))
        }
        sheet.addAction(UIAlertAction(title: context.presentationData.strings.Common_Cancel, style: .cancel, handler: nil))
        context.presentNative(sheet)
    }

    private static func fontItem(family: PGFontFamily, context: PGMenuContext) -> ListViewItem {
        let presentationData = context.itemListPresentationData
        let isSelected = PGFonts.selectedCustomFont == nil && PGFonts.selectedFamily == family
        let sample = PGFonts.sampleImage(family: family, color: presentationData.theme.list.itemPrimaryTextColor)
        return ItemListCheckboxItem(presentationData: presentationData, systemStyle: .glass, icon: sample, iconSize: sample?.size, title: PGFonts.displayName(family), subtitle: PGFonts.detail(family), style: .right, checked: isSelected, zeroSeparatorInsets: false, sectionId: context.sectionId, action: {
            PGMenuBinding.global(PGAppearanceSettings.fontFamily).set(family.rawValue, in: context)
        })
    }

    // MARK: «Тема и фон»

    private static func registerTheme() {
        let tab = PGMenuTabID.appearanceThemeBackground

        PGMenuRegistry.register(PGMenuRow(
            id: "appearance.theme.preview",
            section: .preview(of: tab),
            order: 100,
            title: { "" },
            // Live: the theme follows its sliders while dragged; the animated background, the snow
            // and the edge bands are shown as in a chat (U6, U7).
            kind: .preview(.miniChat(PGAppearancePreview.configuration(scope: "appearance.theme", overlays: true, content: { _ in
                return PGAppearancePreview.sampleContent()
            })))
        ))

        let main = PGMenuSectionID.main(of: tab)
        PGMenuRegistry.register(PGMenuRow(id: "appearance.theme.amoled", section: main, order: 100, title: { PGStrings.Appearance.Theme.amoled }, subtitle: { PGStrings.Appearance.Theme.amoledInfo }, kind: .toggle(.global(PGAppearanceSettings.amoled)), searchKeywords: { [PGStrings.Appearance.Theme.amoledKeywords] }))
        PGMenuRegistry.register(PGMenuRow(id: "appearance.theme.amoledKeyboard", section: main, order: 200, title: { PGStrings.Appearance.Theme.amoledKeyboard }, subtitle: { PGStrings.Appearance.Theme.amoledKeyboardInfo }, kind: .toggle(.global(PGAppearanceSettings.amoledKeyboard))))
        PGMenuRegistry.register(PGMenuRow(id: "appearance.theme.hideSeparators", section: main, order: 300, title: { PGStrings.Appearance.Theme.hideSeparators }, kind: .toggle(.global(PGAppearanceSettings.hideSeparators))))
        PGMenuRegistry.register(PGMenuRow(id: "appearance.theme.nameSaturation", section: main, order: 400, title: { PGStrings.Appearance.Theme.nameSaturation }, subtitle: { PGStrings.Appearance.Theme.nameSaturationInfo }, kind: .slider(.global(PGAppearanceSettings.nameColorSaturation), range: 0.0 ... 100.0, step: 5.0, format: PGAppearanceMenu.percent)))

        // «Затемнение краёв» (one group since 2026-10-27): the kind of band, then only what it uses.
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGAppearanceMenu.themeEdges, screen: .tab(tab), order: 400, header: { PGStrings.Appearance.Edges.header }, footer: { _ in PGStrings.Appearance.Edges.footer }))
        let edgeStyle: () -> PGEdgeStyle = { PGEdgeStyle(rawValue: PGAppearanceSettings.edgeStyle.value) ?? .off }
        let edgesOn: (PGMenuContext) -> Bool = { _ in edgeStyle() != .off }
        PGMenuRegistry.register(PGMenuRow(id: "appearance.edges.style", section: PGAppearanceMenu.themeEdges, order: 100, title: { PGStrings.Appearance.Edges.header }, kind: .discreteChoice(.global(PGAppearanceSettings.edgeStyle), options: [
            PGMenuChoiceOption(value: PGEdgeStyle.off.rawValue, title: { PGStrings.Appearance.Edges.styleOff }),
            PGMenuChoiceOption(value: PGEdgeStyle.blur.rawValue, title: { PGStrings.Appearance.Edges.styleBlur }),
            PGMenuChoiceOption(value: PGEdgeStyle.gradient.rawValue, title: { PGStrings.Appearance.Edges.styleGradient })
        ]), searchKeywords: { [PGStrings.Appearance.Edges.keywords] }))
        PGMenuRegistry.register(PGMenuRow(id: "appearance.edges.intensity", section: PGAppearanceMenu.themeEdges, order: 200, title: { PGStrings.Appearance.Edges.intensity }, kind: .slider(.global(PGAppearanceSettings.edgeIntensity), range: 0.0 ... 100.0, step: 5.0, format: PGAppearanceMenu.percent), isVisible: edgesOn))
        PGMenuRegistry.register(PGMenuRow(id: "appearance.edges.size", section: PGAppearanceMenu.themeEdges, order: 300, title: { PGStrings.Appearance.Edges.size }, kind: .slider(.global(PGAppearanceSettings.edgeSize), range: PGEdgeStyle.sizeRange, step: 4.0, format: PGAppearanceMenu.points), isVisible: edgesOn))
        PGMenuRegistry.register(PGMenuRow(id: "appearance.edges.color", section: PGAppearanceMenu.themeEdges, order: 400, title: { PGStrings.Appearance.Edges.color }, kind: .action({ context in
            // The picker starts where the old rows did: the bar's color for the blur, the accent for the gradient.
            let fallback = edgeStyle() == .gradient ? context.presentationData.theme.list.itemAccentColor : context.presentationData.theme.rootController.navigationBar.opaqueBackgroundColor
            PGColorPicker.present(context: context, setting: PGAppearanceSettings.edgeColor, fallback: fallback)
        }), isVisible: edgesOn, label: { _ in PGAppearanceMenu.colorLabel(PGAppearanceSettings.edgeColor) }))
        // Back to «Automatic» (the bar's color, following the theme) once a color was chosen.
        PGMenuRegistry.register(PGMenuRow(id: "appearance.edges.resetColor", section: PGAppearanceMenu.themeEdges, order: 450, title: { PGStrings.Appearance.Edges.resetColor }, kind: .action({ _ in
            PGAppearanceSettings.edgeColor.reset()
        }), isVisible: { context in edgesOn(context) && !PGAppearanceSettings.edgeColor.value.isEmpty }, isDestructive: true))
        PGMenuRegistry.register(PGMenuRow(id: "appearance.edges.hideInChatList", section: PGAppearanceMenu.themeEdges, order: 500, title: { PGStrings.Appearance.Edges.hideInChatList }, kind: .toggle(.global(PGAppearanceSettings.edgeHideInChatList)), isVisible: { _ in edgeStyle() == .gradient }))

        // Animated chat background.
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGAppearanceMenu.themeBackground, screen: .tab(tab), order: 500, header: { PGStrings.Appearance.Background.chatHeader }, footer: { _ in PGStrings.Appearance.Background.footer }))
        PGAppearanceMenu.registerBackgroundRows(kind: .chat, section: PGAppearanceMenu.themeBackground, idPrefix: "appearance.chatBackground")

        // Snowfall.
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGAppearanceMenu.themeSnow, screen: .tab(tab), order: 600, header: { PGStrings.Appearance.Snow.header }, footer: { _ in
            // Says so when the system is what stops the snow right now (the switch alone looked broken).
            if PGAppearanceSettings.snow.value && PGSystemState.current {
                return PGStrings.Appearance.Snow.footer + "\n\n" + PGStrings.Appearance.Snow.pausedNow
            }
            return PGStrings.Appearance.Snow.footer
        }))
        let snowOn: (PGMenuContext) -> Bool = { _ in PGAppearanceSettings.snow.value }
        PGMenuRegistry.register(PGMenuRow(id: "appearance.snow.enabled", section: PGAppearanceMenu.themeSnow, order: 100, title: { PGStrings.Appearance.Snow.enabled }, kind: .toggle(.global(PGAppearanceSettings.snow)), searchKeywords: { [PGStrings.Appearance.Snow.keywords] }))
        PGMenuRegistry.register(PGMenuRow(id: "appearance.snow.style", section: PGAppearanceMenu.themeSnow, order: 200, title: { PGStrings.Appearance.Snow.style }, kind: .choice(.global(PGAppearanceSettings.snowStyle), options: [
            PGMenuChoiceOption(value: PGSnowStyle.snow.rawValue, title: { PGStrings.Appearance.Snow.styleSnow }),
            PGMenuChoiceOption(value: PGSnowStyle.lightning.rawValue, title: { PGStrings.Appearance.Snow.styleLightning })
        ]), isVisible: snowOn))
        PGMenuRegistry.register(PGMenuRow(id: "appearance.snow.intensity", section: PGAppearanceMenu.themeSnow, order: 300, title: { PGStrings.Appearance.Snow.intensity }, kind: .slider(.global(PGAppearanceSettings.snowIntensity), range: 10.0 ... 100.0, step: 5.0, format: PGAppearanceMenu.percent), isVisible: snowOn))
        PGMenuRegistry.register(PGMenuRow(id: "appearance.snow.hideInChats", section: PGAppearanceMenu.themeSnow, order: 400, title: { PGStrings.Appearance.Snow.hideInChats }, kind: .toggle(.global(PGAppearanceSettings.snowHideInChats)), isVisible: snowOn))
    }

    /// Rows of an animated background: on/off (once a file exists), pick, opacity, delete.
    private static func registerBackgroundRows(kind: PGAnimatedBackgroundKind, section: PGMenuSectionID, idPrefix: String) {
        let hasFile: (PGMenuContext) -> Bool = { _ in kind.versionSetting.value != 0 }
        PGMenuRegistry.register(PGMenuRow(id: "\(idPrefix).enabled", section: section, order: 100, title: { PGStrings.Appearance.Background.enabled }, kind: .toggle(.global(kind.enabledSetting)), isVisible: hasFile))
        PGMenuRegistry.register(PGMenuRow(id: "\(idPrefix).pick", section: section, order: 200, title: { PGStrings.Appearance.Background.pick }, subtitle: { PGStrings.Appearance.Background.pickInfo }, kind: .action({ context in
            PGPickers.pickBackground(context: context, kind: kind)
        }), searchKeywords: { [PGStrings.Appearance.Background.keywords] }, label: { _ in
            return kind.versionSetting.value != 0 ? PGStrings.Appearance.Background.isSet : PGStrings.Appearance.Background.notSet
        }))
        PGMenuRegistry.register(PGMenuRow(id: "\(idPrefix).opacity", section: section, order: 300, title: { PGStrings.Appearance.Background.opacity }, kind: .slider(.global(kind.opacitySetting), range: 5.0 ... 100.0, step: 5.0, format: PGAppearanceMenu.percent), isVisible: hasFile))
        PGMenuRegistry.register(PGMenuRow(id: "\(idPrefix).remove", section: section, order: 400, title: { PGStrings.Appearance.Background.remove }, kind: .action({ _ in
            PGAnimatedBackgrounds.remove(kind)
        }), isVisible: hasFile, isDestructive: true))
    }

    // MARK: «Профиль»

    private static func registerProfile() {
        let tab = PGMenuTabID.appearanceProfileSettings
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGAppearanceMenu.profileInfo, screen: .tab(tab), order: 300, header: { PGStrings.Appearance.Profile.header }, footer: { _ in PGStrings.Appearance.Profile.footer }))
        let rows: [(String, () -> String, (() -> String)?, PGSetting<Bool>)] = [
            ("appearance.profile.showId", { PGStrings.Appearance.Profile.showId }, nil, PGAppearanceSettings.profileShowId),
            ("appearance.profile.showDataCenter", { PGStrings.Appearance.Profile.showDataCenter }, { PGStrings.Appearance.Profile.showDataCenterInfo }, PGAppearanceSettings.profileShowDataCenter),
            ("appearance.profile.showDates", { PGStrings.Appearance.Profile.showDates }, { PGStrings.Appearance.Profile.showDatesInfo }, PGAppearanceSettings.profileShowDates),
            ("appearance.profile.hideDescription", { PGStrings.Appearance.Profile.hideDescription }, nil, PGAppearanceSettings.profileHideDescription),
            ("appearance.profile.hideShareButton", { PGStrings.Appearance.Profile.hideShareButton }, nil, PGAppearanceSettings.profileHideShareButton),
            ("appearance.profile.hideStarRating", { PGStrings.Appearance.Profile.hideStarRating }, nil, PGAppearanceSettings.profileHideStarRating)
        ]
        var order = 100
        for (id, title, subtitle, setting) in rows {
            PGMenuRegistry.register(PGMenuRow(id: id, section: PGAppearanceMenu.profileInfo, order: order, title: title, subtitle: subtitle, kind: .toggle(.global(setting))))
            order += 100
        }

        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: PGAppearanceMenu.profileBackground, screen: .tab(tab), order: 400, header: { PGStrings.Appearance.Background.profileHeader }, footer: { _ in PGStrings.Appearance.Background.profileFooter }))
        PGAppearanceMenu.registerBackgroundRows(kind: .profile, section: PGAppearanceMenu.profileBackground, idPrefix: "appearance.profileBackground")
    }
}
