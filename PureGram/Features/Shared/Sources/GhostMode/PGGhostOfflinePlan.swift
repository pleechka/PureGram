import Foundation

/// When the offline guard looks at the account's status next: often right after the app connects or an "online"
/// was taken off, rarely once all is quiet.
public struct PGGhostOfflinePlan {
    public static let afterActivity: Double = 1.0
    private static let steps: [Double] = [0.3, 2.0, 4.0, 8.0, 15.0]
    private static let interval: Double = 30.0
    /// Another device that is really online turns "online" back on each time: no endless argument with it.
    private static let patientAfter = 10
    private static let patientInterval: Double = 120.0

    private var step = 0
    private var failures = 0

    public init() {
    }

    public mutating func restart() -> Double {
        self.step = 0
        self.failures = 0
        return PGGhostOfflinePlan.steps[0]
    }

    /// `wasOnline`: the check found the account online; `isOnline`: it still is, after the "offline".
    public mutating func next(wasOnline: Bool, isOnline: Bool) -> Double {
        self.failures = isOnline ? self.failures + 1 : 0
        if self.failures >= PGGhostOfflinePlan.patientAfter {
            return PGGhostOfflinePlan.patientInterval
        }
        self.step = wasOnline && !isOnline ? 1 : self.step + 1
        return self.step < PGGhostOfflinePlan.steps.count ? PGGhostOfflinePlan.steps[self.step] : PGGhostOfflinePlan.interval
    }
}
