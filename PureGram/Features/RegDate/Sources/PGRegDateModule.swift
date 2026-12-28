import Foundation

/// Entry point of PGRegDate, «Дата регистрации» (owner's decision 2026-11-01): when an account was
/// created, in the profile of every user and bot. Swiftgram's layers in PureGram's architecture:
///
/// | Swiftgram | here |
/// |---|---|
/// | `SGRegDateScheme` | `Model/PGRegDateModel.swift` (contract), `Store/PGRegDateStore.swift` |
/// | `SGAPI` regdate | `Remote/PGRegDateAPI.swift` (no address: off), `Remote/PGRegDateRemoteResponse.swift` |
/// | `SGAPIToken`, `SGDeviceToken` | none: no web-app token, no DeviceCheck / App Attest |
/// | `SGRegDate` (cache + request) | `Provider/PGRegDate.swift`, `Evidence/PGRegDateEvidenceCollector.swift` |
/// | the estimate (server side in Swiftgram) | `Estimate/PGRegDateResolver.swift` (by ID, on the device) |
/// | `SGPeerInfoRows` | `Profile/PGRegDateProfileRow.swift` |
public enum PGRegDateModule {
    /// Declares the settings, the menu row, the profile row and the migration. Called once on the main
    /// thread from `PGFeatures.registerAll()`, before `PGHookRegistry.freeze()`.
    public static func register() {
        PGRegDateSettings.declare()
        PGRegDateMenu.register()
        PGRegDateProfileRow.register()
    }
}
