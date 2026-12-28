import Foundation
import UIKit
import Display
import SwiftSignalKit
import Postbox
import TelegramCore
import TelegramPresentationData
import TelegramStringFormatting
import AccountContext
import Pasteboard
import PGCore
import PGFeaturesShared

/// «История правок» of one message: the current text and every saved version with its server
/// date. A long tap copies a version. No alert with an unbounded text: a list.
func pgMakeEditVersionsController(context: AccountContext, messageId: MessageId) -> ViewController {
    weak var weakController: ViewController?
    let message = context.engine.data.subscribe(TelegramEngine.EngineData.Item.Messages.Message(id: messageId))

    let model = combineLatest(queue: .mainQueue(), context.sharedContext.presentationData, message)
    |> map { presentationData, message -> PGADScreenModel in
        var model = PGADScreenModel(title: .text(PGStrings.AntiDelete.Versions.title), sections: [])
        guard let message = message?._asMessage() else {
            model.sections.append(PGADSection(id: "empty", rows: [PGADRow(id: "empty", kind: .footer(PGStrings.AntiDelete.Versions.gone))]))
            return model
        }
        let state = PGAntiDeleteMessageState(attributes: message.attributes)
        let current = message.pgEffectiveText
        var currentText = current.text
        if currentText.isEmpty, let token = pgAntiDeleteMediaToken(message.media) {
            currentText = pgAntiDeleteMediaTitle(token)
        }
        model.sections.append(PGADSection(id: "current", rows: [
            PGADRow(id: "current.header", kind: .header(PGStrings.AntiDelete.Versions.current)),
            PGADRow(id: "current", kind: .text(currentText))
        ]))
        model.tap["current"] = {
            storeMessageTextInPasteboard(current.text, entities: current.entities)
        }

        let versions = state.history?.versions ?? []
        if versions.isEmpty {
            model.sections.append(PGADSection(id: "none", rows: [PGADRow(id: "none", kind: .footer(PGStrings.AntiDelete.Versions.none))]))
        } else {
            var rows: [PGADRow] = []
            for (index, version) in versions.enumerated().reversed() {
                let date = stringForMediumDate(timestamp: version.date, strings: presentationData.strings, dateTimeFormat: presentationData.dateTimeFormat)
                var text = version.text
                if let media = version.mediaDescription {
                    let mediaTitle = pgAntiDeleteMediaTitle(media)
                    text = text.isEmpty ? mediaTitle : mediaTitle + "\n" + text
                }
                rows.append(PGADRow(id: "version.\(index).header", kind: .header(date)))
                rows.append(PGADRow(id: "version.\(index)", kind: .text(text)))
                model.tap["version.\(index)"] = {
                    storeMessageTextInPasteboard(version.text, entities: version.entities)
                }
            }
            rows.append(PGADRow(id: "versions.footer", kind: .footer(PGStrings.AntiDelete.Versions.copyHint)))
            model.sections.append(PGADSection(id: "versions", rows: rows))
        }

        var actions: [PGADRow] = [PGADRow(id: "open", kind: .action(title: PGStrings.AntiDelete.History.openInChat, destructive: false))]
        model.tap["open"] = {
            if let navigationController = weakController?.navigationController as? NavigationController {
                pgOpenMessage(context: context, navigationController: navigationController, messageId: messageId, threadId: message.threadId)
            }
        }
        if !versions.isEmpty {
            actions.append(PGADRow(id: "clear", kind: .action(title: PGStrings.AntiDelete.History.clearVersions, destructive: true)))
            model.tap["clear"] = {
                let _ = PGAntiDeleteOperations.removeEditHistory(postbox: context.account.postbox, accountId: context.account.id, messageIds: [messageId]).start()
            }
        }
        model.sections.append(PGADSection(id: "actions", rows: actions))
        return model
    }

    let controller = pgMakeADListController(context: context, model: model)
    weakController = controller
    return controller
}
