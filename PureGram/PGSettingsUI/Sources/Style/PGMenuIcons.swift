import Foundation
import UIKit
import Display
import AppBundle
import TelegramPresentationData

// Owner's decision (2026-10-21): line template glyphs, 24 pt in a 26 pt zone, no tiles, no glow,
// brightness 83 % on the mock-up scale. Every menu glyph is tinted by this one function.
public func pgMenuIconColor(theme: PresentationTheme) -> UIColor {
    if theme.overallDarkAppearance {
        return UIColor(rgb: 0xE3E3E8)
    } else {
        return UIColor(rgb: 0xB6B6BD)
    }
}

/// PureGram's mark, the letter of the app icon alone, as a 64 pt template in this module's asset
/// catalog (`Assets/PGSettingsUI.xcassets`).
private let pgHeaderMarkName = "PGSettingsUI/HeaderMark"

/// Side of the root header's mark.
let pgSettingsHeaderMarkSide: CGFloat = 64.0

private let pgMenuIconSize = CGSize(width: 24.0, height: 24.0)

/// Main-thread cache: menu screens are rebuilt on every settings change, and a fresh UIImage per
/// rebuild would make ItemList re-apply every icon (it compares images by identity).
private final class PGMenuIconCache {
    static let shared = PGMenuIconCache()

    private var images: [String: UIImage] = [:]
    // The tile is asked for by Telegram's Settings, which may build its rows off the main thread:
    // static lets are initialized once and thread-safely.
    private static let tile: UIImage? = pgRenderSettingsTile()

    func image(for icon: PGMenuIcon, color: UIColor) -> UIImage? {
        assert(Thread.isMainThread)
        let key = "\(icon)|\(color.pgHexKey)"
        if let image = self.images[key] {
            return image
        }
        guard let image = pgRenderMenuIcon(icon, color: color) else {
            return nil
        }
        self.images[key] = image
        return image
    }

    func settingsTile() -> UIImage? {
        return PGMenuIconCache.tile
    }

    func mark(color: UIColor) -> UIImage? {
        assert(Thread.isMainThread)
        let key = "headerMark|\(color.pgHexKey)"
        if let image = self.images[key] {
            return image
        }
        guard let image = pgRenderHeaderMark(color: color) else {
            return nil
        }
        self.images[key] = image
        return image
    }
}

private extension UIColor {
    var pgHexKey: String {
        var red: CGFloat = 0.0
        var green: CGFloat = 0.0
        var blue: CGFloat = 0.0
        var alpha: CGFloat = 0.0
        self.getRed(&red, green: &green, blue: &blue, alpha: &alpha)
        return String(format: "%02x%02x%02x%02x", Int(red * 255.0), Int(green * 255.0), Int(blue * 255.0), Int(alpha * 255.0))
    }
}

/// Glyph for a menu row, 24 pt, tinted with `pgMenuIconColor(theme:)`.
public func pgMenuIcon(_ icon: PGMenuIcon, theme: PresentationTheme) -> UIImage? {
    return PGMenuIconCache.shared.image(for: icon, color: pgMenuIconColor(theme: theme))
}

/// Same glyph tinted with an arbitrary color (accent marks in previews).
func pgMenuIcon(_ icon: PGMenuIcon, color: UIColor) -> UIImage? {
    return PGMenuIconCache.shared.image(for: icon, color: color)
}

/// The «PureGram» row in Telegram's Settings: the standard 30 pt tile, like its neighbours.
public func pgSettingsTileIcon() -> UIImage? {
    return PGMenuIconCache.shared.settingsTile()
}

/// The mark in the root header: the plain letter (no tile, gradient or corners), 64 pt, in the
/// theme's primary text color so it reads on light and dark backgrounds.
func pgSettingsHeaderMark(theme: PresentationTheme) -> UIImage? {
    return PGMenuIconCache.shared.mark(color: theme.list.itemPrimaryTextColor)
}

private func pgRenderMenuIcon(_ icon: PGMenuIcon, color: UIColor) -> UIImage? {
    let tinted: UIImage?
    switch icon {
    case let .bundle(name):
        tinted = generateTintedImage(image: UIImage(bundleImageName: name), color: color)
    case let .system(name):
        let configuration = UIImage.SymbolConfiguration(pointSize: 18.0, weight: .regular)
        tinted = UIImage(systemName: name, withConfiguration: configuration)?.withTintColor(color, renderingMode: .alwaysOriginal)
    case .mark:
        tinted = generateTintedImage(image: UIImage(bundleImageName: pgHeaderMarkName), color: color)
    }
    guard let tinted else {
        return nil
    }
    if tinted.size == pgMenuIconSize {
        return tinted
    }
    // Aspect-fit into the 24 pt canvas so every row's glyph sits on the same grid.
    let scale = min(pgMenuIconSize.width / max(1.0, tinted.size.width), pgMenuIconSize.height / max(1.0, tinted.size.height), 1.0)
    let fittedSize = CGSize(width: floor(tinted.size.width * scale), height: floor(tinted.size.height * scale))
    let renderer = UIGraphicsImageRenderer(size: pgMenuIconSize)
    return renderer.image { _ in
        tinted.draw(in: CGRect(origin: CGPoint(x: floor((pgMenuIconSize.width - fittedSize.width) / 2.0), y: floor((pgMenuIconSize.height - fittedSize.height) / 2.0)), size: fittedSize))
    }
}

/// Name of the «PureGram» row's tile in this module's asset catalog: the white letter on black, the
/// same black-and-white mark as in the root header.
private let pgSettingsTileName = "PGSettingsUI/SettingsTile"

private func pgRenderHeaderMark(color: UIColor) -> UIImage? {
    return generateTintedImage(image: UIImage(bundleImageName: pgHeaderMarkName), color: color)
}

private func pgRenderSettingsTile() -> UIImage? {
    // 30 pt, corner radius 8, like its neighbours, but without their gloss: PureGram's mark is flat
    // black and white everywhere.
    guard let image = UIImage(bundleImageName: pgSettingsTileName) else {
        return nil
    }
    let size = CGSize(width: 30.0, height: 30.0)
    return UIGraphicsImageRenderer(size: size).image { _ in
        let bounds = CGRect(origin: CGPoint(), size: size)
        UIBezierPath(roundedRect: bounds, cornerRadius: 8.0).addClip()
        image.draw(in: bounds)
    }
}
