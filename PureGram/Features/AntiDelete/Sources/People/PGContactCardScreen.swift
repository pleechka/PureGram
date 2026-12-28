import Foundation
import UIKit
import Display
import SwiftSignalKit
import Postbox
import TelegramCore
import TelegramPresentationData
import AccountContext
import ItemListUI
import PresentationDataUtils
import LocalizedPeerData
import PromptUI
import UndoUI
import PGCore
import PGFeaturesShared

// «Карточка контакта»: the user's note about a person, the names, usernames, phone numbers and photos the
// person had before, and what was deleted and edited in the chat with them.

/// `chatPeerId`: the secret chat, when the card is opened from its profile. `showsPerson`: a row that opens
/// the profile (not needed when the card is opened from it).
func pgMakeContactCardController(context: AccountContext, peerId: PeerId, chatPeerId: PeerId? = nil, showsPerson: Bool) -> ViewController {
    let postbox = context.account.postbox
    let accountId = context.account.id
    let chatPeerId = chatPeerId ?? peerId
    weak var weakController: ViewController?

    struct Photo {
        /// nil = the photo was gone from the cache before it could be kept.
        let path: String?
        let thumbnail: UIImage?
        let until: Int32
    }

    struct Content {
        let record: PGPersonRecord
        let photos: [Photo]
    }

    let queue = PGAntiDeleteAccounts.shared.queue
    let content = PGPeopleStore.recordSignal(postbox: postbox, peerId: peerId)
    |> deliverOn(queue)
    |> map { record -> Content in
        let basePath = PGAntiDeleteAccounts.shared.basePath(for: accountId)
        let photos = record.newestFirst(.photo).filter { !$0.old.isEmpty }.map { change -> Photo in
            guard let path = basePath.map({ PGPeoplePhotos.path(basePath: $0, peerId: peerId, photoId: change.old) }), let thumbnail = pgPersonPhotoThumbnail(path: path) else {
                return Photo(path: nil, thumbnail: nil, until: change.time)
            }
            return Photo(path: path, thumbnail: thumbnail, until: change.time)
        }
        return Content(record: record, photos: photos)
    }
    let counts = combineLatest(PGAntiDeleteIndexStore.logSignal(postbox: postbox, kind: .deleted, peerId: chatPeerId), PGAntiDeleteIndexStore.logSignal(postbox: postbox, kind: .edited, peerId: chatPeerId))
    |> map { deleted, edited -> (deleted: Int, edited: Int) in
        return (deleted.count, edited.count)
    }
    let peer = context.engine.data.subscribe(TelegramEngine.EngineData.Item.Peer.Peer(id: peerId))

    let push: (ViewController) -> Void = { controller in
        (weakController?.navigationController as? NavigationController)?.pushViewController(controller)
    }

    let model = combineLatest(queue: .mainQueue(), context.sharedContext.presentationData, peer, content, counts, PGPeopleSettings.recordsHistory.signal)
    |> map { presentationData, peer, content, counts, recordsHistory -> PGADScreenModel in
        var model = PGADScreenModel(title: .text(PGStrings.People.Card.title), sections: [])
        let record = content.record

        if showsPerson, let peer {
            model.sections.append(PGADSection(id: "person", rows: [PGADRow(id: "person", kind: .peer(peer: peer, text: peer.addressName.map { "@" + $0 } ?? "", label: "", removeTitle: nil))]))
            model.tap["person"] = {
                Task { @MainActor in
                    context.sharedContext.pushPeerInfoController(context: context, peer: peer, push: { controller in
                        push(controller)
                    })
                }
            }
        }

        // MARK: The note

        var noteRows = [PGADRow(id: "note.header", kind: .header(PGStrings.People.Card.note))]
        if !record.note.isEmpty {
            noteRows.append(PGADRow(id: "note.text", kind: .text(record.note)))
            let note = record.note
            model.tap["note.text"] = {
                pgCopyPersonValue(note, context: context, controller: weakController)
            }
        }
        noteRows.append(PGADRow(id: "note.edit", kind: .action(title: record.note.isEmpty ? PGStrings.People.Card.noteAdd : PGStrings.People.Card.noteEdit, destructive: false)))
        noteRows.append(PGADRow(id: "note.footer", kind: .footer(PGStrings.People.Card.noteFooter)))
        model.tap["note.edit"] = {
            weakController?.present(pgMakePersonNoteController(context: context, peerId: peerId, note: record.note, saved: {
                // The profile under the card shows the note too.
                for controller in weakController?.navigationController?.viewControllers ?? [] where controller !== weakController {
                    (controller as? ViewController)?.requestLayout(transition: .immediate)
                }
            }), in: .window(.root))
        }
        model.sections.append(PGADSection(id: "note", rows: noteRows))

        // MARK: What it was before

        func until(_ time: Int32) -> String {
            return PGStrings.People.Card.until(date: pgAntiDeleteDate(time, presentationData: presentationData))
        }
        func appendHistory(_ kind: PGPersonChangeKind, id: String, title: String, current: String?, footer: String? = nil) {
            let changes = record.newestFirst(kind)
            if changes.isEmpty {
                return
            }
            var rows = [PGADRow(id: "\(id).header", kind: .header(title))]
            func append(_ rowId: String, value: String, label: String) {
                let shown = pgPersonValue(value, kind: kind)
                rows.append(PGADRow(id: rowId, kind: .disclosure(title: shown, label: label, icon: nil)))
                if !value.isEmpty {
                    model.tap[rowId] = {
                        pgCopyPersonValue(shown, context: context, controller: weakController)
                    }
                }
            }
            append("\(id).current", value: current ?? changes[0].new, label: PGStrings.People.Card.now)
            for (index, change) in changes.enumerated() {
                // Counted from the oldest: a new change does not rename the rows below it.
                append("\(id).\(changes.count - index)", value: change.old, label: until(change.time))
            }
            if let footer {
                rows.append(PGADRow(id: "\(id).footer", kind: .footer(footer)))
            }
            model.sections.append(PGADSection(id: id, rows: rows))
        }

        var currentName: String?
        var currentPhone: String?
        if case let .user(user) = peer {
            currentName = [user.firstName ?? "", user.lastName ?? ""].filter { !$0.isEmpty }.joined(separator: " ")
            currentPhone = user.phone
        }
        let hasOwnNames = record.changes.contains(where: { $0.kind == .name && $0.isOwn })
        appendHistory(.name, id: "names", title: PGStrings.People.Card.names, current: currentName, footer: hasOwnNames ? PGStrings.People.Card.namesFooter : nil)
        appendHistory(.username, id: "usernames", title: PGStrings.People.Card.usernames, current: peer.map { $0.addressName ?? "" })
        appendHistory(.phone, id: "phones", title: PGStrings.People.Card.phones, current: currentPhone)

        if !content.photos.isEmpty {
            var rows = [PGADRow(id: "photos.header", kind: .header(PGStrings.People.Card.photos))]
            let kept = content.photos.compactMap { photo -> (path: String, title: String)? in
                return photo.path.map { ($0, until(photo.until)) }
            }
            var keptIndex = 0
            for (index, photo) in content.photos.enumerated() {
                let rowId = "photos.\(content.photos.count - index)"
                let label = until(photo.until)
                rows.append(PGADRow(id: rowId, kind: .picture(title: photo.path == nil ? PGStrings.People.Card.photoMissing : PGStrings.People.Card.photo, label: label, image: photo.thumbnail)))
                if photo.path == nil {
                    continue
                }
                let photoIndex = keptIndex
                keptIndex += 1
                model.tap[rowId] = {
                    pgNativePresenter(weakController)?.present(PGPeoplePhotoPreview(photos: kept, index: photoIndex), animated: true)
                }
            }
            model.sections.append(PGADSection(id: "photos", rows: rows))
        }

        // MARK: The chat

        var chatRows: [PGADRow] = []
        if counts.deleted > 0 {
            chatRows.append(PGADRow(id: "chat.deleted", kind: .disclosure(title: PGStrings.People.Card.deleted, label: "\(counts.deleted)", icon: "Chat/Context Menu/Delete")))
            model.tap["chat.deleted"] = {
                push(pgMakeAntiDeleteChatHistoryController(context: context, kind: .deleted, peerId: chatPeerId))
            }
        }
        if counts.edited > 0 {
            chatRows.append(PGADRow(id: "chat.edited", kind: .disclosure(title: PGStrings.People.Card.edited, label: "\(counts.edited)", icon: "Chat/Context Menu/Edit")))
            model.tap["chat.edited"] = {
                push(pgMakeAntiDeleteChatHistoryController(context: context, kind: .edited, peerId: chatPeerId))
            }
        }
        if !chatRows.isEmpty {
            chatRows.insert(PGADRow(id: "chat.header", kind: .header(PGStrings.People.Card.chat)), at: 0)
            model.sections.append(PGADSection(id: "chat", rows: chatRows))
        }

        if record.changes.isEmpty {
            model.sections.append(PGADSection(id: "empty", rows: [PGADRow(id: "empty", kind: .footer(recordsHistory ? PGStrings.People.Card.empty : PGStrings.People.Card.emptyOff))]))
        } else {
            model.sections.append(PGADSection(id: "clear", rows: [PGADRow(id: "clear", kind: .action(title: PGStrings.People.Card.clear, destructive: true))]))
            model.tap["clear"] = {
                weakController?.present(pgMakeConfirmClearPeopleController(context: context, peerId: peerId), in: .window(.root))
            }
        }
        return model
    }

    let controller = pgMakeADListController(context: context, model: model)
    weakController = controller
    return controller
}

