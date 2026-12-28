import Foundation

/// The daily time of «Призрак по расписанию». Times are minutes after midnight, weekdays as `Calendar`
/// counts them (1 = Sunday … 7 = Saturday) and mean the day the time starts on. An end that is not after
/// the start belongs to the next day (equal: a whole day). Foundation only: host-tested.
public struct PGGhostScheduleWindow: Equatable {
    public static let defaultFrom = 23 * 60
    public static let defaultTo = 8 * 60
    public static let weekdays: ClosedRange<Int> = 1 ... 7

    public let from: Int
    public let to: Int
    public let days: Set<Int>

    public init(from: Int, to: Int, days: Set<Int>) {
        self.from = min(24 * 60 - 1, max(0, from))
        self.to = min(24 * 60 - 1, max(0, to))
        self.days = days
    }

    /// The time that starts `offset` days from the day of `date`; nil when that weekday is off.
    private func interval(dayOffset offset: Int, from date: Date, calendar: Calendar) -> (start: Date, end: Date)? {
        guard let day = calendar.date(byAdding: .day, value: offset, to: calendar.startOfDay(for: date)) else {
            return nil
        }
        if !self.days.contains(calendar.component(.weekday, from: day)) {
            return nil
        }
        var endDay = day
        if self.to <= self.from {
            guard let nextDay = calendar.date(byAdding: .day, value: 1, to: day) else {
                return nil
            }
            endDay = nextDay
        }
        guard let start = calendar.date(bySettingHour: self.from / 60, minute: self.from % 60, second: 0, of: day), let end = calendar.date(bySettingHour: self.to / 60, minute: self.to % 60, second: 0, of: endDay) else {
            return nil
        }
        return (start, end)
    }

    /// When the time that is on at `date` started; nil outside of it.
    public func start(at date: Date, calendar: Calendar) -> Date? {
        for offset in [0, -1] {
            if let interval = self.interval(dayOffset: offset, from: date, calendar: calendar), interval.start <= date, date < interval.end {
                return interval.start
            }
        }
        return nil
    }

    /// The next moment after `date` the time starts or ends at; nil when no day is chosen.
    public func nextChange(after date: Date, calendar: Calendar) -> Date? {
        var result: Date?
        for offset in -1 ... 7 {
            guard let interval = self.interval(dayOffset: offset, from: date, calendar: calendar) else {
                continue
            }
            for moment in [interval.start, interval.end] where moment > date {
                if result.map({ moment < $0 }) ?? true {
                    result = moment
                }
            }
        }
        return result
    }
}

/// What the schedule has to do now. `active` are the reasons that ask for ghost mode at this moment (one
/// per start: a new night is a new reason), `applied` the ones already acted on. A reason turns ghost mode on
/// once, so switching it off by hand during the night holds until the next one; when no reason is left, only
/// what the schedule itself turned on goes off.
public struct PGGhostScheduleState: Equatable {
    public var applied: Set<String>
    public var turnedOn: Bool

    public init(applied: Set<String>, turnedOn: Bool) {
        self.applied = applied
        self.turnedOn = turnedOn
    }

    public func isDue(active: Set<String>) -> Bool {
        return !active.isSubset(of: self.applied)
    }

    /// The new value of the ghost-mode switch, nil when it stays as it is.
    public mutating func update(active: Set<String>, isEnabled: Bool) -> Bool? {
        var result: Bool?
        if self.isDue(active: active) {
            if !isEnabled {
                self.turnedOn = true
                result = true
            }
        } else if active.isEmpty && self.turnedOn {
            self.turnedOn = false
            if isEnabled {
                result = false
            }
        }
        self.applied = active
        return result
    }
}
