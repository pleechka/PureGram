import Foundation
import PGCore

/// Every appearance setting of PureGram, declared once (FOUNDATION_SPEC §3.1). Kept in its own small
/// module (PGCore only) so the upstream modules that draw them — down to the bubble background, which
/// sits below TelegramCore — read the same registry the menu writes.
///
/// Cells and layout never read these one by one on their hot paths: they read the immutable
/// `PGAppearanceSnapshot.current`, rebuilt once per change.
public enum PGAppearanceSettings {
    // MARK: Font (applied at launch: upstream keeps fonts in file-scope constants)

    /// `PGFontFamily.rawValue`; "system" = Telegram's font. Or "custom:<file>" — a font the user
    /// added (owner 2026-10-27, `customFonts`). Any other value reads as "system".
    public static let fontFamily = PGSetting<String>("appearance.font.family", default: "system", flags: [.requiresRestart])
    /// Fonts the user added from Files, in the order added: "<file name>\t<family name>". The files
    /// live in the app's container (Application Support/puregram/appearance/userFonts).
    /// Not exported: the files stay on this device.
    public static let customFonts = PGSetting<[String]>("appearance.font.custom", default: [], flags: [.noExport])

    // MARK: Bubbles

    public static let bubbleEditor = PGSetting<Bool>("appearance.bubbles.editor", default: false)
    public static let bubbleIncomingRadius = PGSetting<Double>("appearance.bubbles.incomingRadius", default: 16.0)
    public static let bubbleOutgoingRadius = PGSetting<Double>("appearance.bubbles.outgoingRadius", default: 16.0)
    /// Horizontal text inset inside a bubble, pt.
    public static let bubblePadding = PGSetting<Double>("appearance.bubbles.padding", default: 11.0)
    /// Share of the upstream maximum bubble width, %.
    public static let bubbleWidth = PGSetting<Double>("appearance.bubbles.width", default: 100.0)
    public static let bubbleBackgroundOpacity = PGSetting<Double>("appearance.bubbles.backgroundOpacity", default: 100.0)
    public static let bubbleOutlineOpacity = PGSetting<Double>("appearance.bubbles.outlineOpacity", default: 0.0)
    /// pt, 0.5…3 in steps of 0.5 (OWN1108: the outline's thickness). 0.5 = Telegram's own hairline.
    public static let bubbleOutlineWidth = PGSetting<Double>("appearance.bubbles.outlineWidth", default: 0.5)
    /// "RRGGBB"; "" = the message's text color (as before OWN1108).
    public static let bubbleOutlineColor = PGSetting<String>("appearance.bubbles.outlineColor", default: "")
    /// `PGBubbleStyle.rawValue` (OWN1108): a solid fill, or liquid glass.
    public static let bubbleStyle = PGSetting<String>("appearance.bubbles.style", default: PGBubbleStyle.solid.rawValue)
    /// %, 0…100: how transparent liquid-glass bubbles are (owner 2026-11-09, «как тут крутая прозрачность»). 0 — frosted,
    /// coloured; 100 — clear glass with only a trace of the bubble's colour. From 70 the system's clear material.
    public static let bubbleGlassTransparency = PGSetting<Double>("appearance.bubbles.glassTransparency", default: 35.0)
    public static let bubbleHideTails = PGSetting<Bool>("appearance.bubbles.hideTails", default: false)

    // MARK: Checkmarks ("" = the theme's color)

    public static let readCheckColor = PGSetting<String>("appearance.checkmarks.readColor", default: "")
    public static let unreadCheckColor = PGSetting<String>("appearance.checkmarks.unreadColor", default: "")
    public static let unreadCheckSameAsRead = PGSetting<Bool>("appearance.checkmarks.unreadSameAsRead", default: false)
    public static let checkColorsInChatList = PGSetting<Bool>("appearance.checkmarks.inChatList", default: false)

    // MARK: Stickers

