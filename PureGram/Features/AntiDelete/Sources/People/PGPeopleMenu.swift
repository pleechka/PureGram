import Foundation
import Display
import AccountContext
import PGCore
import PGSettingsUI
import PGFeaturesShared

extension PGMenuTabID {
    static let people = PGMenuTabID("people.card")
    static let peopleAll = PGMenuTabID("people.all")
}

extension PGMenuSectionID {
    static let peopleHistory = PGMenuSectionID("people.history")
}

/// «Карточка контакта» in «Сообщения».
enum PGPeopleMenu {
    static func register() {
        PGMenuRegistry.register(
            tab: PGMenuTabDescriptor(
                id: .people,
                parent: .category(.messages),
                title: { PGStrings.People.Card.title },
                topView: PGMenuTopView(content: .emoji("📇"), text: { PGStrings.People.Menu.info }),
                searchKeywords: { [PGStrings.People.Menu.keywords] }
            ),
            linkIn: .messagesTabs,
            order: 140,
            subtitle: { PGStrings.People.Menu.info },
            icon: .bundle("Chat/Context Menu/User")
        )
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(
            id: .main(of: .people),
            screen: .tab(.people),
            order: 200,
            footer: { _ in PGStrings.People.Menu.footer }
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "people.recordsHistory",
            section: .main(of: .people),
            order: 100,
            title: { PGStrings.People.Menu.records },
            subtitle: { PGStrings.People.Menu.recordsInfo },
            kind: .toggle(.global(PGPeopleSettings.recordsHistory))
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "people.showsNote",
            section: .main(of: .people),
            order: 200,
            title: { PGStrings.People.Menu.showsNote },
            subtitle: { PGStrings.People.Menu.showsNoteInfo },
            kind: .toggle(.global(PGPeopleSettings.showsNote))
        ))
        PGMenuRegistry.register(section: PGMenuSectionDescriptor(id: .peopleHistory, screen: .tab(.people), order: 300))
        PGMenuRegistry.register(
            tab: PGMenuTabDescriptor(
                id: .peopleAll,
                parent: .tab(.people),
                title: { PGStrings.People.List.title },
                makeScreen: { context in
                    return pgMakePeopleController(context: context.context)
                },
                searchKeywords: { [PGStrings.People.Menu.keywords] }
            ),
            linkIn: .peopleHistory,
            order: 100,
            subtitle: { PGStrings.People.Menu.listInfo },
            icon: .bundle("Chat/Context Menu/Groups")
        )
        PGMenuRegistry.register(PGMenuRow(
            id: "people.clearAll",
            section: .peopleHistory,
            order: 200,
            title: { PGStrings.People.Menu.clearAll },
            icon: .bundle("Chat/Context Menu/Delete"),
            kind: .action({ context in
                context.present(pgMakeConfirmClearPeopleController(context: context.context, peerId: nil))
            }),
            isDestructive: true
        ))
    }
}
