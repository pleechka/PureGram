import Foundation
import XCTest

// Host tests of «Скругление углов» (one setting since 2026-10-27), compiled together with
// Sources/Settings/PGAvatarCorners.swift only.
// Run: ./build-input/bazel-9.2.0-darwin-arm64 test //PureGram/Features/Interface:PGAvatarCornersTests

final class PGAvatarCornersTests: XCTestCase {
    func testShape() {
        XCTAssertFalse(PGAvatarCorners.isSquare(PGAvatarCorners.round))
        XCTAssertEqual(PGAvatarCorners.squareness("0"), 0.0)
        XCTAssertEqual(PGAvatarCorners.squareness("50"), 0.5)
        XCTAssertEqual(PGAvatarCorners.squareness("100"), 1.0)
        XCTAssertTrue(PGAvatarCorners.isSquare("25"))
        // Garbage and out-of-range values never break the shape.
        XCTAssertEqual(PGAvatarCorners.squareness("square"), 0.0)
        XCTAssertEqual(PGAvatarCorners.squareness("250"), 1.0)
        XCTAssertEqual(PGAvatarCorners.squareness("-5"), 0.0)
    }

    func testOptionsStartWithTheCircleAndEndWithTheSquare() {
        XCTAssertEqual(PGAvatarCorners.options.first, PGAvatarCorners.round)
        XCTAssertEqual(PGAvatarCorners.options.last, "100")
    }
}