    /// %, 50…200 (bigger than 100 since 2026-10-27; a big sticker still fits the chat's width).
    public static let stickerSize = PGSetting<Double>("appearance.stickers.size", default: 100.0)
    public static let stickerHideTime = PGSetting<Bool>("appearance.stickers.hideTime", default: false)

    // MARK: Messages

    public static let wideChannelPosts = PGSetting<Bool>("appearance.messages.wideChannelPosts", default: false)
    public static let secondsInTime = PGSetting<Bool>("appearance.messages.secondsInTime", default: false)
    /// `PGHiddenReactions.rawValue` (one choice since 2026-10-27; replaced «…in chats» / «…in channels»).
    public static let hideReactions = PGSetting<String>("appearance.messages.hideReactions", default: PGHiddenReactions.off.rawValue)
    public static let hideEdited = PGSetting<Bool>("appearance.messages.hideEdited", default: false)
    public static let hideTime = PGSetting<Bool>("appearance.messages.hideTime", default: false)
    /// `PGHiddenFormatting.rawValue` (one choice since 2026-10-27; replaced «…incoming» / «…own»).
    public static let hideFormatting = PGSetting<String>("appearance.messages.hideFormatting", default: PGHiddenFormatting.off.rawValue)
    public static let hideChannelComments = PGSetting<Bool>("appearance.messages.hideChannelComments", default: false)
    public static let hideViewCounts = PGSetting<Bool>("appearance.messages.hideViewCounts", default: false)
    public static let colorSwatches = PGSetting<Bool>("appearance.messages.colorSwatches", default: false)
    public static let authorOnlineIndicator = PGSetting<Bool>("appearance.messages.authorOnline", default: false)
    public static let exactLastSeen = PGSetting<Bool>("appearance.messages.exactLastSeen", default: false)
    /// `PGTripleTapDelete.rawValue`.
    public static let tripleTapDelete = PGSetting<String>("appearance.messages.tripleTapDelete", default: "off")
    public static let noSelectionBlur = PGSetting<Bool>("appearance.messages.noSelectionBlur", default: false)

    // MARK: Chat top bar

    public static let hideBackButton = PGSetting<Bool>("appearance.chatTopBar.hideBackButton", default: false)
    public static let hideTitlePanel = PGSetting<Bool>("appearance.chatTopBar.hideTitle", default: false)
    public static let hideAvatar = PGSetting<Bool>("appearance.chatTopBar.hideAvatar", default: false)
    public static let hidePinnedMessages = PGSetting<Bool>("appearance.chatTopBar.hidePinned", default: false)

    // MARK: Theme

    public static let amoled = PGSetting<Bool>("appearance.theme.amoled", default: false)
    public static let amoledKeyboard = PGSetting<Bool>("appearance.theme.amoledKeyboard", default: false)
    public static let hideSeparators = PGSetting<Bool>("appearance.theme.hideSeparators", default: false)
    /// %, 0…100; 100 = the server's colors.
    public static let nameColorSaturation = PGSetting<Double>("appearance.theme.nameSaturation", default: 100.0)

    // MARK: Liquid Glass (OWN1108, back after 2026-10-27; a new prefix: `appearance.glass.*` is wiped by a migration)

