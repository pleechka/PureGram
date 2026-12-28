import Foundation
import XCTest

// Host tests of the choices that replaced switch pairs and the nine screen-edge rows (2026-10-27),
// compiled together with Settings/Sources/PGAppearanceChoices.swift only.
// Run: ./build-input/bazel-9.2.0-darwin-arm64 test //PureGram/Features/Appearance:PGAppearanceChoicesTests

final class PGAppearanceChoicesTests: XCTestCase {
    // MARK: Hidden reactions and formatting

    func testHiddenReactionsPlaces() {
        for value in PGHiddenReactions.allCases {
            XCTAssertEqual(PGHiddenReactions(inChats: value.inChats, inChannels: value.inChannels), value)
        }
        XCTAssertFalse(PGHiddenReactions.off.inChats || PGHiddenReactions.off.inChannels)
        XCTAssertTrue(PGHiddenReactions.chats.inChats && !PGHiddenReactions.chats.inChannels)
        XCTAssertTrue(!PGHiddenReactions.channels.inChats && PGHiddenReactions.channels.inChannels)
        XCTAssertTrue(PGHiddenReactions.all.inChats && PGHiddenReactions.all.inChannels)
    }

    func testHiddenFormattingPlaces() {
        for value in PGHiddenFormatting.allCases {
            XCTAssertEqual(PGHiddenFormatting(inIncoming: value.inIncoming, inOutgoing: value.inOutgoing), value)
        }
    }

    func testRawValuesAreStable() {
        // Stored in the settings file: never rename.
        XCTAssertEqual(PGHiddenReactions.allCases.map { $0.rawValue }, ["off", "chats", "channels", "all"])
        XCTAssertEqual(PGHiddenFormatting.allCases.map { $0.rawValue }, ["off", "incoming", "outgoing", "all"])
        XCTAssertEqual(PGEdgeStyle.allCases.map { $0.rawValue }, ["off", "blur", "gradient"])
    }
}
