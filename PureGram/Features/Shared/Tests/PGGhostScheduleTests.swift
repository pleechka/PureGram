import Foundation
import XCTest

// Host tests of «Призрак по расписанию», compiled together with Sources/GhostMode/PGGhostScheduleWindow.swift
// (target PGFeaturesSharedTests).
// Run: ./build-input/bazel-9.2.0-darwin-arm64 test //PureGram/Features/Shared:PGFeaturesSharedTests

final class PGGhostScheduleTests: XCTestCase {
    private let everyDay = Set(1 ... 7)

    private var calendar: Calendar {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "Europe/Moscow")!
        return calendar
    }

    /// 2026-12-27 is a Sunday (weekday 1).
    private func date(_ day: Int, _ hour: Int, _ minute: Int = 0) -> Date {
        return self.calendar.date(from: DateComponents(year: 2026, month: 12, day: day, hour: hour, minute: minute))!
    }

    func testNightCrossesMidnight() {
        let window = PGGhostScheduleWindow(from: 23 * 60, to: 8 * 60, days: self.everyDay)
        XCTAssertNil(window.start(at: self.date(27, 22, 59), calendar: self.calendar))
        XCTAssertEqual(window.start(at: self.date(27, 23), calendar: self.calendar), self.date(27, 23))
        XCTAssertEqual(window.start(at: self.date(28, 3), calendar: self.calendar), self.date(27, 23))
        XCTAssertNil(window.start(at: self.date(28, 8), calendar: self.calendar))
        XCTAssertEqual(window.nextChange(after: self.date(27, 12), calendar: self.calendar), self.date(27, 23))
        XCTAssertEqual(window.nextChange(after: self.date(27, 23), calendar: self.calendar), self.date(28, 8))
        XCTAssertEqual(window.nextChange(after: self.date(28, 1), calendar: self.calendar), self.date(28, 8))
    }

    func testDayTimeAndWholeDay() {
        let work = PGGhostScheduleWindow(from: 9 * 60 + 30, to: 18 * 60, days: self.everyDay)
        XCTAssertNil(work.start(at: self.date(27, 9, 29), calendar: self.calendar))
        XCTAssertEqual(work.start(at: self.date(27, 17, 59), calendar: self.calendar), self.date(27, 9, 30))
        XCTAssertNil(work.start(at: self.date(27, 18), calendar: self.calendar))

        let whole = PGGhostScheduleWindow(from: 600, to: 600, days: self.everyDay)
        XCTAssertEqual(whole.start(at: self.date(27, 9), calendar: self.calendar), self.date(26, 10))
        XCTAssertEqual(whole.start(at: self.date(27, 10), calendar: self.calendar), self.date(27, 10))
    }

    func testTheDayIsTheOneItStartsOn() {
        // Only the night from Sunday to Monday.
        let window = PGGhostScheduleWindow(from: 23 * 60, to: 8 * 60, days: [1])
        XCTAssertEqual(window.start(at: self.date(28, 7), calendar: self.calendar), self.date(27, 23))
        XCTAssertNil(window.start(at: self.date(28, 23, 30), calendar: self.calendar))
        XCTAssertNil(window.start(at: self.date(27, 7), calendar: self.calendar))
        // The next one is a week later.
        XCTAssertEqual(window.nextChange(after: self.date(28, 9), calendar: self.calendar), self.calendar.date(byAdding: .day, value: 7, to: self.date(27, 23)))
        let never = PGGhostScheduleWindow(from: 0, to: 60, days: [])
        XCTAssertNil(never.nextChange(after: self.date(27, 0), calendar: self.calendar))
    }

    func testTurnsOnAndOffOnce() {
        var state = PGGhostScheduleState(applied: [], turnedOn: false)
        XCTAssertTrue(state.isDue(active: ["time.1"]))
        XCTAssertEqual(state.update(active: ["time.1"], isEnabled: false), true)
        XCTAssertFalse(state.isDue(active: ["time.1"]))
        XCTAssertNil(state.update(active: ["time.1"], isEnabled: true))
        XCTAssertEqual(state.update(active: [], isEnabled: true), false)
        XCTAssertEqual(state, PGGhostScheduleState(applied: [], turnedOn: false))
    }

    func testAManualChoiceHolds() {
        // Switched off by hand during the night: stays off until the next night.
        var state = PGGhostScheduleState(applied: [], turnedOn: false)
        XCTAssertEqual(state.update(active: ["time.1"], isEnabled: false), true)
        XCTAssertNil(state.update(active: ["time.1"], isEnabled: false))
        XCTAssertNil(state.update(active: [], isEnabled: false))
        XCTAssertEqual(state.update(active: ["time.2"], isEnabled: false), true)

        // On before the night began: stays on after it.
        state = PGGhostScheduleState(applied: [], turnedOn: false)
        XCTAssertNil(state.update(active: ["time.1"], isEnabled: true))
        XCTAssertNil(state.update(active: [], isEnabled: true))
    }

    func testTwoReasonsOverlap() {
        // The night ends while the Focus is still on: ghost mode goes off with the Focus.
        var state = PGGhostScheduleState(applied: [], turnedOn: false)
        XCTAssertEqual(state.update(active: ["time.1"], isEnabled: false), true)
        XCTAssertNil(state.update(active: ["time.1", "focus.5"], isEnabled: true))
        XCTAssertNil(state.update(active: ["focus.5"], isEnabled: true))
        XCTAssertEqual(state.update(active: [], isEnabled: true), false)
    }

    /// Outside of its time the schedule never turns off what the user turned on.
    func testWithoutReasonsNothingChanges() {
        var state = PGGhostScheduleState(applied: [], turnedOn: false)
        XCTAssertNil(state.update(active: [], isEnabled: true))
        XCTAssertNil(state.update(active: [], isEnabled: false))
    }
}