    /// `PGGlassKind.rawValue`: the system's glass (iOS 26+) or Telegram's own. A glass view picks its
    /// implementation when it is made, so the change applies after a restart.
    public static let glassKind = PGSetting<String>("appearance.liquidGlass.kind", default: PGGlassKind.system.rawValue, flags: [.requiresRestart])
    /// On: the glass as the system draws it (Telegram's look). Off: `glassTransparency` applies.
    public static let glassFollowSystem = PGSetting<Bool>("appearance.liquidGlass.followSystem", default: true)
    /// %, 0…100; 50 = Telegram's own glass, 0 — nearly opaque, 100 — clear.
    public static let glassTransparency = PGSetting<Double>("appearance.liquidGlass.transparency", default: 50.0)
    // The rest of the glass (owner 2026-11-09: «полноценный цвет, закругление, абсолютно все»). All of it
    // applies only while «Как в системе» is off, to every glass view of the app (bars, buttons, the tab bar,
    // the message field), and at once: a glass view reads it on its next layout.
    /// `PGGlassStyle.rawValue`: the regular glass, or the clear one (iOS 26's `UIGlassEffect.Style.clear`).
    public static let glassStyle = PGSetting<String>("appearance.liquidGlass.style", default: PGGlassStyle.regular.rawValue)
    /// "RRGGBB"; "" = no colour of one's own.
    public static let glassTintColor = PGSetting<String>("appearance.liquidGlass.tintColor", default: "")
    /// %, 0…100: how strongly the colour tints the glass.
    public static let glassTintIntensity = PGSetting<Double>("appearance.liquidGlass.tintIntensity", default: 35.0)
    /// %, 0…100 of the rounding Telegram gives each glass view; 100 = as Telegram draws it, 0 = square corners.
    public static let glassCornerRadius = PGSetting<Double>("appearance.liquidGlass.cornerRadius", default: 100.0)
    /// pt, 0…20 (the system's glass only); 0 = the system's own blur.
    public static let glassBlur = PGSetting<Double>("appearance.liquidGlass.blur", default: 0.0)
    /// The glass answers a press (lifts and glows, `UIGlassEffect.isInteractive`).
    public static let glassInteractive = PGSetting<Bool>("appearance.liquidGlass.interactive", default: true)

    // MARK: Screen edges («Затемнение краёв»: one group since 2026-10-27 instead of blur + gradient)

    /// `PGEdgeStyle.rawValue`.
    public static let edgeStyle = PGSetting<String>("appearance.edges.style", default: PGEdgeStyle.off.rawValue)
    /// "" = automatic (the theme's background).
    public static let edgeColor = PGSetting<String>("appearance.edges.color", default: "")
    /// pt, `PGEdgeStyle.sizeRange`.
    public static let edgeSize = PGSetting<Double>("appearance.edges.size", default: PGEdgeStyle.defaultSize)
    /// %, 0…100.
    public static let edgeIntensity = PGSetting<Double>("appearance.edges.intensity", default: PGEdgeStyle.defaultIntensity)
    /// The gradient only (the blur is never drawn in the chat list).
    public static let edgeHideInChatList = PGSetting<Bool>("appearance.edges.hideInChatList", default: false)

    // MARK: Animated backgrounds (files live in the app container; settings keep only a version)

    public static let chatBackground = PGSetting<Bool>("appearance.chatBackground.enabled", default: false)
    public static let chatBackgroundOpacity = PGSetting<Double>("appearance.chatBackground.opacity", default: 30.0)
    /// Version of the converted file; 0 = none. Bumps on every new pick so players reload.
    public static let chatBackgroundVersion = PGSetting<Int>("appearance.chatBackground.version", default: 0, flags: [.noExport])
    public static let profileBackground = PGSetting<Bool>("appearance.profileBackground.enabled", default: false)
    public static let profileBackgroundOpacity = PGSetting<Double>("appearance.profileBackground.opacity", default: 50.0)
    public static let profileBackgroundVersion = PGSetting<Int>("appearance.profileBackground.version", default: 0, flags: [.noExport])

    // MARK: Snowfall (also the former «New Year» wallpaper effect)

    public static let snow = PGSetting<Bool>("appearance.snow.enabled", default: false)
    /// `PGSnowStyle.rawValue`.
    public static let snowStyle = PGSetting<String>("appearance.snow.style", default: "snow")
    /// %, 10…100.
    public static let snowIntensity = PGSetting<Double>("appearance.snow.intensity", default: 100.0)
    public static let snowHideInChats = PGSetting<Bool>("appearance.snow.hideInChats", default: false)

    // MARK: Profile

