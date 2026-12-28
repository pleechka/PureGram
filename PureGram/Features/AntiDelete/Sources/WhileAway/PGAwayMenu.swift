import Foundation
import Display
import AccountContext
import PGCore
import PGSettingsUI
import PGFeaturesShared

extension PGMenuTabID {
    static let away = PGMenuTabID("away.settings")
    static let awayLast = PGMenuTabID("away.last")
}

extension PGMenuSectionID {
    static let awayContents = PGMenuSectionID("away.contents")
}

/// «Пока вас не было» in «Сообщения».
enum PGAwayMenu {
    static func register() {
        let main = PGMenuSectionID.main(of: .away)
        PGMenuRegistry.register(
            tab: PGMenuTabDescriptor(
                id: .away,
                parent: .category(.messages),
                title: { PGStrings.Away.title },
                topView: PGMenuTopView(content: .emoji("☕️"), text: { PGStrings.Away.info }),
                searchKeywords: { [PGStrings.Away.Menu.keywords] }
            ),
            linkIn: .messagesTabs,
            order: 120,
            subtitle: { PGStrings.Away.info },
            icon: .bundle("Chat/Context Menu/Time")
        )
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: main, screen: .tab(.away), order: 200))
        PGMenuRegistry.register(
            tab: PGMenuTabDescriptor(
                id: .awayLast,
                parent: .tab(.away),
                title: { PGStrings.Away.Menu.last },
                makeScreen: { context in
                    return pgMakeAwayController(context: context.context)
                },
                searchKeywords: { [PGStrings.Away.Menu.keywords] }
            ),
            linkIn: main,
            order: 100,
            icon: .bundle("Chat/Context Menu/ItemList")
        )
        PGMenuRegistry.register(PGMenuRow(
            id: "away.enabled",
            section: main,
            order: 200,
            title: { PGStrings.Away.Menu.enabled },
            subtitle: { PGStrings.Away.Menu.enabledInfo },
            kind: .toggle(.global(PGAwaySettings.enabled))
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "away.minimum",
            section: main,
            order: 300,
            title: { PGStrings.Away.Menu.minimum },
            kind: .choice(.global(PGAwaySettings.minimumMinutes), options: PGAwaySettings.minimumOptions.map { minutes in
                return PGMenuChoiceOption(value: minutes, title: { PGAwayMenu.minimumTitle(minutes) })
            }),
            isVisible: { _ in PGAwaySettings.enabled.value }
        ))

        PGMenuRegistry.register(section: PGMenuSectionDescriptor(
            id: .awayContents,
            screen: .tab(.away),
            order: 300,
            header: { PGStrings.Away.Menu.contents },
            footer: { _ in PGStrings.Away.Menu.footer }
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "away.showsDeleted",
            section: .awayContents,
            order: 100,
            title: { PGStrings.Away.Menu.deleted },
            kind: .toggle(.global(PGAwaySettings.showsDeleted))
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "away.showsEdited",
            section: .awayContents,
            order: 200,
            title: { PGStrings.Away.Menu.edited },
            kind: .toggle(.global(PGAwaySettings.showsEdited))
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "away.showsPeople",
            section: .awayContents,
            order: 300,
            title: { PGStrings.Away.Menu.people },
            kind: .toggle(.global(PGAwaySettings.showsPeople))
        ))
    }

    private static func minimumTitle(_ minutes: String) -> String {
        switch minutes {
        case "15":
            return PGStrings.Away.Minimum.quarter
        case "180":
            return PGStrings.Away.Minimum.threeHours
        case "480":
            return PGStrings.Away.Minimum.eightHours
        default:
            return PGStrings.Away.Minimum.hour
        }
    }
}
