import Foundation
import XCTest

// Host tests of the one send delay (since 2026-10-27), compiled together with
// Sources/GhostMode/PGSendDelaySeconds.swift (target PGFeaturesSharedTests).
// Run: ./build-input/bazel-9.2.0-darwin-arm64 test //PureGram/Features/Shared:PGFeaturesSharedTests

final class PGSendDelaySecondsTests: XCTestCase {
    func testDefaultIsInTheRange() {
        XCTAssertEqual(PGSendDelaySeconds.defaultValue, 20.0)
        XCTAssertTrue(PGSendDelaySeconds.range.contains(PGSendDelaySeconds.defaultValue))
    }

    func testValuesStayInTheRange() {
        XCTAssertEqual(PGSendDelaySeconds.clamped(500.0), 180.0)
        XCTAssertEqual(PGSendDelaySeconds.clamped(3.0), 12.0)
        XCTAssertEqual(PGSendDelaySeconds.clamped(.nan), PGSendDelaySeconds.defaultValue)
        XCTAssertEqual(PGSendDelaySeconds.clamped(61.0), 61.0)
    }
}
