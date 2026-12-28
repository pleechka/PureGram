import Foundation
import PGCore

extension PGRegDateStoredEntry: PGSettingValue {}
extension PGRegDateRemoteEntry: PGSettingValue {}

/// Settings and caches of «Дата регистрации».
enum PGRegDateSettings {
    /// The row in profiles. On by default, like Swiftgram's `showRegDate` (owner's decision 2026-11-01).
    static let show = PGSetting<Bool>("regDate.show", default: true)

    /// What this account found on the device, by user (`PGPeerKey.stringValue`): Telegram's month and
    /// the earliest trace. Account scope: it was learned through this account's data and leaves with
    /// it. A cache — not exported; bounded by `PGRegDateStore.evidenceLimit`.
    static let evidence = PGAccountSetting<[String: PGRegDateStoredEntry]>("regDate.evidence", default: [:], flags: [.noExport])

    /// Answers of a remote service by user (`PGPeerKey.stringValue`). Global: an answer depends on the ID only. Not exported; bounded by
    /// `PGRegDateStore.remoteLimit`.
    static let remote = PGSetting<[String: PGRegDateRemoteEntry]>("regDate.remote", default: [:], flags: [.noExport])

    static func declare() {
        let _ = PGRegDateSettings.show
        let _ = PGRegDateSettings.evidence
        let _ = PGRegDateSettings.remote
    }
}