/// Edits the note; an empty one removes it.
func pgMakePersonNoteController(context: AccountContext, peerId: PeerId, note: String, saved: @escaping () -> Void = {}) -> ViewController {
    return promptController(context: context, text: PGStrings.People.Card.note, titleFont: .bold, subtitle: PGStrings.People.Card.noteFooter, value: note, placeholder: PGStrings.People.Card.notePlaceholder, characterLimit: 1000, apply: { value in
        guard let value else {
            return
        }
        let _ = (PGPeopleStore.setNote(postbox: context.account.postbox, accountId: context.account.id, peerId: peerId, note: value.trimmingCharacters(in: .whitespacesAndNewlines))
        |> deliverOnMainQueue).start(completed: {
            saved()
        })
    })
}

/// `peerId` nil = everyone. Notes stay.
func pgMakeConfirmClearPeopleController(context: AccountContext, peerId: PeerId?) -> ViewController {
    let presentationData = context.sharedContext.currentPresentationData.with { $0 }
    return textAlertController(context: context, title: peerId == nil ? PGStrings.People.Menu.clearAll : PGStrings.People.Card.clear, text: PGStrings.People.Card.clearText, actions: [
        TextAlertAction(type: .genericAction, title: presentationData.strings.Common_Cancel, action: {}),
        TextAlertAction(type: .destructiveAction, title: PGStrings.AntiDelete.History.clear, action: {
            let _ = PGPeopleStore.clearHistory(postbox: context.account.postbox, accountId: context.account.id, peerId: peerId).start()
        })
    ])
}

