import Foundation
import PGCore
import PGFeaturesShared

/// The zone's button of «Кнопки быстрого доступа» in a chat (W2-5's `PGQuickActions`):
/// «Переводить перед отправкой» as a switch.
enum PGTranslationQuickAction {
    static func register() {
        PGQuickActions.actions.register(PGQuickAction(
            id: PGQuickActionIds.translateBeforeSend,
            order: 600,
            title: { PGStrings.Translation.Menu.beforeSending },
            iconName: "Chat/Context Menu/Translate",
            isOn: { _ in
                return PGMessagesSettings.translateBeforeSending.value
            },
            perform: { _ in
                PGMessagesSettings.translateBeforeSending.set(!PGMessagesSettings.translateBeforeSending.value)
            }
        ))
    }
}
