import Foundation
import Display
import SwiftSignalKit
import Postbox
import TelegramCore
import TelegramPresentationData
import TelegramStringFormatting
import AccountContext
import ItemListUI
import PGCore
import PGSettingsUI
import PGFeaturesShared

/// The last absence in which something happened. Follows the index: what is cleared there goes from here.
func pgMakeAwayController(context: AccountContext) -> ViewController {
    let postbox = context.account.postbox
    let account = context.account.id.pg
    weak var weakController: ViewController?

    let period = combineLatest(PGAwaySettings.lastFrom.signal(for: account), PGAwaySettings.lastTo.signal(for: account))
    |> map { from, to -> PGAwayPeriod? in
        return from > 0 && to >= from ? PGAwayPeriod(from: Int32(clamping: from), to: Int32(clamping: to)) : nil
    }
    let changes = combineLatest(PGAntiDeleteIndexStore.summarySignal(postbox: postbox, kind: .deleted), PGAntiDeleteIndexStore.summarySignal(postbox: postbox, kind: .edited), PGPeopleStore.indexSignal(postbox: postbox), PGSettingsStore.shared.revision)
    let data = combineLatest(period, changes)
    |> mapToSignal { period, _ -> Signal<(PGAwayPeriod, PGAwaySummary)?, NoError> in
        guard let period else {
            return .single(nil)
        }
        return postbox.transaction { transaction -> (PGAwayPeriod, PGAwaySummary)? in
            return (period, PGAwaySummary.collect(transaction, account: account, period: period))
        }
    }

    let push: (ViewController) -> Void = { controller in
        (weakController?.navigationController as? NavigationController)?.pushViewController(controller)
    }

    let model = combineLatest(queue: .mainQueue(), context.sharedContext.presentationData, data)
    |> map { presentationData, data -> PGADScreenModel in
        var model = PGADScreenModel(title: .text(PGStrings.Away.title), sections: [])
        guard let (period, summary) = data else {
            model.sections.append(PGADSection(id: "empty", rows: [PGADRow(id: "empty", kind: .footer(PGStrings.Away.Screen.never))]))
            return model
        }
        func date(_ time: Int32) -> String {
            return stringForMediumDate(timestamp: time, strings: presentationData.strings, dateTimeFormat: presentationData.dateTimeFormat)
        }
        model.sections.append(PGADSection(id: "period", rows: [PGADRow(id: "period", kind: .footer(PGStrings.Away.Screen.period(from: date(period.from), to: date(period.to))))]))
        if summary.isEmpty {
            model.sections.append(PGADSection(id: "empty", rows: [PGADRow(id: "empty", kind: .footer(PGStrings.Away.Screen.nothing))]))
            return model
        }

        func appendChats(_ chats: [PGAwaySummary.Chat], kind: PGAntiDeleteLogKind, id: String, title: String) {
            if chats.isEmpty {
                return
            }
            var rows = [PGADRow(id: "\(id).header", kind: .header(title))]
            for chat in chats {
                let rowId = "\(id).\(chat.peerId.pgKey.stringValue)"
                rows.append(PGADRow(id: rowId, kind: .peer(peer: chat.peer, text: chat.text, label: "\(chat.count)", removeTitle: nil)))
                model.tap[rowId] = {
                    push(pgMakeAntiDeleteChatHistoryController(context: context, kind: kind, peerId: chat.peerId))
                }
            }
            model.sections.append(PGADSection(id: id, rows: rows))
        }
        appendChats(summary.deleted, kind: .deleted, id: "deleted", title: PGStrings.Away.Screen.deleted)
        appendChats(summary.edited, kind: .edited, id: "edited", title: PGStrings.Away.Screen.edited)

        if !summary.people.isEmpty {
            var rows = [PGADRow(id: "people.header", kind: .header(PGStrings.Away.Screen.people))]
            for person in summary.people {
                let peerId = person.peer.id
                let rowId = "people.\(peerId.pgKey.stringValue)"
                rows.append(PGADRow(id: rowId, kind: .peer(peer: person.peer, text: person.changes.map(pgPersonChangeText).joined(separator: " · "), label: "", removeTitle: nil)))
                model.tap[rowId] = {
                    push(pgMakeContactCardController(context: context, peerId: peerId, showsPerson: true))
                }
            }
            model.sections.append(PGADSection(id: "people", rows: rows))
        }
        return model
    }

    let controller = pgMakeADListController(context: context, model: model)
    weakController = controller
    return controller
}
