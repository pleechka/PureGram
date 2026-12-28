import Foundation
import SwiftSignalKit
import Postbox
import TelegramCore
import AccountContext
import PGCore
import PGHooks
import PGSettingsUI
import PGFeaturesShared
import ChatListUI

/// Entry point of the PGAntiDelete feature module. Owner: W2-2.
/// The capture itself (Postbox attributes, the index, the notification service) is registered by
/// `PGAntiDeleteShared` (PGFeaturesShared); this module adds the menu, the chat UI and the
/// background maintenance of the app.
public enum PGAntiDeleteModule {
    /// Declares settings, menu rows, hook handlers and migrations. Called once on the main
    /// thread from `PGFeatures.registerAll()`, before `PGHookRegistry.freeze()`.
    public static func register() {
        PGAntiDeleteMenu.register()
        PGAntiDeleteQuickActions.register()
        PGDeletedFeedSettingsRow.register()

        // «Карточка контакта» and «Пока вас не было».
        PGPeopleMenu.register()
        PGPeopleProfile.register()
        PGAwayMenu.register()
        PGAwayRunner.register()

        // Bubbles of every type: transparency, status marks, the local edit, previous versions.
        PGMessageDecorationHooks.decorations.register({ decoration, context in
            PGAntiDeleteDecorations.decorate(&decoration, context)
        }, order: 100)

        // Message menu.
        PGMessageMenuHooks.items.register({ context in
            return PGAntiDeleteMessageMenu.items(context)
        })
        PGMessageMenuHooks.filter.register({ items, context in
            return PGAntiDeleteMessageMenu.filter(items, context)
        }, order: 100)

        // Profile «…».
        PGPeerInfoHooks.menuItems.register({ context in
            return PGAntiDeletePeerMenu.items(context)
        })

        // Chat list preview with the local edit; late, so a locked chat's hidden preview wins.
        PGChatListHooks.previewText.register({ row in
            return PGAntiDeleteChatList.previewText(row)
        }, order: 1000)

        // Reply to a deleted message → a quote, before the other outgoing transformers.
        PGOutgoingHooks.messages.register({ messages, context in
            PGAntiDeleteReplyQuote.transform(&messages, context: context)
        }, order: -100)
        PGChatScreenHooks.replySubject.register({ subject, request in
            PGAntiDeleteReplyQuote.warmUp(request)
            return subject
        })

        // A chat opens: archived media of its kept messages go back into the cache if it lost them.
        PGChatScreenHooks.lifecycle.register({ event, screen in
            guard case .willAppear = event, !screen.isPreview, let peerId = screen.chatLocation.peerId else {
                return
            }
            let context = screen.context
            if PGAntiDeleteAccounts.shared.count(account: context.account.id, kind: .deleted, peerId: peerId) == 0 {
                return
            }
            guard let basePath = PGAntiDeleteAccounts.shared.basePath(for: context.account.id) else {
                return
            }
            PGAntiDeleteMediaArchive.restore(postbox: context.account.postbox, basePath: basePath, peerId: peerId, completion: { restored in
                if !restored.isEmpty {
                    Queue.mainQueue().async {
                        PGMessageDecorationHooks.redraw(messageIds: restored)
                    }
                }
            })
        })

        // Excluded folders follow folder changes of every running account.
        PGLifecycleHooks.rootControllersDidLoad.register({ context, _ in
            PGAntiDeleteFolderSync.start(sharedContext: context.sharedContext)
            PGAntiDeleteModule.sharedContext = context.sharedContext
        })

        // Background work only on return to the app, throttled (PGCore scheduler).
        PGForegroundTaskScheduler.shared.register(id: "antiDelete.inbox", minimumInterval: 60.0, delay: 1.0, task: { done in
            PGAntiDeleteIndexQueue.shared.drainInbox(completion: {
                Queue.mainQueue().async {
                    done()
                }
            })
            return EmptyDisposable
        })
        PGForegroundTaskScheduler.shared.register(id: "antiDelete.autoClear", minimumInterval: 6.0 * 60.0 * 60.0, delay: 8.0, task: { done in
            return (PGAntiDeleteOperations.pruneAllAccounts()
            |> deliverOnMainQueue).start(completed: {
                done()
            })
        })
        PGForegroundTaskScheduler.shared.register(id: "antiDelete.folders", minimumInterval: 15.0 * 60.0, delay: 5.0, task: { done in
            guard let sharedContext = PGAntiDeleteModule.sharedContext else {
                done()
                return EmptyDisposable
            }
            return (PGAntiDeleteFolderSync.refreshAll(sharedContext: sharedContext)
            |> deliverOnMainQueue).start(completed: {
                done()
            })
        })
    }

    /// Set when the first account's UI is up (main thread); used by the foreground refresh.
    fileprivate static weak var sharedContext: SharedAccountContext?
}
