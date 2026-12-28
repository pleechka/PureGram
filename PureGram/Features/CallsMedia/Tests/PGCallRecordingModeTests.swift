import Foundation
import XCTest

// Host tests of «Записывать звонки» as one choice (2026-10-27), compiled together with
// Sources/Settings/PGCallRecordingMode.swift only.
// Run: ./build-input/bazel-9.2.0-darwin-arm64 test //PureGram/Features/CallsMedia:PGCallRecordingModeTests

final class PGCallRecordingModeTests: XCTestCase {
    func testWhatEachChoiceRecords() {
        XCTAssertFalse(PGCallRecordingMode.off.isOn)
        XCTAssertFalse(PGCallRecordingMode.off.recordsVideo)
        XCTAssertTrue(PGCallRecordingMode.audio.isOn)
        XCTAssertFalse(PGCallRecordingMode.audio.recordsVideo)
        XCTAssertTrue(PGCallRecordingMode.audioAndVideo.isOn)
        XCTAssertTrue(PGCallRecordingMode.audioAndVideo.recordsVideo)
    }

    func testStoredValues() {
        // The raw values are what `calls.record` stores: they must not change.
        XCTAssertEqual(PGCallRecordingMode.allCases.map(\.rawValue), ["off", "audio", "audioAndVideo"])
        for mode in PGCallRecordingMode.allCases {
            XCTAssertEqual(PGCallRecordingMode.resolved(mode.rawValue), mode)
        }
        XCTAssertEqual(PGCallRecordingMode.resolved(""), .off)
        XCTAssertEqual(PGCallRecordingMode.resolved("video"), .off)
    }
}