    /// On by default, as Swiftgram's `showProfileId` (W6-SGD, owner's decision 2026-10-29).
    public static let profileShowId = PGSetting<Bool>("appearance.profile.showId", default: true)
    public static let profileShowDataCenter = PGSetting<Bool>("appearance.profile.showDataCenter", default: false)
    /// On by default: Swiftgram's `showCreationDate` is on, and its «mutual contact» and «joined» rows
    /// have no switch at all (W6-SGD).
    public static let profileShowDates = PGSetting<Bool>("appearance.profile.showDates", default: true)
    public static let profileHideDescription = PGSetting<Bool>("appearance.profile.hideDescription", default: false)
    public static let profileHideShareButton = PGSetting<Bool>("appearance.profile.hideShareButton", default: false)
    public static let profileHideStarRating = PGSetting<Bool>("appearance.profile.hideStarRating", default: false)

    /// Touches every declaration so the registry knows them before export, search and migrations.
    public static func declare() {
        let _ = PGAppearanceSettings.fontFamily
        let _ = PGAppearanceSettings.customFonts
        let _ = PGAppearanceSettings.bubbleEditor
        let _ = PGAppearanceSettings.bubbleIncomingRadius
        let _ = PGAppearanceSettings.bubbleOutgoingRadius
        let _ = PGAppearanceSettings.bubblePadding
        let _ = PGAppearanceSettings.bubbleWidth
        let _ = PGAppearanceSettings.bubbleBackgroundOpacity
        let _ = PGAppearanceSettings.bubbleOutlineOpacity
        let _ = PGAppearanceSettings.bubbleOutlineWidth
        let _ = PGAppearanceSettings.bubbleOutlineColor
        let _ = PGAppearanceSettings.bubbleStyle
        let _ = PGAppearanceSettings.bubbleGlassTransparency
        let _ = PGAppearanceSettings.bubbleHideTails
        let _ = PGAppearanceSettings.readCheckColor
        let _ = PGAppearanceSettings.unreadCheckColor
        let _ = PGAppearanceSettings.unreadCheckSameAsRead
        let _ = PGAppearanceSettings.checkColorsInChatList
        let _ = PGAppearanceSettings.stickerSize
        let _ = PGAppearanceSettings.stickerHideTime
        let _ = PGAppearanceSettings.wideChannelPosts
        let _ = PGAppearanceSettings.secondsInTime
        let _ = PGAppearanceSettings.hideReactions
        let _ = PGAppearanceSettings.hideEdited
        let _ = PGAppearanceSettings.hideTime
        let _ = PGAppearanceSettings.hideFormatting
        let _ = PGAppearanceSettings.hideChannelComments
        let _ = PGAppearanceSettings.hideViewCounts
        let _ = PGAppearanceSettings.colorSwatches
        let _ = PGAppearanceSettings.authorOnlineIndicator
        let _ = PGAppearanceSettings.exactLastSeen
        let _ = PGAppearanceSettings.tripleTapDelete
        let _ = PGAppearanceSettings.noSelectionBlur
        let _ = PGAppearanceSettings.hideBackButton
        let _ = PGAppearanceSettings.hideTitlePanel
        let _ = PGAppearanceSettings.hideAvatar
        let _ = PGAppearanceSettings.hidePinnedMessages
        let _ = PGAppearanceSettings.amoled
        let _ = PGAppearanceSettings.amoledKeyboard
        let _ = PGAppearanceSettings.hideSeparators
        let _ = PGAppearanceSettings.nameColorSaturation
        let _ = PGAppearanceSettings.glassKind
        let _ = PGAppearanceSettings.glassFollowSystem
        let _ = PGAppearanceSettings.glassTransparency
        let _ = PGAppearanceSettings.glassStyle
        let _ = PGAppearanceSettings.glassTintColor
        let _ = PGAppearanceSettings.glassTintIntensity
        let _ = PGAppearanceSettings.glassCornerRadius
        let _ = PGAppearanceSettings.glassBlur
        let _ = PGAppearanceSettings.glassInteractive
        let _ = PGAppearanceSettings.edgeStyle
        let _ = PGAppearanceSettings.edgeColor
        let _ = PGAppearanceSettings.edgeSize
        let _ = PGAppearanceSettings.edgeIntensity
        let _ = PGAppearanceSettings.edgeHideInChatList
        let _ = PGAppearanceSettings.chatBackground
        let _ = PGAppearanceSettings.chatBackgroundOpacity
        let _ = PGAppearanceSettings.chatBackgroundVersion
        let _ = PGAppearanceSettings.profileBackground
        let _ = PGAppearanceSettings.profileBackgroundOpacity
        let _ = PGAppearanceSettings.profileBackgroundVersion
        let _ = PGAppearanceSettings.snow
        let _ = PGAppearanceSettings.snowStyle
        let _ = PGAppearanceSettings.snowIntensity
        let _ = PGAppearanceSettings.snowHideInChats
        let _ = PGAppearanceSettings.profileShowId
        let _ = PGAppearanceSettings.profileShowDataCenter
        let _ = PGAppearanceSettings.profileShowDates
        let _ = PGAppearanceSettings.profileHideDescription
        let _ = PGAppearanceSettings.profileHideShareButton
        let _ = PGAppearanceSettings.profileHideStarRating
    }
}

