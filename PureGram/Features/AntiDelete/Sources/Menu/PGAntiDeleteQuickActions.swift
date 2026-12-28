import Foundation
import Display
import AccountContext
import PGCore
import PGFeaturesShared

/// The zone's buttons of «Кнопки быстрого доступа» in a chat (W2-5's `PGQuickActions`): the deleted
/// and the edited messages of this chat, the same screens as the profile's «…» menu opens.
enum PGAntiDeleteQuickActions {
    static func register() {
        PGQuickActions.actions.register(PGQuickAction(
            id: PGQuickActionIds.deletedMessages,
            order: 200,
            title: { PGStrings.AntiDelete.QuickActions.deleted },
            iconName: "Chat/Context Menu/Delete",
            perform: { context in
                PGAntiDeleteQuickActions.open(.deleted, context: context)
            }
        ))
        PGQuickActions.actions.register(PGQuickAction(
            id: PGQuickActionIds.editedMessages,
            order: 300,
            title: { PGStrings.AntiDelete.QuickActions.edited },
            iconName: "Chat/Context Menu/Edit",
            perform: { context in
                PGAntiDeleteQuickActions.open(.edited, context: context)
            }
        ))
    }

    private static func open(_ kind: PGAntiDeleteLogKind, context: PGQuickActionContext) {
        guard let accountContext = context.accountContext as? AccountContext else {
            return
        }
        let screen = pgMakeAntiDeleteChatHistoryController(context: accountContext, kind: kind, peerId: context.peerId)
        if let navigationController = (context.chatController as? ViewController)?.navigationController as? NavigationController {
            navigationController.pushViewController(screen)
        } else {
            PGAntiDeleteMessageMenu.rootNavigationController(accountContext)?.pushViewController(screen)
        }
    }
}
