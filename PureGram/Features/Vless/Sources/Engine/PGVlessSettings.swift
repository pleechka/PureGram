import Foundation
import TelegramCore
import PGCore
import PGFeaturesShared

// Settings of «VPN по подписке». Global: Telegram's proxy is shared by every account of the app.
// The loopback port is in PGFeaturesShared (the extensions must recognise the loopback entry).

public struct PGVlessSavedProxy: Codable, Equatable, PGSettingValue {
    public var enabled: Bool
    public var activeServer: ProxyServerSettings?

    public init(enabled: Bool, activeServer: ProxyServerSettings?) {
        self.enabled = enabled
        self.activeServer = activeServer
    }
}

public enum PGVlessSettings {
    public static let enabled = PGSetting<Bool>("vless.enabled", default: false)
    /// Identity of the chosen server (`PGVlessServer.id`), "" = none.
    public static let selectedServer = PGSetting<String>("vless.selectedServer", default: "")
    /// Send a random installation id (`x-hwid`) with subscription requests. Off: panels that limit
    /// devices by it will refuse; the user decides.
    public static let sendHwid = PGSetting<Bool>("vless.sendHwid", default: false)
    /// The random id itself, created on first use. Never derived from the device.
    public static let hwid = PGSetting<String>("vless.hwid", default: "", flags: [.noExport])
    /// Telegram's proxy state before the VPN took it over, restored when the VPN is switched off.
    public static let previousProxy = PGSetting<PGVlessSavedProxy?>("vless.previousProxy", default: nil, flags: [.noExport])
    /// Credentials of the loopback SOCKS5 listener (the same pair is in Telegram's proxy entry).
    public static let inboundUser = PGSetting<String>("vless.inboundUser", default: "", flags: [.noExport])
    public static let inboundPassword = PGSetting<String>("vless.inboundPassword", default: "", flags: [.noExport])

    static func declare() {
        let _ = PGVlessSettings.enabled
        let _ = PGVlessSettings.selectedServer
        let _ = PGVlessSettings.sendHwid
        let _ = PGVlessSettings.hwid
        let _ = PGVlessSettings.previousProxy
        let _ = PGVlessSettings.inboundUser
        let _ = PGVlessSettings.inboundPassword
    }

    /// The installation id for `x-hwid`, created when first needed.
    static func installationId() -> String {
        let current = PGVlessSettings.hwid.value
        if !current.isEmpty {
            return current
        }
        let value = UUID().uuidString
        PGVlessSettings.hwid.set(value)
        return value
    }
}
