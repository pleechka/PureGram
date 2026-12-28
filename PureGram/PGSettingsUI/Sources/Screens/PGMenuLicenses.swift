import Foundation
import UIKit
import Display
import AccountContext
import PGCore

/// A third-party component bundled with PureGram (a library), listed on «О приложении › Сторонние
/// компоненты» with its license. Registered by the feature that ships it. Fonts are not among them:
/// PureGram uses only the fonts of iOS (owner decision 2026-10-22).
public struct PGMenuLicense {
    /// Unique, "<feature>.<component>".
    public let id: String
    /// Proper names, shown as is in every language («Xray-core»).
    public let name: String
    /// SPDX identifier(s) («MPL-2.0»), shown on the right.
    public let license: String
    /// The license text or the component's source, opened on tap.
    public let url: String
    /// What it is in PureGram, localized at display time («Ядро «VPN по подписке»»).
    public let note: (() -> String)?
    /// Sparse, step 100.
    public let order: Int
    /// nil = always; e.g. only when the component is in this build.
    public let isVisible: (() -> Bool)?

    public init(id: String, name: String, license: String, url: String, note: (() -> String)? = nil, order: Int, isVisible: (() -> Bool)? = nil) {
        self.id = id
        self.name = name
        self.license = license
        self.url = url
        self.note = note
        self.order = order
        self.isVisible = isVisible
    }
}

extension PGMenuTabID {
    /// «О приложении › Сторонние компоненты» (shown once a feature registered a component).
    public static let moreAboutThirdParty = PGMenuTabID("more.about.thirdParty")
}

extension PGMenuSectionID {
    public static let aboutThirdPartyComponents = PGMenuSectionID("more.about.thirdParty.components")
}

/// The tab and its section; called from `PGSettingsUI.register()` before the features.
func pgRegisterLicensesTab() {
    PGMenuRegistry.register(
        tab: PGMenuTabDescriptor(
            id: .moreAboutThirdParty,
            parent: .tab(.moreAbout),
            title: { PGStrings.Menu.About.thirdParty },
            searchKeywords: { [PGStrings.Menu.About.licenseHeader] }
        ),
        linkIn: .aboutLicense,
        order: 200,
        subtitle: { PGStrings.Menu.About.thirdPartyInfo },
        icon: .bundle("Chat/Context Menu/Info")
    )
    PGMenuRegistry.register(section: PGMenuSectionDescriptor(
        id: .aboutThirdPartyComponents,
        screen: .tab(.moreAboutThirdParty),
        order: 300,
        footer: { _ in PGStrings.Menu.About.thirdPartyFooter }
    ))
}

func pgRegisterLicense(_ license: PGMenuLicense) {
    let url = license.url
    let licenseName = license.license
    var isVisible: ((PGMenuContext) -> Bool)?
    if let visible = license.isVisible {
        isVisible = { _ in
            return visible()
        }
    }
    PGMenuRegistry.register(PGMenuRow(
        id: "menu.license.\(license.id)",
        section: .aboutThirdPartyComponents,
        order: license.order,
        title: { license.name },
        subtitle: license.note,
        kind: .action({ menuContext in
            menuContext.context.sharedContext.applicationBindings.openUrl(url)
        }),
        isVisible: isVisible,
        searchKeywords: { [licenseName] },
        label: { _ in licenseName }
    ))
}
