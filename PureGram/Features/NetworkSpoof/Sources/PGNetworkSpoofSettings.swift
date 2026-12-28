import Foundation
import PGCore

// Settings of «Приватность › Подмены»: the number and the profile substitutions, both per account
// and on this device only. Toggles default to off.

public enum PGNetworkSpoofSettings {
    // MARK: Phone number (this device only)
    public static let fakePhoneEnabled = PGAccountSetting<Bool>("networkSpoof.fakePhoneEnabled", default: false)
    /// Digits only, up to 15.
    public static let fakePhone = PGAccountSetting<String>("networkSpoof.fakePhone", default: "")

    // MARK: Profile substitution (this device only)
    public static let profileRedirectEnabled = PGAccountSetting<Bool>("networkSpoof.profileRedirectEnabled", default: false)
    /// Source peer (`PGPeerKey.stringValue`) → the peer whose profile opens instead.
    public static let profileRedirects = PGAccountSetting<[String: PGPeerKey]>("networkSpoof.profileRedirects", default: [:])

    static func declare() {
        let _ = PGNetworkSpoofSettings.fakePhoneEnabled
        let _ = PGNetworkSpoofSettings.fakePhone
        let _ = PGNetworkSpoofSettings.profileRedirectEnabled
        let _ = PGNetworkSpoofSettings.profileRedirects
    }
}
