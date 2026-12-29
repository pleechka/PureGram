import Foundation
import SwiftSignalKit
import Postbox
import TelegramCore
import AccountContext
import PGCore
import PGHooks
import PGFeaturesShared

/// Brings the chat lists of the active accounts to the state of «Не создавать чаты “X теперь в Telegram”».
enum PGJoinedContacts {
    private static var accountsDisposable: Disposable?
    private static var applying: [AccountRecordId: Disposable] = [:]

    static func register() {
        PGJoinedContactsHooks.hidesChats.register({ PGMessagesSettings.hideJoinedContacts.value })
        PGLifecycleHooks.rootControllersDidLoad.register({ context, _ in
            PGJoinedContacts.start(sharedContext: context.sharedContext)
        })
    }

    private static func start(sharedContext: SharedAccountContext) {
        if PGJoinedContacts.accountsDisposable != nil {
            return
        }
        PGJoinedContacts.accountsDisposable = (combineLatest(queue: .mainQueue(), sharedContext.activeAccountContexts, PGMessagesSettings.hideJoinedContacts.signal)
        |> delay(1.0, queue: .mainQueue())).start(next: { accounts, isHidden in
            for (id, context, _) in accounts.accounts where PGMessagesSettings.hideJoinedContactsApplied.value(for: id.pg) != isHidden {
                PGJoinedContacts.applying[id]?.dispose()
                PGJoinedContacts.applying[id] = (PGJoinedContactsHooks.apply(account: context.account)
                |> deliverOnMainQueue).start(completed: {
                    PGMessagesSettings.hideJoinedContactsApplied.set(isHidden, for: id.pg)
                })
            }
        })
    }
}
