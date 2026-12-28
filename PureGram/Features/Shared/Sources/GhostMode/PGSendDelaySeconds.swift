import Foundation

/// «Задержка» of the send delay: one value for every message since 2026-10-27 (owner: two sliders,
/// text and media, became one). Foundation only: host-tested.
public enum PGSendDelaySeconds {
    /// The server sends at once anything scheduled less than ~10 s ahead; 12 keeps a margin.
    public static let range: ClosedRange<Double> = 12.0 ... 180.0
    /// The larger of the two old defaults (text 12 s, media 20 s): nothing gets sent sooner.
    public static let defaultValue: Double = 20.0

    public static func clamped(_ value: Double) -> Double {
        if value.isNaN {
            return PGSendDelaySeconds.defaultValue
        }
        return min(PGSendDelaySeconds.range.upperBound, max(PGSendDelaySeconds.range.lowerBound, value))
    }
}
