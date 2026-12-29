import Foundation
import XCTest

final class PGWeakNetworkTests: XCTestCase {
    func testModes() {
        PGWeakNetwork.update(isConnectionWeak: false)
        PGWeakNetwork.mode.set(PGWeakNetworkMode.auto.rawValue)
        XCTAssertFalse(PGWeakNetwork.isActive)
        PGWeakNetwork.update(isConnectionWeak: true)
        XCTAssertTrue(PGWeakNetwork.isActive)
        PGWeakNetwork.mode.set(PGWeakNetworkMode.off.rawValue)
        XCTAssertFalse(PGWeakNetwork.isActive)
        PGWeakNetwork.update(isConnectionWeak: false)
        PGWeakNetwork.mode.set(PGWeakNetworkMode.always.rawValue)
        XCTAssertTrue(PGWeakNetwork.isActive)
        PGWeakNetwork.mode.set("unknown")
        XCTAssertFalse(PGWeakNetwork.isActive)
    }
}
