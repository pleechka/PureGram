import Foundation
import TelegramCore
import PGCore

/// «Призрак по расписанию» of one account: what asks for ghost mode now, and acting on it. The switch
/// itself is `PGGhostSettings.isEnabled`, turned on and off as the user would do it, so every button and row
/// shows it. Between the start of the time and the moment the app acts on it (the app was not running, or an
/// extension asks) `isDue` already counts as ghost mode: nothing slips out in between.
public enum PGGhostSchedule {
    /// Whether anything can ever turn ghost mode on by itself in the account.
    private static func isUsed(_ account: PGAccountID) -> Bool {
        return PGGhostSettings.scheduleByTime.value(for: account) || PGGhostSettings.focusSince.value > 0.0
    }

    static func window(_ account: PGAccountID) -> PGGhostScheduleWindow {
        var days = Set<Int>()
        for day in PGGhostScheduleWindow.weekdays where PGGhostSettings.scheduleDay(day).value(for: account) {
            days.insert(day)
        }
        return PGGhostScheduleWindow(from: PGGhostSettings.scheduleFrom.value(for: account), to: PGGhostSettings.scheduleTo.value(for: account), days: days)
    }

    private static func activeReasons(_ account: PGAccountID, date: Date) -> Set<String> {
        var result = Set<String>()
        if PGGhostSettings.scheduleByTime.value(for: account), let start = PGGhostSchedule.window(account).start(at: date, calendar: Calendar.current) {
            result.insert("time.\(Int64(start.timeIntervalSince1970))")
        }
        let focusSince = PGGhostSettings.focusSince.value
        if focusSince > 0.0 && PGGhostSettings.scheduleByFocus.value(for: account) {
            result.insert("focus.\(Int64(focusSince))")
        }
        return result
    }

    private static func state(_ account: PGAccountID) -> PGGhostScheduleState {
        return PGGhostScheduleState(applied: PGGhostSettings.scheduleApplied.value(for: account), turnedOn: PGGhostSettings.scheduleTurnedOn.value(for: account))
    }

    /// The schedule asks for ghost mode and the switch has not followed yet. Any queue, any process.
    static func isDue(_ account: PGAccountID) -> Bool {
        if !PGGhostSchedule.isUsed(account) {
            return false
        }
        return PGGhostSchedule.state(account).isDue(active: PGGhostSchedule.activeReasons(account, date: Date()))
    }

    /// Brings the switch in line with the schedule. App process, main thread. The new value of the switch when
    /// the schedule has just changed it.
    public static func apply(_ account: PGAccountID) -> Bool? {
        let current = PGGhostSchedule.state(account)
        if !PGGhostSchedule.isUsed(account) && current.applied.isEmpty && !current.turnedOn {
            return nil
        }
        var updated = current
        let isEnabled = updated.update(active: PGGhostSchedule.activeReasons(account, date: Date()), isEnabled: PGGhostSettings.isEnabled.value(for: account))
        if updated == current && isEnabled == nil {
            return nil
        }
        // The switch first: `isDue` holds until the reason is noted, so ghost mode never drops in between.
        if let isEnabled {
            PGGhostPolicy.setEnabled(isEnabled, account: account)
        }
        PGGhostSettings.scheduleTurnedOn.set(updated.turnedOn, for: account)
        PGGhostSettings.scheduleApplied.set(updated.applied, for: account)
        return isEnabled
    }

    /// When the account's time starts or ends next.
    public static func nextChange(_ account: PGAccountID) -> Date? {
        if !PGGhostSettings.scheduleByTime.value(for: account) {
            return nil
        }
        return PGGhostSchedule.window(account).nextChange(after: Date(), calendar: Calendar.current)
    }
}
