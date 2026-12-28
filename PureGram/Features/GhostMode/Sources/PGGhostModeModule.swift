import Foundation
import SwiftSignalKit
import TelegramCore
import PGCore
import PGFeaturesShared

/// Entry point of the PGGhostMode feature module. Owner: W2-1.
///
/// The decisions about what leaves the device live in `PGFeaturesShared` (`PGGhostModeShared`,
/// registered by the aggregator for the app and the extensions alike). This module is the app's
/// side: the menu, the chat-screen tracking, the explicit reads and the menu items.
public enum PGGhostModeModule {
    /// Declares settings, menu rows, hook handlers and migrations. Called once on the main
    /// thread from `PGFeatures.registerAll()`, before `PGHookRegistry.freeze()`.
    public static func register() {
        PGGhostMenu.register()
        PGGhostMenuItems.register()
        PGGhostChatTracking.register()
        PGGhostBlockedPeers.register()
        PGGhostTraces.register()
        PGGhostQuickActions.register()
        PGGhostShortcut.register()
        PGGhostLastSeenBadge.register()
        PGGhostSettingsRow.register()
        PGGhostScheduleRunner.register()

        PGAccountHooks.accountWillBeRemoved.register({ id in
            let account = id.pg
            Queue.mainQueue().async {
                PGGhostAccounts.shared.accountWillBeRemoved(account)
                PGGhostBlockedPeers.shared.clear(account: account)
            }
        }, order: 100)

        // Throttled work on return to the app (never on every activation, never in the background):
        // the blocked lists of the accounts that hide them, and «Прочитать локально» re-applied
        // after a server reset of the read state.
        PGForegroundTaskScheduler.shared.register(id: "ghostMode.refresh", minimumInterval: 30.0 * 60.0, delay: 4.0, task: { done in
            let contexts = PGGhostAccounts.shared.contexts
            var signals: [Signal<Never, NoError>] = []
            for context in contexts {
                let account = context.account.id.pg
                if PGGhostSettings.hideBlockedMessages.value(for: account) {
                    // The current list stays in use until the new one is complete.
                    PGGhostBlockedPeers.shared.reload(context: context)
                }
                signals.append(PGGhostAccounts.reapplyLocalReads(context: context))
            }
            if signals.isEmpty {
                done()
                return EmptyDisposable
            }
            return combineLatest(signals).start(completed: {
                done()
            })
        })
    }
}
