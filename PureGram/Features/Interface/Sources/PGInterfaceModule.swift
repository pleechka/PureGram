import Foundation
import PGCore
import PGFeaturesShared

/// Entry point of the PGInterface feature module. Owner: W2-5.
public enum PGInterfaceModule {
    /// Declares settings, menu rows, hook handlers and migrations. Called once on the main
    /// thread from `PGFeatures.registerAll()`, before `PGHookRegistry.freeze()`.
    public static func register() {
        assert(Thread.isMainThread)
        InterfaceSettings.declare()
        // What the user arranged in builds up to 3740 holds ids of the earlier spelling.
        PGMigrations.registerGlobal(id: "interface.ids.v2") {
            if let order = PGEarlierData.renamedIds(PGMessagesSettings.menuOrder.value) {
                PGMessagesSettings.menuOrder.set(order)
            }
            if InterfaceSettings.islandBadgeSelection.value == PGEarlierData.earlierFolderName {
                InterfaceSettings.islandBadgeSelection.reset()
            }
        }
        // Hot paths read this snapshot; it follows every settings change from here on.
        InterfaceSnapshots.shared.start()

        PGChatListFeature.register()
        PGFoldersFeature.register()
        PGTabBarFeature.register()
        PGSettingsTabLayout.register()
        PGInputFeature.register()
        PGInputBarEditor.register()
        PGQuickButtonsFeature.register()
        PGCustomReactions.register()
        PGMessageMenuOrder.register()
        PGIconPackResolver.shared.register()
        PGIslandBadge.shared.register()
        // Handlers of points that request R4/R9 add to PGHooks (Sources/Pending).
        PGInterfacePending.register()

        InterfaceMenu.register()
    }
}
