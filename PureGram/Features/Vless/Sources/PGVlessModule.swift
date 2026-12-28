import Foundation
import Display
import SwiftSignalKit
import AccountContext
import PGCore
import PGHooks
import PGSettingsUI
import PGFeaturesShared

/// Entry point of the PGVless feature module («Ещё › VPN по подписке»). Owner: W3-5.
public enum PGVlessModule {
    static let serversTab = PGMenuTabID("vless.servers")
    static let mainSection = PGMenuSectionID("vless.main")
    static let optionsSection = PGMenuSectionID("vless.options")

    /// Declares settings, menu rows, hook handlers and migrations. Called once on the main
    /// thread from `PGFeatures.registerAll()`, before `PGHookRegistry.freeze()`.
    public static func register() {
        PGVlessSettings.declare()

        PGVlessModule.registerMenu()

        // «О приложении › Сторонние компоненты» (requests/W3-5.md R5): the core is Xray-core
        // (MPL-2.0) with its Go dependencies (BSD / MIT / Apache-2.0); listed only in builds that
        // carry the core.
        PGMenuRegistry.register(license: PGMenuLicense(
            id: "vless.xrayCore",
            name: "Xray-core",
            license: "MPL-2.0",
            url: "https://github.com/XTLS/Xray-core",
            note: { PGStrings.Vless.License.note },
            order: 100,
            isVisible: {
                return PGXrayCore.isBundled
            }
        ))

        PGLifecycleHooks.rootControllersDidLoad.register({ context, _ in
            PGVlessController.shared.attach(context: context)
        }, order: 0)

        // Starts the core in the background if the VPN was on (nothing is loaded otherwise).
        PGVlessController.shared.setup()
    }

    private static func registerMenu() {
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(
            id: PGVlessModule.mainSection,
            screen: .tab(.moreVpn),
            order: 300,
            footer: { _ in
                return PGXrayCore.isBundled ? nil : PGStrings.Vless.Status.notBundled
            }
        ))
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(
            id: PGVlessModule.optionsSection,
            screen: .tab(.moreVpn),
            order: 400,
            footer: { _ in PGStrings.Vless.Menu.footer }
        ))

        PGMenuRegistry.register(PGMenuRow(
            id: "vless.enabled",
            section: PGVlessModule.mainSection,
            order: 100,
            title: { PGStrings.Vless.Menu.enable },
            subtitle: { PGStrings.Vless.Menu.enableInfo },
            kind: .toggle(.global(PGVlessSettings.enabled)),
            searchKeywords: { [PGStrings.Vless.Menu.keywords] },
            isEnabled: { _ in
                // Switching on needs the core in this build and a chosen server; switching off is
                // always possible.
                if PGVlessSettings.enabled.value {
                    return true
                }
                return PGXrayCore.isBundled && !PGVlessSettings.selectedServer.value.isEmpty
            }
        ))

        PGMenuRegistry.register(
            tab: PGMenuTabDescriptor(
                id: PGVlessModule.serversTab,
                parent: .tab(.moreVpn),
                title: { PGStrings.Vless.Menu.servers },
                makeScreen: { context in
                    return pgVlessMakeServersController(context: context.context)
                },
                searchKeywords: { [PGStrings.Vless.Menu.keywords] }
            ),
            linkIn: PGVlessModule.mainSection,
            order: 200,
            subtitle: { PGStrings.Vless.Menu.serversInfo },
            icon: .bundle("Chat/Context Menu/Globe"),
            label: { _ in
                let id = PGVlessSettings.selectedServer.value
                if id.isEmpty {
                    return PGStrings.Vless.Menu.noServer
                }
                return PGVlessStore.shared.server(id: id)?.1.name
            }
        )

        PGMenuRegistry.register(PGMenuRow(
            id: "vless.proxyBypassOnVpn",
            section: PGVlessModule.optionsSection,
            order: 100,
            title: { PGStrings.Vless.Menu.bypass },
            subtitle: { PGStrings.Vless.Menu.bypassInfo },
            kind: .toggle(.global(PGNetworkSpoofSharedSettings.proxyBypassOnVpn))
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "vless.sendHwid",
            section: PGVlessModule.optionsSection,
            order: 200,
            title: { PGStrings.Vless.Menu.hwid },
            subtitle: { PGStrings.Vless.Menu.hwidInfo },
            kind: .toggle(.global(PGVlessSettings.sendHwid))
        ))
    }
}