private func pgCopyPersonValue(_ value: String, context: AccountContext, controller: ViewController?) {
    UIPasteboard.general.string = value
    let presentationData = context.sharedContext.currentPresentationData.with { $0 }
    controller?.present(UndoOverlayController(presentationData: presentationData, content: .copy(text: PGStrings.People.Card.copied), elevatedLayout: false, action: { _ in
        return false
    }), in: .current)
}

// MARK: - All people

/// Everyone with a history or a note, the last changed first. People whose chat the user locked are left out.
func pgMakePeopleController(context: AccountContext) -> ViewController {
    let postbox = context.account.postbox
    let account = context.account.id.pg
    weak var weakController: ViewController?

    struct Person {
        let peer: EnginePeer
        let record: PGPersonRecord
    }

    let people = PGPeopleStore.indexSignal(postbox: postbox)
    |> mapToSignal { index -> Signal<[Person], NoError> in
        return postbox.transaction { transaction -> [Person] in
            var people: [Person] = []
            for (key, _) in index.sorted {
                let peerId = PeerId(pgKey: key)
                if PGChatProtection.isProtected(account: account, peerId: peerId) {
                    continue
                }
                if let peer = transaction.getPeer(peerId) {
                    people.append(Person(peer: EnginePeer(peer), record: PGPeopleStore.readRecord(transaction, peerId: peerId)))
                }
            }
            return people
        }
    }

    let model = combineLatest(queue: .mainQueue(), context.sharedContext.presentationData, people)
    |> map { presentationData, people -> PGADScreenModel in
        var model = PGADScreenModel(title: .text(PGStrings.People.List.title), sections: [])
        if people.isEmpty {
            model.sections.append(PGADSection(id: "empty", rows: [PGADRow(id: "empty", kind: .footer(PGStrings.People.List.empty))]))
            return model
        }
        var rows: [PGADRow] = []
        for person in people {
            let peerId = person.peer.id
            let rowId = "person.\(peerId.pgKey.stringValue)"
            let last = person.record.changes.last
            let text = last.map(pgPersonChangeText) ?? person.record.note.replacingOccurrences(of: "\n", with: " ")
            rows.append(PGADRow(id: rowId, kind: .peer(peer: person.peer, text: text, label: last.map { pgAntiDeleteDate($0.time, presentationData: presentationData) } ?? "", removeTitle: nil)))
            model.tap[rowId] = {
                (weakController?.navigationController as? NavigationController)?.pushViewController(pgMakeContactCardController(context: context, peerId: peerId, showsPerson: true))
            }
        }
        model.sections.append(PGADSection(id: "people", rows: rows))
        return model
    }

    let controller = pgMakeADListController(context: context, model: model)
    weakController = controller
    return controller
}
