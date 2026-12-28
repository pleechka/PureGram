import Foundation
import Postbox
import TelegramCore
import PGCore

/// The part of PGAntiDelete that the extensions (notification service, share) also link: settings with
/// `.extensions`, NSE handlers, attribute declarations. Owner: W2-2.
public enum PGAntiDeleteShared {
    /// Called from `PGFeaturesShared.registerForApp()` and `.registerForExtension()`; check
    /// `PGCore.environment?.process` for what only one of them needs.
    public static func register() {
        PGAntiDeleteSettings.declare()

        // Attributes: before any Postbox opens, in every process that decodes messages.
        PGMessageAttributeHooks.declareEncodables.register({
            pgDeclareAntiDeleteAttributes()
        })

        // Capture, the same in the app and in the notification service (which marks the shared
        // Postbox itself and hands the index entries to the app).
        PGUpdateHooks.messagesWillBeDeleted.register({ request in
            return PGAntiDeleteCapture.messagesWillBeDeleted(request)
        })
        PGUpdateHooks.historyWillBeCleared.register({ request in
            return PGAntiDeleteCapture.historyWillBeCleared(request)
        })
        PGUpdateHooks.messageWillBeEdited.register({ request, attributes in
            return PGAntiDeleteCapture.messageWillBeEdited(request, attributes)
        })
        // Telegram 13.2: a history fill does not ask the server again about what is kept already.
        PGUpdateHooks.keptMessages.register({ transaction, accountPeerId, ids in
            return PGAntiDeleteCapture.keptMessages(transaction: transaction, accountPeerId: accountPeerId, ids: ids)
        })
        // A message stored again from the server (holes, validation) keeps its local attributes.
        PGMessageAttributeHooks.mergeAttributes.register({ previous, updated in
            PGAntiDeleteCapture.carryOverLocalAttributes(from: previous, into: &updated)
        })

        let isApp = PGCore.environment?.process.isApp ?? true
        if isApp {
            PGAccountHooks.accountWillStart.register({ context in
                PGAntiDeleteAccounts.shared.accountDidStart(context)
            })
            PGAccountHooks.accountWillBeRemoved.register({ id in
                PGAntiDeleteAccounts.shared.accountWillBeRemoved(id)
            })
        }

        // The contact card and «Пока вас не было».
        PGPeopleCapture.register()
    }
}
