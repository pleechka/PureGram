import Foundation
import PGCore
import PGFeaturesShared

/// The zone's buttons of «Кнопки быстрого доступа» in a chat (W2-5's `PGQuickActions`): ghost mode
/// and delayed sending of the account, as switches. The buttons themselves are drawn by PGInterface.
enum PGGhostQuickActions {
    static func register() {
        PGQuickActions.actions.register(PGQuickAction(
            id: PGQuickActionIds.ghostMode,
            order: 100,
            title: { PGStrings.GhostMode.Menu.group },
            iconName: "Chat/Context Menu/EyeLocked",
            isOn: { context in
                return PGGhostSettings.isEnabled.value(for: context.accountID)
            },
            perform: { context in
                let account = context.accountID
                PGGhostPolicy.setEnabled(!PGGhostSettings.isEnabled.value(for: account), account: account)
            }
        ))
        PGQuickActions.actions.register(PGQuickAction(
            id: PGQuickActionIds.sendDelay,
            order: 400,
            title: { PGStrings.Menu.Tab.Privacy.sendDelay },
            iconName: "Chat/Context Menu/Schedule",
            isOn: { context in
                return PGGhostSettings.sendDelayEnabled.value(for: context.accountID)
            },
            perform: { context in
                let account = context.accountID
                PGGhostSettings.sendDelayEnabled.set(!PGGhostSettings.sendDelayEnabled.value(for: account), for: account)
            }
        ))
    }
}
