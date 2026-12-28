import Foundation
import Postbox
import SwiftSignalKit
import TelegramCore
import PGCore

/// Writes down what changes in the profiles of people the user has a chat with or has in the contacts, at the
/// moment the new version replaces the stored one. In the app only: the extensions see single messages.
public enum PGPeopleCapture {
    static func register() {
        PGPeopleSettings.declare()
        PGAwaySettings.declare()
        if !(PGCore.environment?.process.isApp ?? true) {
            return
        }
        PGPeerUpdateHooks.userWillBeUpdated.register({ update in
            PGPeopleCapture.userWillBeUpdated(update)
        })
        PGAccountHooks.accountWillStart.register({ context in
            if !context.isSupplementary {
                PGPeopleNotes.shared.load(account: context.id, postbox: context.postbox)
            }
        }, order: 100)
    }

    private static func name(_ user: TelegramUser) -> String {
        return [user.firstName ?? "", user.lastName ?? ""].filter { !$0.isEmpty }.joined(separator: " ")
    }

    private static func userWillBeUpdated(_ update: PGUserUpdate) {
        let previous = update.previous
        let updated = update.updated

        var values: [(kind: PGPersonChangeKind, old: String, new: String)] = []
        let oldName = PGPeopleCapture.name(previous)
        let newName = PGPeopleCapture.name(updated)
        if oldName != newName && !oldName.isEmpty {
            values.append((.name, oldName, newName))
        }
        let oldUsername = previous.addressName ?? ""
        let newUsername = updated.addressName ?? ""
        if oldUsername != newUsername {
            values.append((.username, oldUsername, newUsername))
        }
        // A number hidden or shown to the user is not a new number.
        if let oldPhone = previous.phone, let newPhone = updated.phone, oldPhone != newPhone, !oldPhone.isEmpty, !newPhone.isEmpty {
            values.append((.phone, oldPhone, newPhone))
        }
        if previous.photo != updated.photo, let oldPhoto = PGPeoplePhotos.photoId(previous), let newPhoto = PGPeoplePhotos.photoId(updated), oldPhoto != newPhoto {
            values.append((.photo, oldPhoto, newPhoto))
        }
        if values.isEmpty || !PGPeopleSettings.recordsHistory.value {
            return
        }

        let transaction = update.transaction
        let peerId = updated.id
        if previous.botInfo != nil || updated.botInfo != nil || peerId == update.accountPeerId {
            return
        }
        let isContact = transaction.isPeerContact(peerId: peerId)
        if !isContact && transaction.getPeerChatListIndex(peerId) == nil {
            return
        }
        let now = Int32(Date().timeIntervalSince1970)
        PGPeopleStore.update(transaction, peerId: peerId, { record in
            for value in values {
                record.add(PGPersonChange(kind: value.kind, time: now, old: value.old, new: value.new, isOwn: value.kind == .name && isContact))
            }
        })

        if values.contains(where: { $0.kind == .photo }), let accountId = update.accountPeerId.flatMap(PGAccountHooks.accountId(forAccountPeerId:)) {
            let queue = PGAntiDeleteAccounts.shared.queue
            queue.justDispatch {
                guard let mediaBox = PGAntiDeleteAccounts.shared.postbox(for: accountId)?.mediaBox, let basePath = PGAntiDeleteAccounts.shared.basePath(for: accountId) else {
                    return
                }
                PGPeoplePhotos.keep(previous, mediaBox: mediaBox, basePath: basePath)
                let _ = PGPeoplePhotos.load(updated, mediaBox: mediaBox, basePath: basePath, queue: queue).start()
            }
        }
    }
}
