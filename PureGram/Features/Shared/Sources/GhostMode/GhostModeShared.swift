import Foundation
import PGCore

/// The part of PGGhostMode that the extensions (notification service, share) also link: the
/// settings and the policy that decides what leaves the device (read receipts, story views,
/// "typing", online, send delay). Owner: W2-1.
public enum PGGhostModeShared {
    /// Called from `PGFeaturesShared.registerForApp()` and `.registerForExtension()`; check
    /// `PGCore.environment?.process` for what only one of them needs.
    public static func register() {
        PGGhostSettings.declare()
        PGGhostCoreHandlers.register()
    }
}
