import Foundation
import PGCore

/// The masks that ship with the app. They are ordinary manifests rendered by the same engine as
/// catalog and own masks (one code path), and they never touch the disk or the network.
enum PGBuiltInMasks {
    static let ids: [String] = [
        "autoBlur", "pixelate", "heavyFaceBlur", "backgroundBlur",
        "colorNoir", "sepiaVintage", "chrome", "fade", "warmTone", "coldTone",
        "emojiFire", "emojiSkull", "emojiGhost", "emojiAlien", "emojiClown", "emojiRobot", "emojiCool"
    ]

    static func manifest(id: String) -> PGMaskManifest? {
        let effects: [PGMaskEffect]
        switch id {
        case "autoBlur":
            effects = [PGMaskEffect.filter("blur.gaussianFace", params: ["radius": .number(28.0)])]
        case "heavyFaceBlur":
            effects = [PGMaskEffect.filter("blur.gaussianFace", params: ["radius": .number(45.0)])]
        case "pixelate":
            effects = [PGMaskEffect.filter("blur.pixelFace", params: ["scale": .number(24.0)])]
        case "backgroundBlur":
            effects = [PGMaskEffect.filter("blur.background", params: ["radius": .number(18.0)])]
        case "colorNoir":
            effects = [PGMaskEffect(type: .colorFilter, preset: .noir)]
        case "sepiaVintage":
            effects = [PGMaskEffect(type: .colorFilter, preset: .sepia)]
        case "chrome":
            effects = [PGMaskEffect(type: .colorFilter, preset: .chrome)]
        case "fade":
            effects = [PGMaskEffect(type: .colorFilter, preset: .fade)]
        case "warmTone":
            effects = [PGMaskEffect(type: .colorFilter, preset: .warm)]
        case "coldTone":
            effects = [PGMaskEffect(type: .colorFilter, preset: .cold)]
        default:
            guard let emoji = PGBuiltInMasks.emoji(id: id) else {
                return nil
            }
            effects = [PGMaskEffect(type: .emojiHead, emoji: emoji)]
        }
        return PGMaskManifest(id: id, name: [:], effects: effects)
    }

    /// Glyph of the mask's chip.
    static func glyph(id: String) -> String {
        if let emoji = PGBuiltInMasks.emoji(id: id) {
            return emoji
        }
        switch id {
        case "autoBlur", "heavyFaceBlur":
            return "🌫"
        case "pixelate":
            return "🟪"
        case "backgroundBlur":
            return "🧍"
        case "colorNoir":
            return "⚫️"
        case "sepiaVintage":
            return "🟤"
        case "chrome":
            return "💿"
        case "fade":
            return "🌁"
        case "warmTone":
            return "🌅"
        case "coldTone":
            return "🧊"
        default:
            return "🎭"
        }
    }

    private static func emoji(id: String) -> String? {
        switch id {
        case "emojiFire":
            return "🔥"
        case "emojiSkull":
            return "💀"
        case "emojiGhost":
            return "👻"
        case "emojiAlien":
            return "👽"
        case "emojiClown":
            return "🤡"
        case "emojiRobot":
            return "🤖"
        case "emojiCool":
            return "😎"
        default:
            return nil
        }
    }

    static func title(id: String) -> String {
        switch id {
        case "autoBlur":
            return PGStrings.CameraMasks.BuiltIn.autoBlur
        case "heavyFaceBlur":
            return PGStrings.CameraMasks.BuiltIn.heavyFaceBlur
        case "pixelate":
            return PGStrings.CameraMasks.BuiltIn.pixelate
        case "backgroundBlur":
            return PGStrings.CameraMasks.BuiltIn.backgroundBlur
        case "colorNoir":
            return PGStrings.CameraMasks.BuiltIn.colorNoir
        case "sepiaVintage":
            return PGStrings.CameraMasks.BuiltIn.sepiaVintage
        case "chrome":
            return PGStrings.CameraMasks.BuiltIn.chrome
        case "fade":
            return PGStrings.CameraMasks.BuiltIn.fade
        case "warmTone":
            return PGStrings.CameraMasks.BuiltIn.warmTone
        case "coldTone":
            return PGStrings.CameraMasks.BuiltIn.coldTone
        case "emojiFire":
            return PGStrings.CameraMasks.BuiltIn.emojiFire
        case "emojiSkull":
            return PGStrings.CameraMasks.BuiltIn.emojiSkull
        case "emojiGhost":
            return PGStrings.CameraMasks.BuiltIn.emojiGhost
        case "emojiAlien":
            return PGStrings.CameraMasks.BuiltIn.emojiAlien
        case "emojiClown":
            return PGStrings.CameraMasks.BuiltIn.emojiClown
        case "emojiRobot":
            return PGStrings.CameraMasks.BuiltIn.emojiRobot
        case "emojiCool":
            return PGStrings.CameraMasks.BuiltIn.emojiCool
        default:
            return id
        }
    }
}
