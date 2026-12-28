import Foundation

/// «Автоочистка»: entries older than this are removed (with the kept messages themselves).
/// An age limit, not a timer: checked per account when the app returns to the foreground.
public enum PGAntiDeleteRetention: String, CaseIterable {
    case never
    case day
    case week
    case month
    case quarter
    case year

    public init(settingValue: String) {
        self = PGAntiDeleteRetention(rawValue: settingValue) ?? .never
    }

    /// Maximum age in seconds; nil keeps everything.
    public var maximumAge: Int32? {
        switch self {
        case .never:
            return nil
        case .day:
            return 24 * 60 * 60
        case .week:
            return 7 * 24 * 60 * 60
        case .month:
            return 30 * 24 * 60 * 60
        case .quarter:
            return 91 * 24 * 60 * 60
        case .year:
            return 365 * 24 * 60 * 60
        }
    }

    /// Entries with a time before this are removed; nil = nothing to remove.
    public func cutoff(now: Int32) -> Int32? {
        guard let maximumAge = self.maximumAge else {
            return nil
        }
        return now - maximumAge
    }
}
