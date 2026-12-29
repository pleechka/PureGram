import Foundation
import UIKit
import Display
import SwiftSignalKit
import TelegramPresentationData
import AccountContext
import PresentationDataUtils
import PromptUI
import PGCore
import PGFeaturesShared

/// The files about to be sent: a tap renames one. The completion is called only when the user sends them.
func pgConfirmFileNames(_ names: [String], context: AccountContext, present: @escaping (ViewController) -> Void, completion: @escaping ([String]) -> Void) {
    if names.isEmpty || !PGMessagesSettings.renameFiles.value {
        completion(names)
        return
    }
    let presentationData = context.sharedContext.currentPresentationData.with { $0 }
    let sheet = ActionSheetController(presentationData: presentationData)
    var files: [ActionSheetItem] = [ActionSheetTextItem(title: PGStrings.Sending.Files.hint, parseMarkdown: false)]
    for (index, name) in names.enumerated() {
        files.append(ActionSheetButtonItem(title: name, action: { [weak sheet] in
            sheet?.dismissAnimated()
            present(promptController(context: context, text: PGStrings.Sending.Files.prompt, value: name, characterLimit: 200, apply: { value in
                var names = names
                if let value {
                    names[index] = PGFileName.edited(value, original: name)
                }
                pgConfirmFileNames(names, context: context, present: present, completion: completion)
            }))
        }))
    }
    let send = ActionSheetButtonItem(title: PGStrings.Sending.Files.send(count: names.count), font: .bold, action: { [weak sheet] in
        sheet?.dismissAnimated()
        completion(names)
    })
    let cancel = ActionSheetButtonItem(title: presentationData.strings.Common_Cancel, font: .bold, action: { [weak sheet] in
        sheet?.dismissAnimated()
    })
    sheet.setItemGroups([
        ActionSheetItemGroup(items: files, leadingVisibleNodeCount: names.count > 5 ? 5.5 : nil),
        ActionSheetItemGroup(items: [send]),
        ActionSheetItemGroup(items: [cancel])
    ])
    present(sheet)
}