/// The fonts offered in the menu: the system font, its designs and families preinstalled in iOS 15+
/// (owner decision 2026-10-22: nothing bundled). Fonts the user adds are not cases here: they are
/// "custom:<file>" values of `appearance.font.family` (owner 2026-10-27). The raw values are stored in
/// `appearance.font.family`; any other value reads as `.system`.
public enum PGFontFamily: String, CaseIterable {
    /// Telegram's font (SF Pro): no substitution at all.
    case system
    // Designs of the system font.
    case rounded
    case serif
    case monospaced
    // Families preinstalled in iOS; the menu lists them in this order (with Cyrillic first).
    case helveticaNeue
    case arial
    case avenirNext
    case gillSans
    case trebuchet
    case verdana
    case georgia
    case timesNewRoman
    case palatino
    case baskerville
    case charter
    case cochin
    case hoeflerText
    case iowanOldStyle
    case rockwell
    case americanTypewriter
    case markerFelt
    case noteworthy
    case chalkboard
    case menlo
    case courierNew
    case futura
    case optima
    case didot
    case bodoni

    /// The stored value as a family; anything unknown (a removed font) is the system font.
    public static func resolved(_ rawValue: String) -> PGFontFamily {
        return PGFontFamily(rawValue: rawValue) ?? .system
    }
}

public enum PGTripleTapDelete: String {
    case off
    case local
    case everyone
}

public enum PGSnowStyle: String {
    case snow
    case lightning
}

/// How the bubbles of the bubble editor are filled (OWN1108).
public enum PGBubbleStyle: String {
    case solid
    /// Translucent over a blurred copy of the wallpaper, with a light rim.
    case glass
}

/// Which Liquid Glass draws the bars, buttons and fields (OWN1108). Only iOS 26+ has the system's.
public enum PGGlassKind: String {
    case system
    case telegram
}

/// The glass material while «Как в системе» is off (2026-11-09).
public enum PGGlassStyle: String {
    case regular
    /// Clearer, for glass over media (`UIGlassEffect.Style.clear`; Telegram's glass draws its clear kind).
    case clear
}

/// "RRGGBB" / "#RRGGBB" → 0xRRGGBB; nil for "" and anything malformed.
public func pgAppearanceParseColor(_ value: String) -> UInt32? {
    var text = value.trimmingCharacters(in: .whitespaces)
    if text.hasPrefix("#") {
        text.removeFirst()
    }
    if text.count != 6 {
        return nil
    }
    return UInt32(text, radix: 16)
}

/// 0xRRGGBB → "RRGGBB".
public func pgAppearanceColorString(_ rgb: UInt32) -> String {
    return String(format: "%06X", Int(rgb & 0xffffff))
}
