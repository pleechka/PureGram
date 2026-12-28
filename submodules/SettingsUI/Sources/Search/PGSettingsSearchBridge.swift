import Foundation
import Display
import AccountContext
import PGSettingsUI

// PURE: PureGram's menu in Telegram's own settings search. The places come from PGSettingsUI
// (`pgSettingsSearchItems`), the same index the PureGram root screen searches; breadcrumbs start
// at «PureGram», and opening a result pushes the screen and highlights the row — through the
// menu's access gates (a locked category asks for the code first, possibly pushing later).
func pgSettingsSearchableItems(context: AccountContext) -> [SettingsSearchableItem] {
    return pgSettingsSearchItems(context: context).map { item in
        let open = item.open
        return SettingsSearchableItem(
            id: item.id,
            title: item.title,
            alternate: item.keywords,
            icon: .puregram,
            breadcrumbs: item.breadcrumbs,
            present: { context, _, present in
                open(context, { controller in
                    present(.push, controller)
                })
            }
        )
    }
}
