import Foundation

/// «Скругление углов» of avatars: one value instead of «Квадратные аватары» + «Уровень» (owner,
/// 2026-10-27). "0" is Telegram's circle, "25"…"100" how far the shape goes from a circle towards a
/// square ("100" — square with slightly rounded corners). Foundation only: host-tested.
enum PGAvatarCorners {
    static let round = "0"
    static let options = ["0", "25", "50", "75", "100"]

    /// 0…1: how far from a circle; 0 for a circle and for anything unknown.
    static func squareness(_ value: String) -> Double {
        guard let number = Double(value) else {
            return 0.0
        }
        return max(0.0, min(1.0, number / 100.0))
    }

    static func isSquare(_ value: String) -> Bool {
        return PGAvatarCorners.squareness(value) > 0.0
    }
}
