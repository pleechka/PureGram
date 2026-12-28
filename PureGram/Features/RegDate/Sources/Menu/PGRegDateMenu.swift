import Foundation
import PGCore
import PGSettingsUI

/// The switch in «Оформление › Профиль и Настройки › Профиль», next to the ID and the dates.
enum PGRegDateMenu {
    /// The section PGAppearance declares («Профиль»); rows of other features join it by id.
    static let profileSection = PGMenuSectionID("appearance.profileSettings.profile")

    static func register() {
        // After «Показывать даты» (order 300).
        PGMenuRegistry.register(PGMenuRow(id: "regDate.show", section: PGRegDateMenu.profileSection, order: 350, title: { PGStrings.RegDate.Menu.title }, subtitle: { PGStrings.RegDate.Menu.subtitle }, kind: .toggle(.global(PGRegDateSettings.show)), searchKeywords: { [PGStrings.RegDate.Menu.keywords] }))
    }
}
