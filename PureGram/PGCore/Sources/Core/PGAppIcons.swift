import Foundation

/// PureGram's own app icons, in the order Appearance shows them. An identifier is at once the name
/// of the icon set (Telegram/Telegram-iOS/PureGramAppIcon.xcassets) and the identifier iOS knows the
/// alternate icon by; the default one is the catalog's primary icon.
public enum PGAppIcons {
    /// The icon the app is installed with (`PureGramAppIcon.xcassets`).
    public static let defaultName = "PureGramIcon"

    public static let names: [String] = [
        PGAppIcons.defaultName,
        "PureGradientIcon",
        "PureBlueIcon",
        "PureBlackIcon",
        "PureWhiteIcon",
        "PureSkyIcon",
        "PureVioletIcon",
        "PureGreenIcon",
        "PureCoralIcon",
        "PureLimeIcon",
        "PureCreamIcon",
        "PureNeonIcon",
        "PureRoseIcon",
        "PureSteelIcon",
        "PureOnyxIcon",
        "PureGoldIcon",
        "PureCopperIcon",
        "PureChromeIcon",
        "PureFrostIcon",
        "PureJadeIcon",
        "PurePorcelainIcon",
        "PureAuroraIcon"
    ]

    /// The picture of an icon for the app's own screens: a file at the bundle root
    /// (Features/Interface/Assets/AppIconPreviews).
    public static func previewName(_ name: String) -> String {
        return name + "Preview"
    }

    /// The name under the picture; nil for an icon that is not PureGram's.
    public static func title(_ name: String) -> String? {
        switch name {
        case PGAppIcons.defaultName:
            return PGStrings.Interface.AppIcons.pureGram
        case "PureGradientIcon":
            return PGStrings.Interface.AppIcons.gradient
        case "PureBlueIcon":
            return PGStrings.Interface.AppIcons.blue
        case "PureBlackIcon":
            return PGStrings.Interface.AppIcons.black
        case "PureWhiteIcon":
            return PGStrings.Interface.AppIcons.white
        case "PureSkyIcon":
            return PGStrings.Interface.AppIcons.sky
        case "PureVioletIcon":
            return PGStrings.Interface.AppIcons.violet
        case "PureGreenIcon":
            return PGStrings.Interface.AppIcons.green
        case "PureCoralIcon":
            return PGStrings.Interface.AppIcons.coral
        case "PureLimeIcon":
            return PGStrings.Interface.AppIcons.lime
        case "PureCreamIcon":
            return PGStrings.Interface.AppIcons.cream
        case "PureNeonIcon":
            return PGStrings.Interface.AppIcons.neon
        case "PureRoseIcon":
            return PGStrings.Interface.AppIcons.rose
        case "PureSteelIcon":
            return PGStrings.Interface.AppIcons.steel
        case "PureOnyxIcon":
            return PGStrings.Interface.AppIcons.onyx
        case "PureGoldIcon":
            return PGStrings.Interface.AppIcons.gold
        case "PureCopperIcon":
            return PGStrings.Interface.AppIcons.copper
        case "PureChromeIcon":
            return PGStrings.Interface.AppIcons.chrome
        case "PureFrostIcon":
            return PGStrings.Interface.AppIcons.frost
        case "PureJadeIcon":
            return PGStrings.Interface.AppIcons.jade
        case "PurePorcelainIcon":
            return PGStrings.Interface.AppIcons.porcelain
        case "PureAuroraIcon":
            return PGStrings.Interface.AppIcons.aurora
        default:
            return nil
        }
    }
}
