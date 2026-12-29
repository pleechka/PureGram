import Foundation
import SwiftSignalKit

public enum PGWeakNetworkMode: String, CaseIterable {
    case off
    case auto
    case always
}

/// «Режим слабой сети»: less traffic while the connection is slow. `auto` follows what the app reports with `update`.
public enum PGWeakNetwork {
    public static let mode = PGSetting<String>("network.weakMode", default: PGWeakNetworkMode.auto.rawValue)

    private static let isConnectionWeak = Atomic<Bool>(value: false)

    /// Any thread.
    public static var isActive: Bool {
        switch PGWeakNetworkMode(rawValue: PGWeakNetwork.mode.value) ?? .auto {
        case .off:
            return false
        case .auto:
            return PGWeakNetwork.isConnectionWeak.with { $0 }
        case .always:
            return true
        }
    }

    public static func update(isConnectionWeak: Bool) {
        let _ = PGWeakNetwork.isConnectionWeak.swap(isConnectionWeak)
    }
}
