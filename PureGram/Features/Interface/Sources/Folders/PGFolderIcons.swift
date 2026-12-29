import Foundation
import UIKit
import ComponentFlow
import Display
import ChatListTitleView
import TelegramCore

enum PGFolderIcon: Equatable {
    case symbol(String)
    case emoji(String)
    case picture(String)

    init?(stored: String) {
        guard let separator = stored.firstIndex(of: ":") else {
            return nil
        }
        let value = String(stored[stored.index(after: separator)...])
        if value.isEmpty {
            return nil
        }
        switch stored[..<separator] {
        case "symbol":
            self = .symbol(value)
        case "emoji":
            self = .emoji(value)
        case "picture":
            self = .picture(value)
        default:
            return nil
        }
    }

    var stored: String {
        switch self {
        case let .symbol(value):
            return "symbol:" + value
        case let .emoji(value):
            return "emoji:" + value
        case let .picture(value):
            return "picture:" + value
        }
    }
}

/// The icons of folder tabs. Main thread.
enum PGFolderIcons {
    static let side: CGFloat = 20.0
    static let picturePixelSize = 60

    static let symbols: [String] = [
        "bubble.left.and.bubble.right.fill", "person.fill", "person.2.fill", "person.3.fill", "megaphone.fill", "bell.fill",
        "star.fill", "heart.fill", "flame.fill", "bolt.fill", "sparkles", "crown.fill",
        "briefcase.fill", "building.2.fill", "graduationcap.fill", "book.fill", "newspaper.fill", "envelope.fill",
        "calendar", "clock.fill", "pin.fill", "tag.fill", "flag.fill", "bookmark.fill",
        "house.fill", "cart.fill", "bag.fill", "creditcard.fill", "bitcoinsign.circle.fill", "chart.line.uptrend.xyaxis",
        "gamecontroller.fill", "sportscourt.fill", "figure.walk", "music.note", "headphones", "film.fill",
        "camera.fill", "photo.fill", "paintbrush.fill", "theatermasks.fill", "gift.fill", "fork.knife",
        "airplane", "car.fill", "map.fill", "globe", "pawprint.fill", "leaf.fill",
        "sun.max.fill", "moon.fill", "cloud.fill", "snowflake", "drop.fill", "cross.case.fill",
        "laptopcomputer", "desktopcomputer", "cpu", "terminal.fill", "server.rack", "wrench.and.screwdriver.fill",
        "lock.fill", "key.fill", "shield.fill", "eye.slash.fill", "archivebox.fill", "folder.fill",
        "tray.full.fill", "questionmark.circle.fill", "exclamationmark.triangle.fill", "lightbulb.fill", "puzzlepiece.fill", "infinity"
    ]

    private static var cache: [String: UIImage] = [:]

    static func key(account: AccountRecordId, folderId: Int32) -> String {
        return "\(account.int64).\(folderId)"
    }

    static func icon(account: AccountRecordId, folderId: Int32) -> PGFolderIcon? {
        return InterfaceSettings.folderIcons.value[PGFolderIcons.key(account: account, folderId: folderId)].flatMap(PGFolderIcon.init(stored:))
    }

    static func set(_ icon: PGFolderIcon?, account: AccountRecordId, folderId: Int32) {
        var icons = InterfaceSettings.folderIcons.value
        let previous = PGFolderIcons.icon(account: account, folderId: folderId)
        icons[PGFolderIcons.key(account: account, folderId: folderId)] = icon?.stored
        InterfaceSettings.folderIcons.set(icons)
        if case let .picture(name) = previous, previous != icon, let path = PGFolderIcons.path(name) {
            PGFolderIcons.cache.removeValue(forKey: PGFolderIcon.picture(name).stored)
            try? FileManager.default.removeItem(atPath: path)
        }
    }

    static func images(_ stored: [String: String], account: AccountRecordId) -> [Int32: UIImage] {
        if stored.isEmpty {
            return [:]
        }
        let prefix = "\(account.int64)."
        var result: [Int32: UIImage] = [:]
        for (key, value) in stored where key.hasPrefix(prefix) {
            if let folderId = Int32(key.dropFirst(prefix.count)), let icon = PGFolderIcon(stored: value) {
                result[folderId] = PGFolderIcons.image(icon)
            }
        }
        return result
    }

    static func image(_ icon: PGFolderIcon) -> UIImage? {
        if let image = PGFolderIcons.cache[icon.stored] {
            return image
        }
        let image: UIImage?
        switch icon {
        case let .symbol(name):
            image = UIImage(systemName: name, withConfiguration: UIImage.SymbolConfiguration(pointSize: 15.0, weight: .medium))?.withRenderingMode(.alwaysTemplate)
        case let .emoji(text):
            image = PGFolderIcons.emojiImage(text)
        case let .picture(name):
            image = PGFolderIcons.path(name).flatMap { UIImage(contentsOfFile: $0) }.flatMap { PGFolderIcons.rounded($0) }
        }
        PGFolderIcons.cache[icon.stored] = image
        return image
    }

    /// Any thread. The name of the stored file.
    static func store(_ image: UIImage) -> String? {
        let name = UUID().uuidString + ".png"
        guard let path = PGFolderIcons.path(name), let data = image.pngData(), (try? data.write(to: URL(fileURLWithPath: path), options: .atomic)) != nil else {
            return nil
        }
        return name
    }

    private static func path(_ name: String) -> String? {
        return pgInterfaceDirectory("folderIcons").map { ($0 as NSString).appendingPathComponent((name as NSString).lastPathComponent) }
    }

    private static func emojiImage(_ text: String) -> UIImage? {
        let string = NSAttributedString(string: text, attributes: [.font: UIFont.systemFont(ofSize: 16.0)])
        let bounds = string.boundingRect(with: CGSize(width: 100.0, height: 100.0), options: .usesLineFragmentOrigin, context: nil)
        let size = CGSize(width: max(PGFolderIcons.side, ceil(bounds.width)), height: PGFolderIcons.side)
        return UIGraphicsImageRenderer(size: size).image { _ in
            string.draw(at: CGPoint(x: (size.width - bounds.width) * 0.5, y: (size.height - bounds.height) * 0.5))
        }.withRenderingMode(.alwaysOriginal)
    }

    private static func rounded(_ image: UIImage) -> UIImage? {
        guard image.size.width > 0.0, image.size.height > 0.0 else {
            return nil
        }
        let bounds = CGRect(origin: CGPoint(), size: CGSize(width: PGFolderIcons.side, height: PGFolderIcons.side))
        return UIGraphicsImageRenderer(bounds: bounds).image { _ in
            UIBezierPath(roundedRect: bounds, cornerRadius: 5.0).addClip()
            image.draw(in: image.size.aspectFilled(bounds.size).centered(in: bounds))
        }.withRenderingMode(.alwaysOriginal)
    }
}
