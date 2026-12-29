import Foundation
import PGCore
import PGHooks
import PGFeaturesShared

/// Entry point of the PGMessages feature module (W2-3): restriction bypasses, the outgoing text
/// pipeline, translation, the message menu and gestures, the «Чаты» and «Уведомления» sections.
public enum PGMessagesModule {
    /// Declares settings, menu rows, hook handlers and migrations. Called once on the main
    /// thread from `PGFeatures.registerAll()`, before `PGHookRegistry.freeze()`.
    public static func register() {
        // Settings shared with upstream modules and the extensions are declared by
        // PGMessagesShared.register() (called before this one by PGFeaturesShared.registerForApp()).
        let _ = PGOutgoingPipeline.replacementRules

        PGRestrictionHandlers.register()
        PGKeptMediaMenu.register()
        PGMessageDecorations.register()
        PGMessageFilters.register()
        PGOutgoingPipeline.register()
        PGOutgoingTransforms.register()
        PGTranslationProviders.register()
        PGTranslateBeforeSending.register()
        PGPhotoTranslation.register()
        PGTranslationMenu.register()
        PGTranslationQuickAction.register()
        PGMessageMenuCustomization.register()
        PGInputAndGestures.register()
        PGAutoQuote.register()
        PGOutgoingLanguageMenu.register()
        PGChatsHandlers.register()
        PGJoinedContacts.register()
        PGPinnedChats.register()
        PGLocalCreatorMode.register()

        PGMessagesMenu.register()

        // Placeholders of dropped pushes the notification extension did not live to remove
        // (PGEmptyNotifications); one async query, nothing when there are none.
        PGLifecycleHooks.applicationDidBecomeActive.register({
            PGEmptyNotifications.removeDelivered()
        })
    }
}
