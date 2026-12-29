import Foundation
import AccountContext
import TelegramCore
import PGCore
import PGSettingsUI

public enum PGUsageModule {
    public static func register() {
        assert(Thread.isMainThread)
        let _ = PGUsageSettings.isEnabled
        let _ = PGUsageSettings.installId
        guard let server = PGUsageSettings.server else {
            return
        }
        PGUsageReporter.shared.start()

        let section = PGMenuSectionID.main(of: .morePureGramSettings)
        PGMenuRegistry.register(PGMenuRow(
            id: "usage.admin",
            section: section,
            order: 50,
            title: { PGStrings.Usage.Menu.admin },
            subtitle: { PGStrings.Usage.Menu.adminInfo },
            icon: .bundle("Chat/Context Menu/Statistics"),
            kind: .action({ context in
                context.push(pgMakeUsageAdminScreen(context: context.context))
            }),
            isVisible: { context in
                return server.creators.contains(context.context.account.peerId.id._internalGetInt64Value())
            }
        ))
        PGMenuRegistry.register(PGMenuRow(
            id: "usage.isEnabled",
            section: section,
            order: 600,
            title: { PGStrings.Usage.Menu.counter },
            subtitle: { PGStrings.Usage.Menu.counterInfo },
            icon: .bundle("Chat/Context Menu/Groups"),
            kind: .toggle(.global(PGUsageSettings.isEnabled)),
            searchKeywords: { [PGStrings.Usage.Menu.counterKeywords] }
        ))
    }
}
